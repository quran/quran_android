package com.quran.mobile.bookmark.model

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteBodyException
import com.quran.data.model.note.NoteRange
import com.quran.mobile.bookmark.db.inMemoryMobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.TextLengthBound
import com.quran.shared.persistence.TextLengthField
import com.quran.shared.persistence.TextLengthLimitException
import com.quran.shared.persistence.model.Note
import com.quran.shared.persistence.repository.note.repository.NotesRepository
import com.quran.shared.persistence.repository.note.repository.NotesRepositoryImpl
import com.quran.shared.persistence.util.PlatformDateTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.runTest
import org.junit.Test

class NotesDaoImplTest {
  private val database = inMemoryMobileSyncDatabase().synced
  private val repository = NotesRepositoryImpl(database)
  private val timestampProvider = FakeMobileSyncTimestampProvider()
  private val dao = NotesDaoImpl(TestNotesRepository(repository), timestampProvider)
  private val start = SuraAyah(2, 285)
  private val end = SuraAyah(3, 2)

  @Test
  fun `the flow follows creation, body edits and deletion`() = runTest {
    dao.notesFlow().test {
      assertThat(awaitItem()).isEmpty()

      dao.addNote("  **first**  ", start, end)
      val added = awaitItem().single()
      assertThat(added.id).isEqualTo(repository.getAllNotes().single().id)
      assertThat(added.body).isEqualTo("**first**")
      assertThat(added.ranges).containsExactly(NoteRange(start, end))
      assertThat(added.updatedAt).isEqualTo(timestampProvider.now())

      timestampProvider.timestampSeconds++
      dao.updateNote(added.id, "edited")
      val edited = awaitItem().single()
      assertThat(edited.id).isEqualTo(added.id)
      assertThat(edited.body).isEqualTo("edited")
      assertThat(edited.ranges).isEqualTo(added.ranges)
      assertThat(edited.updatedAt).isEqualTo(timestampProvider.now())

      assertThat(dao.deleteNote(added.id)).isTrue()
      assertThat(awaitItem()).isEmpty()
      assertThat(dao.deleteNote(added.id)).isFalse()
    }
  }

  @Test
  fun `most recently edited note comes first regardless of repository order`() = runTest {
    val oldestFirst = repository.getNotesFlow().map { notes -> notes.sortedBy { it.lastUpdated } }
    val dao = NotesDaoImpl(TestNotesRepository(repository, oldestFirst), timestampProvider)
    dao.addNote("first note", start, start)
    val firstId = dao.notesFlow().first().single().id
    timestampProvider.timestampSeconds++
    dao.addNote("second note", end, end)
    val newId = dao.notesFlow().first().first().id
    assertThat(newId).isNotEqualTo(firstId)

    timestampProvider.timestampSeconds++
    dao.updateNote(firstId, "edited")

    assertThat(dao.notesFlow().first().map { it.id }).containsExactly(firstId, newId).inOrder()
  }

  @Test
  fun `editing a synced note preserves all ranges in their original order`() = runTest {
    val note = repository.addNote("synced", 4, 3, 4, 5, timestampProvider.now())
    database.notesQueries.insertRange(note.id.toLong(), 1, 2, 285, 3, 2)

    dao.updateNote(note.id, "edited")

    val edited = dao.notesFlow().first().single()
    assertThat(edited.body).isEqualTo("edited")
    assertThat(edited.ranges).containsExactly(
      NoteRange(SuraAyah(4, 3), SuraAyah(4, 5)),
      NoteRange(start, end)
    ).inOrder()
  }

  @Test
  fun `adding a body shorter than the minimum after trimming is refused`() = runTest {
    val error = runCatching { dao.addNote(" 12345 ", start, end) }.exceptionOrNull()

    assertThat(error).isInstanceOf(NoteBodyException.TooShort::class.java)
    assertThat((error as NoteBodyException.TooShort).minLength).isEqualTo(6)
    assertThat(dao.notesFlow().first()).isEmpty()
  }

  @Test
  fun `an edit exceeding the UTF-16 limit leaves the original intact`() = runTest {
    dao.addNote("original", start, end)
    val original = dao.notesFlow().first().single()
    val error = runCatching { dao.updateNote(original.id, "a".repeat(9_999) + "🌙") }.exceptionOrNull()

    assertThat(error).isInstanceOf(NoteBodyException.TooLong::class.java)
    assertThat((error as NoteBodyException.TooLong).maxLength).isEqualTo(10_000)
    assertThat(dao.notesFlow().first().single()).isEqualTo(original)
  }

  @Test
  fun `editing a note that no longer exists is refused and creates nothing`() = runTest {
    dao.addNote("original", start, end)
    val id = dao.notesFlow().first().single().id
    dao.deleteNote(id)

    val error = runCatching { dao.updateNote(id, "edited") }.exceptionOrNull()

    assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
    assertThat(error).isNotInstanceOf(NoteBodyException::class.java)
    assertThat(dao.notesFlow().first()).isEmpty()
  }

  @Test
  fun `a length error for another field passes through unchanged`() = runTest {
    val failure = TextLengthLimitException(TextLengthField.COLLECTION_NAME, TextLengthBound.TOO_LONG, 255, 256)
    val failing = object : MobileSyncNotesRepository by TestNotesRepository(repository) {
      override suspend fun updateNote(id: String, body: String, timestamp: PlatformDateTime) {
        throw failure
      }
    }
    val dao = NotesDaoImpl(failing, timestampProvider)

    val error = runCatching { dao.updateNote("1", "edited") }.exceptionOrNull()

    assertThat(error).isSameInstanceAs(failure)
  }

  @Test
  fun `nothing is emitted while the first database load is pending`() = runTest {
    val note = repository.addNote("synced", 2, 255, 2, 255)
    val started = CompletableDeferred<Unit>()
    val ready = CompletableDeferred<Unit>()
    val delayed = repository.getNotesFlow().onStart {
      started.complete(Unit)
      ready.await()
    }
    val dao = NotesDaoImpl(TestNotesRepository(repository, delayed), timestampProvider)

    dao.notesFlow().test {
      started.await()
      expectNoEvents()
      ready.complete(Unit)
      assertThat(awaitItem().single().id).isEqualTo(note.id)
    }
  }

  private class TestNotesRepository(
    private val repository: NotesRepository,
    override val notes: Flow<List<Note>> = repository.getNotesFlow()
  ) : MobileSyncNotesRepository {
    override suspend fun addNote(
      body: String,
      startSura: Int,
      startAyah: Int,
      endSura: Int,
      endAyah: Int,
      timestamp: PlatformDateTime
    ) {
      repository.addNote(body, startSura, startAyah, endSura, endAyah, timestamp)
    }

    override suspend fun updateNote(id: String, body: String, timestamp: PlatformDateTime) {
      repository.updateNote(id, body, timestamp)
    }

    override suspend fun deleteNote(id: String): Boolean {
      return repository.deleteNote(id)
    }
  }
}
