package com.quran.mobile.feature.notes.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.feature.notes.sheet.FakeNotesDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotesPresenterTest {
  @get:Rule val dispatcher = TestDispatcherRule()
  private val dao = FakeNotesDao()
  private val arabic = FakeUthmaniSource()
  private val opened = mutableListOf<String>()
  private val shared = mutableListOf<List<Note>>()
  private var share: suspend (List<Note>) -> Unit = { shared += it }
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
      assertThat(arabic.requests).containsExactly(setOf(range.start, range.end), setOf(range.end)).inOrder()
    }
  }

  @Test fun `notes appear before the Uthmani batch of distinct first ayat and survive missing text`() = runTest {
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

  @Test fun `selection follows ids through edits and ends when the last selected note disappears`() = runTest {
    val list = open(second, first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Tap(second.id))
    assertThat(list.state.selectedIds).containsExactly(first.id, second.id)
    dao.notes.value = listOf(first.copy(body = "Updated"))
    runCurrent()
    assertThat(list.state.selectedIds).containsExactly(first.id)
    dao.notes.value = listOf(second)
    runCurrent()
    assertThat(list.state.selectedIds).isEmpty()
    list.send(NotesEvent.Tap(second.id))
    assertThat(opened).containsExactly(second.id)
  }

  @Test fun `tapping the last selected note deselects without opening it`() = runTest {
    val list = open(first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Tap(first.id))
    assertThat(list.state.selectedIds).isEmpty()
    assertThat(opened).isEmpty()
  }

  @Test fun `share uses screen order and a stale Share button cannot share everything`() = runTest {
    val list = open(second, first.copy(id = "other"), first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Tap(second.id))
    val selected = list.state
    list.send(NotesEvent.ShareSelected)
    assertThat(list.state.selectedIds).isEmpty()
    selected.eventSink(NotesEvent.ShareSelected)
    runCurrent()
    assertThat(shared).containsExactly(listOf(second, first))
  }

  @Test fun `share all excludes pending and committing deletes and ignores empty lists`() = runTest {
    val list = open(second, first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    list.send(NotesEvent.ShareAll)
    advanceTimeBy(4_001)
    list.send(NotesEvent.ShareAll)
    list.send(NotesEvent.LongPress(second.id))
    list.send(NotesEvent.Delete)
    list.send(NotesEvent.ShareAll)
    assertThat(shared).containsExactly(listOf(second), listOf(second))
  }

  @Test fun `both actions ignore a second share and stopping cancels the first`() = runTest {
    val gate = CompletableDeferred<Unit>()
    var attempts = 0
    share = {
      attempts++
      gate.await()
      shared += it
    }
    val list = open(first, second)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.ShareSelected)
    list.send(NotesEvent.ShareAll)
    assertThat(attempts).isEqualTo(1)
    list.send(NotesEvent.Stop)
    gate.complete(Unit)
    runCurrent()
    assertThat(shared).isEmpty()
    assertThat(list.state.shareFailed).isFalse()
    list.send(NotesEvent.ShareAll)
    assertThat(shared).containsExactly(listOf(first, second))
  }

  @Test fun `a failed share can be dismissed and retried`() = runTest {
    share = { throw java.io.IOException() }
    val list = open(first)
    list.send(NotesEvent.ShareAll)
    assertThat(list.state.shareFailed).isTrue()
    list.send(NotesEvent.DismissError)
    assertThat(list.state.shareFailed).isFalse()
    share = { shared += it }
    list.send(NotesEvent.ShareAll)
    assertThat(shared).containsExactly(listOf(first))
  }

  @Test fun `Undo restores the latest versions in DAO order and stale taps cannot open pending notes`() = runTest {
    val list = open(second, first)
    val stale = list.state
    list.send(NotesEvent.LongPress(second.id))
    list.send(NotesEvent.Delete)
    assertThat(list.state.notes).containsExactly(first)
    assertThat(list.state.selectedIds).isEmpty()
    stale.eventSink(NotesEvent.Tap(second.id))
    stale.eventSink(NotesEvent.LongPress(second.id))
    val edited = second.copy(body = "Edited elsewhere")
    dao.notes.value = listOf(first, edited)
    runCurrent()
    assertThat(opened).isEmpty()
    assertThat(list.state.notes).containsExactly(first)
    assertThat(list.state.selectedIds).isEmpty()
    list.send(NotesEvent.Undo)
    assertThat(list.state.notes).containsExactly(first, edited).inOrder()
    advanceTimeBy(5_000)
    assertThat(dao.deletes).isEmpty()
  }

  @Test fun `duplicate swipe events cannot extend Undo or queue a second write`() = runTest {
    val list = open(first, second)
    val swipe = NotesEvent.DeleteNote(first.id)
    list.send(swipe)
    advanceTimeBy(3_000)
    list.send(swipe)
    advanceTimeBy(1_001)
    assertThat(dao.deletes).containsExactly(first.id)
    list.send(swipe)
    assertThat(list.state.pendingCount).isEqualTo(0)
    assertThat(list.state.notes).containsExactly(second)
  }

  @Test fun `a swipe during selection is ignored and a later swipe joins the selection delete`() = runTest {
    val list = open(first, second)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.DeleteNote(second.id))
    assertThat(list.state.pendingCount).isEqualTo(0)
    list.send(NotesEvent.Delete)
    advanceTimeBy(3_000)
    list.send(NotesEvent.DeleteNote(second.id))
    advanceTimeBy(2_000)
    assertThat(list.state.pendingCount).isEqualTo(2)
    list.send(NotesEvent.Undo)
    assertThat(list.state.notes).containsExactly(first, second).inOrder()
    advanceTimeBy(5_000)
    assertThat(dao.deletes).isEmpty()
  }

  @Test fun `a second delete restarts the four second window for the whole batch`() = runTest {
    val list = open(second, first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    advanceTimeBy(3_000)
    list.send(NotesEvent.LongPress(second.id))
    list.send(NotesEvent.Delete)
    assertThat(list.state.pendingCount).isEqualTo(2)
    assertThat(list.state.notes).isEmpty()
    advanceTimeBy(4_000)
    assertThat(dao.deletes).isEmpty()
    runCurrent()
    assertThat(dao.deletes).containsExactly(first.id, second.id)
    assertThat(list.state.pendingCount).isEqualTo(0)
    list.send(NotesEvent.Undo)
    list.send(NotesEvent.Tap(first.id))
    assertThat(opened).isEmpty()
    assertThat(list.state.notes).isEmpty()
  }

  @Test fun `an earlier write finishing cannot reveal its row or clear a later Undo`() = runTest {
    val gate = CompletableDeferred<Boolean>()
    dao.delete = { gate.await() }
    val list = open(second, first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    advanceTimeBy(4_001)
    list.send(NotesEvent.LongPress(second.id))
    list.send(NotesEvent.Delete)
    gate.complete(true)
    runCurrent()
    assertThat(list.state.notes).isEmpty()
    dao.notes.value = listOf(second)
    runCurrent()
    assertThat(list.state.pendingCount).isEqualTo(1)
    assertThat(list.state.notes).isEmpty()
    list.send(NotesEvent.Undo)
    assertThat(list.state.notes).containsExactly(second)
    assertThat(dao.deletes).containsExactly(first.id)
  }

  @Test fun `only failed rows come back and neither false nor an exception stops the batch`() = runTest {
    val third = first.copy(id = "c")
    dao.delete = { id ->
      if (id == first.id) throw IllegalStateException()
      id != second.id
    }
    val list = open(third, second, first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Tap(second.id))
    list.send(NotesEvent.Tap(third.id))
    list.send(NotesEvent.Delete)
    list.send(NotesEvent.Stop)
    assertThat(dao.deletes).containsExactly(first.id, second.id, third.id)
    assertThat(list.state.notes).containsExactly(second, first).inOrder()
    assertThat(list.state.deleteFailed).isTrue()
    list.send(NotesEvent.DismissError)
    assertThat(list.state.deleteFailed).isFalse()
  }

  @Test fun `deleting again clears the earlier failure`() = runTest {
    dao.delete = { false }
    val list = open(first)
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    list.send(NotesEvent.Stop)
    assertThat(list.state.deleteFailed).isTrue()
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    assertThat(list.state.deleteFailed).isFalse()
    list.send(NotesEvent.Undo)
    assertThat(list.state.deleteFailed).isFalse()
  }

  @Test fun `stopping flushes once and the batch finishes after the host is gone`() = runTest {
    val gate = CompletableDeferred<Boolean>()
    dao.delete = { gate.await() }
    dao.notes.value = listOf(second, first)
    states().test {
      awaitItem()
      val send = awaitItem().eventSink
      send(NotesEvent.LongPress(first.id))
      send(NotesEvent.Tap(second.id))
      send(NotesEvent.Delete)
      send(NotesEvent.Stop)
      send(NotesEvent.Stop)
      runCurrent()
      assertThat(dao.deletes).containsExactly(first.id)
      cancelAndIgnoreRemainingEvents()
    }
    gate.complete(true)
    advanceTimeBy(5_000)
    assertThat(dao.deletes).containsExactly(first.id, second.id)
  }

  private fun TestScope.presenter() =
    NotesPresenter(NotesSession(dao, backgroundScope), arabic, opened::add, {}, { share(it) }, {})

  private fun TestScope.states() = presenter().let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }
  }

  private fun TestScope.open(vararg notes: Note): Host {
    dao.notes.value = notes.toList()
    return Host(this)
  }

  private inner class Host(private val test: TestScope) {
    private val presenter = test.presenter()
    private val states = test.backgroundScope.launchMolecule(RecompositionMode.Immediate) { presenter.present() }

    init {
      test.runCurrent()
    }

    val state get() = states.value

    fun send(event: NotesEvent) {
      state.eventSink(event)
      test.runCurrent()
    }
  }

  private class FakeUthmaniSource : UthmaniAyahTextSource {
    var installed = false
    val requests = mutableListOf<Set<SuraAyah>>()
    val result = CompletableDeferred<Map<SuraAyah, String>>()

    override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah) = error("Unexpected range read")

    override suspend fun getUthmaniVerses(ayahs: Set<SuraAyah>): Map<SuraAyah, String> {
      requests += ayahs
      if (!installed) return emptyMap()
      return result.await()
    }
  }
}
