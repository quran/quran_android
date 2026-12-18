package com.quran.mobile.feature.notes.sheet

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AyahNotesPresenterTest {
  private val dao = FakeNotesDao()
  private val selection = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  private val outside = NoteRange(SuraAyah(2, 36), SuraAyah(2, 40))

  @Test fun `includes each overlapping note once in newest first order across ranges and suras`() = runTest {
    val startsAtEnd = note("last", 4, NoteRange(selection.end, SuraAyah(3, 1)))
    val spansStart = note("first", 2, NoteRange(SuraAyah(1, 7), selection.start))
    val multiple = note("both", 1, outside, NoteRange(selection.start, selection.start), selection)

    states().test {
      awaitItem()
      dao.notes.value = listOf(startsAtEnd, note("unrelated", 3, outside), spansStart, multiple)
      val state = awaitItem()
      assertThat(state.isDismissed).isFalse()
      assertThat(state.notes).containsExactly(startsAtEnd, spansStart, multiple).inOrder()
    }
  }

  @Test fun `a single ayah follows edits and additions and closes when its last match disappears`() = runTest {
    val single = NoteRange(selection.start, selection.start)
    val first = note("first", 1, selection)
    val second = note("second", 2, single)
    val edited = first.copy(body = "Updated text", updatedAt = Instant.fromEpochSeconds(3))

    states(single).test {
      awaitItem()
      dao.notes.value = listOf(first)
      assertThat(awaitItem().notes).containsExactly(first)
      dao.notes.value = listOf(second, first)
      assertThat(awaitItem().notes).containsExactly(second, first).inOrder()
      dao.notes.value = listOf(edited, second)
      assertThat(awaitItem().notes).containsExactly(edited, second).inOrder()
      dao.notes.value = listOf(note("other", 4, outside))
      assertThat(awaitItem().isDismissed).isTrue()
    }
  }

  @Test fun `waits for the first load before closing on an empty result`() = runTest {
    states().test {
      assertThat(awaitItem().isDismissed).isFalse()
      dao.notes.value = emptyList()
      assertThat(awaitItem().isDismissed).isTrue()
    }
  }

  private fun states(range: NoteRange = selection) = AyahNotesPresenter(dao, range, {}, { _, _ -> }).let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }
  }

  private fun note(id: String, time: Long, vararg ranges: NoteRange) =
    Note(id, "Example note", ranges.toList(), Instant.fromEpochSeconds(time))
}
