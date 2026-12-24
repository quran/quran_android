package com.quran.mobile.feature.notes.presenter

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.QuranText
import com.quran.data.dao.NotesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.feature.notes.sheet.FakeNotesDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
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
      assertThat(arabic.requests.toSet()).containsExactly(second.ranges.single(), range)
    }
  }

  @Test fun `notes appear before the verses and survive missing or failed reads`() = runTest {
    val missing = first.copy(id = "c", ranges = listOf(NoteRange(SuraAyah(3, 1), SuraAyah(3, 2))))
    val notes = listOf(first, missing, second)
    val result = CompletableDeferred<List<QuranText>>()
    arabic.read = {
      when (it) {
        range -> throw IllegalStateException()
        missing.ranges.single() -> emptyList()
        else -> result.await()
      }
    }
    states().test {
      awaitItem()
      dao.notes.value = notes
      val loaded = awaitItem()
      assertThat(loaded.notes).isEqualTo(notes)
      assertThat(loaded.arabicText).isEmpty()
      result.complete(listOf(QuranText(2, 35, " وَقُلْنَا يَا آدَمُ ")))
      val hydrated = awaitItem()
      assertThat(hydrated.notes).isEqualTo(notes)
      assertThat(hydrated.arabicText).containsExactly(second.ranges, "وَقُلْنَا يَا آدَمُ")
    }
  }

  @Test fun `a failed read is tried again once and then leaves the last notes`() = runTest {
    var reads = 0
    val failing = object : NotesDao by dao {
      override fun notesFlow() = flow {
        reads++
        emit(listOf(first))
        error("read failed")
      }
    }
    states(NotesSession(failing, backgroundScope)).test {
      awaitItem()
      assertThat(awaitItem().notes).containsExactly(first)
    }
    assertThat(reads).isEqualTo(2)
  }

  @Test fun `the first 20 previews are visible while a later read is suspended`() = runTest {
    val notes = (22 downTo 1).map {
      val ayah = SuraAyah(2, it)
      first.copy(id = it.toString(), ranges = listOf(NoteRange(ayah, ayah)))
    }
    val gate = CompletableDeferred<Unit>()
    arabic.read = { (start, _) ->
      if (start.ayah == 1) gate.await()
      listOf(QuranText(start.sura, start.ayah, "verse ${start.ayah}"))
    }
    val list = open(*notes.toTypedArray())
    val initial = list.state.arabicText
    assertThat(initial).isEqualTo(notes.take(20).associate { it.ranges to "verse ${it.id}" })

    gate.complete(Unit)
    runCurrent()
    assertThat(list.state.arabicText).isEqualTo(notes.associate { it.ranges to "verse ${it.id}" })
    assertThat(initial).hasSize(20)
  }

  @Test fun `notes starting at the same ayah number only the multi-verse preview in range order`() = runTest {
    val extra = NoteRange(SuraAyah(1, 7), SuraAyah(1, 7))
    val multiple = first.copy(ranges = listOf(range, extra))
    val single = second.copy(ranges = listOf(NoteRange(range.start, range.start)))
    val verses = listOf(
      QuranText(1, 7, "وَلَا الضَّالِّينَ"),
      QuranText(2, 33, " قَالَ يَا آدَمُ "),
      QuranText(2, 34, "وَإِذْ قُلْنَا"),
      QuranText(2, 35, "وَقُلْنَا يَا آدَمُ")
    )
    arabic.read = { (start, end) -> verses.filter { SuraAyah(it.sura, it.ayah) in start..end } }
    val list = open(multiple, single)
    assertThat(list.state.arabicText).containsExactly(
      multiple.ranges, "قَالَ يَا آدَمُ ٣٣ وَإِذْ قُلْنَا ٣٤ وَقُلْنَا يَا آدَمُ ٣٥ وَلَا الضَّالِّينَ ٧",
      single.ranges, "قَالَ يَا آدَمُ"
    )
  }

  @Test fun `equal ranges share one read across notes and body edits`() = runTest {
    val other = second.copy(ranges = listOf(range.copy()))
    arabic.read = { listOf(QuranText(2, 33, "قَالَ يَا آدَمُ")) }
    val list = open(other, first)
    val edited = first.copy(body = "Edited", updatedAt = Instant.fromEpochSeconds(3))
    dao.notes.value = listOf(edited, other)
    runCurrent()
    assertThat(list.state.notes).containsExactly(edited, other).inOrder()
    assertThat(list.state.arabicText).containsExactly(first.ranges, "قَالَ يَا آدَمُ")
    assertThat(arabic.requests).containsExactly(range)
  }

  @Test fun `adding a note reads only new ranges and deleting one keeps the remaining text without a read`() = runTest {
    val firstText = "قَالَ يَا آدَمُ"
    val secondText = "وَقُلْنَا يَا آدَمُ"
    val result = CompletableDeferred<List<QuranText>>()
    arabic.read = { if (it == range) listOf(QuranText(2, 33, firstText)) else result.await() }
    val list = open(first)
    assertThat(list.state.arabicText).containsExactly(first.ranges, firstText)
    assertThat(arabic.requests).containsExactly(range)
    arabic.requests.clear()

    dao.notes.value = listOf(second, first)
    runCurrent()
    assertThat(list.state.notes).containsExactly(second, first).inOrder()
    assertThat(list.state.arabicText).containsExactly(first.ranges, firstText)
    result.complete(listOf(QuranText(2, 35, secondText)))
    runCurrent()
    assertThat(list.state.arabicText).containsExactly(first.ranges, firstText, second.ranges, secondText)
    assertThat(arabic.requests).containsExactly(second.ranges.single())
    arabic.requests.clear()

    dao.notes.value = listOf(second)
    runCurrent()
    assertThat(list.state.arabicText).containsExactly(second.ranges, secondText)
    assertThat(arabic.requests).isEmpty()
  }

  @Test fun `a full preview skips later ranges`() = runTest {
    val text = "ب".repeat(600)
    arabic.read = { listOf(QuranText(2, 33, text), QuranText(2, 34, text)) }
    val note = first.copy(ranges = listOf(range, NoteRange(SuraAyah(3, 1), SuraAyah(3, 2))))
    val list = open(note)
    assertThat(list.state.arabicText[note.ranges]).isEqualTo("$text ٣٣ $text ٣٤".take(1_024))
    assertThat(arabic.requests).containsExactly(range)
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

  @Test fun `each result carries its query and a blank query restores DAO order`() = runTest {
    val note = first.copy(body = "**Ṣabr** and gratitude")
    val list = open(second, note)
    list.type("  SABR and ")
    val found = list.state
    assertThat(found.notes).containsExactly(note)
    list.type("**")
    assertThat(found.query).isEqualTo("SABR and")
    assertThat(list.state.notes).isEmpty()
    assertThat(list.state.noMatches).isTrue()
    list.type("   ")
    assertThat(list.state.notes).containsExactly(second, note).inOrder()
    list.type("second")
    assertThat(list.state.notes).containsExactly(second)
    dao.notes.value = listOf(second.copy(body = "Edited"), note)
    runCurrent()
    assertThat(list.state.notes).isEmpty()
  }

  @Test fun `sura matches include later ranges and the middle of a cross-sura range`() = runTest {
    val extra = NoteRange(SuraAyah(3, 1), SuraAyah(3, 2))
    val later = first.copy(ranges = listOf(range, extra))
    val across = second.copy(ranges = listOf(NoteRange(SuraAyah(2, 286), SuraAyah(4, 1))))
    val body = first.copy(id = "c", body = "See Imran")
    val other = second.copy(id = "d")
    val list = open(later, other, across, body)
    list.type(" Imran ")
    assertThat(list.state.notes).containsExactly(later, across, body).inOrder()
  }

  @Test fun `Back leaves selection with its query then clears the query`() = runTest {
    val list = open(first, second)
    list.type("First")
    list.send(NotesEvent.LongPress(first.id))
    assertThat(list.state.selectedIds).containsExactly(first.id)
    list.send(NotesEvent.Back)
    assertThat(list.state.selectedIds).isEmpty()
    assertThat(list.state.query).isEqualTo("First")
    assertThat(list.state.notes).containsExactly(first)
    list.send(NotesEvent.Back)
    assertThat(list.state.query).isEmpty()
    assertThat(list.state.notes).containsExactly(first, second).inOrder()
  }

  @Test fun `selection delete and swipe Undo restore only matches in order`() = runTest {
    val last = first.copy(id = "c")
    val list = open(first, second, last)
    list.type("first")
    list.send(NotesEvent.LongPress(first.id))
    list.send(NotesEvent.Delete)
    assertThat(list.state.notes).containsExactly(last)
    list.send(NotesEvent.DeleteNote(last.id))
    assertThat(list.state.pendingCount).isEqualTo(2)
    assertThat(list.state.noMatches).isTrue()
    list.send(NotesEvent.Undo)
    assertThat(list.state.notes).containsExactly(first, last).inOrder()
    assertThat(list.state.query).isEqualTo("first")
    assertThat(list.state.canShareAll).isFalse()
    list.send(NotesEvent.ShareAll)
    assertThat(shared).isEmpty()
  }

  @Test fun `Share all needs notes and neither a query nor a selection`() = runTest {
    val list = open()
    assertThat(list.state.canShareAll).isFalse()
    dao.notes.value = listOf(first, second)
    runCurrent()
    assertThat(list.state.canShareAll).isTrue()
    list.send(NotesEvent.LongPress(first.id))
    assertThat(list.state.canShareAll).isFalse()
    list.send(NotesEvent.Back)
    list.type("First")
    assertThat(list.state.canShareAll).isFalse()
    list.send(NotesEvent.ClearSearch)
    assertThat(list.state.canShareAll).isTrue()
  }

  @Test fun `a new presenter on the same session restores search before loading notes`() = runTest {
    val session = NotesSession(dao, backgroundScope)
    dao.notes.value = listOf(first, second)
    states(session).test {
      awaitItem()
      awaitItem().search.setTextAndPlaceCursorAtEnd("second")
      assertThat(awaitItem().notes).containsExactly(second)
    }
    states(session).test {
      assertThat(awaitItem().query).isEqualTo("second")
      assertThat(awaitItem().notes).containsExactly(second)
    }
  }

  private fun TestScope.presenter(session: NotesSession = NotesSession(dao, backgroundScope)) =
    NotesPresenter(
      session, arabic,
      matchingSuras = { if (it == "Imran") setOf(3) else emptySet() },
      onOpenNote = opened::add,
      onOpenAyah = {},
      onShare = { share(it) }
    )

  private fun TestScope.states(session: NotesSession = NotesSession(dao, backgroundScope)) =
    presenter(session).let { presenter ->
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

    fun type(query: String) {
      state.search.setTextAndPlaceCursorAtEnd(query)
      test.runCurrent()
    }

    fun send(event: NotesEvent) {
      state.eventSink(event)
      test.runCurrent()
    }
  }

  private class FakeUthmaniSource : UthmaniAyahTextSource {
    val requests = mutableListOf<NoteRange>()
    var read: suspend (NoteRange) -> List<QuranText> = { emptyList() }

    override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText> {
      val range = NoteRange(start, end)
      requests += range
      return read(range)
    }
  }
}
