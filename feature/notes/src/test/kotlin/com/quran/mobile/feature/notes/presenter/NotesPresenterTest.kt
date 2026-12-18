package com.quran.mobile.feature.notes.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.ArabicShareTextSource
import com.quran.mobile.feature.notes.sheet.FakeNotesDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotesPresenterTest {
  private val dao = FakeNotesDao()
  private val arabic = FakeArabicSource()
  private val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  private val first = Note("a", "First note", listOf(range), Instant.fromEpochSeconds(1))
  private val second = Note("b", "Second note", listOf(NoteRange(range.end, range.end)), Instant.fromEpochSeconds(2))

  @Test fun `loading is distinct from an empty first load`() = runTest {
    states().test {
      assertThat(awaitItem().notes).isNull()
      dao.notes.value = emptyList()
      assertThat(awaitItem().notes).isEmpty()
      assertThat(arabic.requests).isEmpty()
    }
  }

  @Test fun `without the database the list follows DAO order edits and removals`() = runTest {
    val edited = first.copy(body = "Edited", updatedAt = Instant.fromEpochSeconds(3))
    states().test {
      awaitItem()
      dao.notes.value = listOf(second, first)
      val loaded = awaitItem()
      assertThat(loaded.notes).containsExactly(second, first).inOrder()
      assertThat(loaded.arabicText).isEmpty()
      dao.notes.value = listOf(edited, second)
      assertThat(awaitItem().notes).containsExactly(edited, second).inOrder()
      dao.notes.value = listOf(second)
      assertThat(awaitItem().notes).containsExactly(second)
      dao.notes.value = emptyList()
      assertThat(awaitItem().notes).isEmpty()
      assertThat(arabic.requests).isEmpty()
    }
  }

  @Test fun `notes appear before the batch of distinct first ayat and missing text leaves the note intact`() = runTest {
    arabic.installed = true
    val another = first.copy(id = "c", ranges = listOf(range, NoteRange(SuraAyah(3, 1), SuraAyah(3, 2))))
    val notes = listOf(second, first, another)
    val verses = mapOf(range.start to "قَالَ يَا آدَمُ أَنْبِئْهُمْ بِأَسْمَائِهِمْ")
    states().test {
      awaitItem()
      dao.notes.value = notes
      val loaded = awaitItem()
      assertThat(loaded.notes).isEqualTo(notes)
      assertThat(loaded.arabicText).isEmpty()
      arabic.result.complete(verses)
      val hydrated = awaitItem()
      assertThat(hydrated.notes).isEqualTo(notes)
      assertThat(hydrated.arabicText).isEqualTo(verses)
      dao.notes.value = listOf(second, first)
      assertThat(awaitItem().notes).containsExactly(second, first).inOrder()
      assertThat(arabic.requests).containsExactly(setOf(range.start, range.end))
    }
  }

  private fun states() = NotesPresenter(dao, arabic, {}, {}, {}).let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }
  }

  private class FakeArabicSource : ArabicShareTextSource {
    var installed = false
    val requests = mutableListOf<Set<SuraAyah>>()
    val result = CompletableDeferred<Map<SuraAyah, String>>()

    override suspend fun hasArabicSearchDatabase() = installed
    override suspend fun readVerses(start: SuraAyah, end: SuraAyah) = error("Unexpected range read")

    override suspend fun readAyahTexts(ayahs: Set<SuraAyah>): Map<SuraAyah, String> {
      requests += ayahs
      return result.await()
    }
  }
}
