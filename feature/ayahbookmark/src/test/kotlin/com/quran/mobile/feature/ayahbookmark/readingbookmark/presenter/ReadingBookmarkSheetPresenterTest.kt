package com.quran.mobile.feature.ayahbookmark.readingbookmark.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarkType.ORANGE
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeReadingBookmarksDao
import com.quran.mobile.feature.ayahbookmark.readingbookmark.FakeQuranNaming
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ReadingBookmarkAction
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetEvent
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReadingBookmarkSheetPresenterTest {
  private val scope = AppCoroutineScope()
  private val dao = FakeReadingBookmarksDao()
  private val target = ReadingBookmarkTarget.Page(77)
  private val actions = mutableListOf<ReadingBookmarkAction>()

  @After fun tearDown() {
    scope.cancel()
  }

  @Test fun `a new one takes the first free color, until all three are in use`() = runTest {
    dao.setReadingBookmarks(placed(TEAL), placed(RED))
    states().test {
      val state = awaitState { it.newSlot != null }
      assertThat(state.newSlot).isEqualTo(ORANGE)
      assertThat(state.slots.map { it.slot }).containsExactly(TEAL, RED).inOrder()

      dao.setReadingBookmarks(placed(TEAL), placed(RED), placed(ORANGE))
      awaitState { it.newSlot == null && it.slots.size == 3 }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `naming it adds it where the sheet was opened, and canceling returns to the sheet`() = runTest {
    dao.setReadingBookmarks(placed(TEAL), placed(RED))
    states().test {
      val sink = awaitState { it.newSlot != null }.eventSink
      sink(ReadingBookmarkSheetEvent.StartNew)
      awaitState { it.isNamingNew }
      sink(ReadingBookmarkSheetEvent.CancelNew)
      assertThat(awaitState { !it.isNamingNew }.isDismissed).isFalse()
      assertThat(actions).isEmpty()

      sink(ReadingBookmarkSheetEvent.StartNew)
      awaitState { it.isNamingNew }
      sink(ReadingBookmarkSheetEvent.AddNew(ORANGE, "Tafsir"))
      awaitState { it.isDismissed && !it.isNamingNew }
      assertThat(actions).containsExactly(ReadingBookmarkAction.Add(ORANGE, "Tafsir", target))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `without the sheet it starts with the name, and canceling closes everything`() = runTest {
    dao.setReadingBookmarks(placed(TEAL))
    states(isAddingOnly = true).test {
      val state = awaitState { it.newSlot != null }
      assertThat(state.newSlot).isEqualTo(RED)
      assertThat(state.isNamingNew).isTrue()

      state.eventSink(ReadingBookmarkSheetEvent.CancelNew)
      awaitState { it.isDismissed }
      assertThat(actions).isEmpty()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `without the sheet it closes if other devices take every color`() = runTest {
    dao.setReadingBookmarks(placed(TEAL))
    states(isAddingOnly = true).test {
      assertThat(awaitState { it.newSlot != null }.isDismissed).isFalse()
      dao.setReadingBookmarks(placed(TEAL), placed(RED), placed(ORANGE))
      awaitState { it.isDismissed }
      cancelAndIgnoreRemainingEvents()
    }
  }

  private fun states(isAddingOnly: Boolean = false) = ReadingBookmarkSheetPresenter(
    target, isNested = false, isAddingOnly, { actions += it },
    ReadingBookmarkTracker(dao, scope), FakeQuranNaming, QuranInfo(MadaniDataSource()), scope
  ).let { presenter -> moleculeFlow(RecompositionMode.Immediate) { presenter.present() } }

  private suspend fun ReceiveTurbine<ReadingBookmarkSheetState>.awaitState(
    matches: (ReadingBookmarkSheetState) -> Boolean
  ): ReadingBookmarkSheetState {
    while (true) {
      val state = awaitItem()
      if (matches(state)) return state
    }
  }

  private fun placed(slot: ReadingBookmarkType) = PageReadingBookmark(slot, 50, Instant.fromEpochSeconds(1))
}
