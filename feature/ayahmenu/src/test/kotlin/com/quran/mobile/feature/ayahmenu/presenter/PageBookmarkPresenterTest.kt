package com.quran.mobile.feature.ayahmenu.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.Page
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.test.FakeReadingBookmarksDao
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PageBookmarkPresenterTest {
  private val target = MutableStateFlow<ReadingBookmarkTarget.Page?>(null)
  private val readingBookmarks = FakeReadingBookmarksDao()
  private val updater = FakeReadingBookmarkUpdater()
  private val appScope = AppCoroutineScope()
  private val tracker = ReadingBookmarkTracker(readingBookmarks, appScope)

  @After fun tearDown() {
    appScope.cancel()
  }

  @Test fun `nothing is offered until the page is known`() = runTest {
    states().test {
      assertThat(awaitItem()).isEqualTo(PageBookmarkState.Loading)
      target.value = ReadingBookmarkTarget.Page(50)
      assertThat(awaitItem()).isInstanceOf(PageBookmarkState.Loaded::class.java)
    }
  }

  @Test fun `the page's own bookmark is offered, and the suggested one on other pages`() = runTest {
    suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 42), pin(ReadingBookmarkType.ORANGE, 50))
    target.value = ReadingBookmarkTarget.Page(50)
    states().test {
      val onPage = awaitLoaded().bookmarks
      assertThat(onPage.suggested.slot).isEqualTo(ReadingBookmarkType.ORANGE)
      assertThat(onPage.isSuggestedHere).isTrue()
      assertThat(onPage.others.map { it.slot }).containsExactly(ReadingBookmarkType.TEAL)

      target.value = ReadingBookmarkTarget.Page(51)
      val elsewhere = awaitLoaded().bookmarks
      assertThat(elsewhere.suggested.slot).isEqualTo(ReadingBookmarkType.TEAL)
      assertThat(elsewhere.isSuggestedHere).isFalse()
    }
  }

  @Test fun `a bookmark on the second page on screen is here`() = runTest {
    suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 4))
    target.value = ReadingBookmarkTarget.Page(3, 4)
    states().test {
      assertThat(awaitLoaded().bookmarks.isSuggestedHere).isTrue()
    }
  }

  @Test fun `an ayah bookmark on the page is not a page bookmark`() = runTest {
    suggest(
      ReadingBookmarkType.TEAL,
      AyahReadingBookmark(ReadingBookmarkType.TEAL, 1, 1, Instant.fromEpochSeconds(1))
    )
    target.value = ReadingBookmarkTarget.Page(1)
    states().test {
      assertThat(awaitLoaded().bookmarks.isSuggestedHere).isFalse()
    }
  }

  @Test fun `events act on the bookmark and page that are shown`() = runTest {
    suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 42), pin(ReadingBookmarkType.ORANGE, 50))
    val page = ReadingBookmarkTarget.Page(51)
    target.value = page
    states().test {
      awaitLoaded().eventSink(PageBookmarkEvent.Place)
      assertThat(updater.placements).containsExactly(ReadingBookmarkType.TEAL to page)

      target.value = ReadingBookmarkTarget.Page(50)
      val onPage = awaitLoaded()
      onPage.eventSink(PageBookmarkEvent.Clear)
      assertThat(updater.clears).containsExactly(ReadingBookmarkType.ORANGE)
      assertThat(updater.fromToolbar).containsExactly(true, true)
      onPage.eventSink(PageBookmarkEvent.ShowOthers)
      assertThat(updater.shownTargets).containsExactly(ReadingBookmarkTarget.Page(50))
    }
  }

  @Test fun `the page's ribbon asks for a message, which the toolbar doesn't need`() = runTest {
    suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 50))
    target.value = ReadingBookmarkTarget.Page(50)
    states(isFromToolbar = false).test {
      awaitLoaded().eventSink(PageBookmarkEvent.Clear)
      assertThat(updater.fromToolbar).containsExactly(false)
    }
  }

  @Test fun `only bookmarks on the page itself are here, in the app's order`() = runTest {
    suggest(
      ReadingBookmarkType.TEAL,
      pin(ReadingBookmarkType.ORANGE, 1),
      pin(ReadingBookmarkType.RED, 1),
      AyahReadingBookmark(ReadingBookmarkType.TEAL, 1, 1, Instant.fromEpochSeconds(1))
    )
    target.value = ReadingBookmarkTarget.Page(1)
    states().test {
      assertThat(awaitLoaded().bookmarksHere.map { it.slot })
        .containsExactly(ReadingBookmarkType.RED, ReadingBookmarkType.ORANGE).inOrder()
      target.value = ReadingBookmarkTarget.Page(2)
      assertThat(awaitLoaded().bookmarksHere).isEmpty()
    }
  }

  @Test fun `a bookmark that was just added is offered first`() = runTest {
    suggest(ReadingBookmarkType.ORANGE, pin(ReadingBookmarkType.ORANGE, 42))
    tracker.add(ReadingBookmarkType.TEAL, "Memorization")
    tracker.onOpen(Page(51)).join()
    target.value = ReadingBookmarkTarget.Page(51)
    states().test {
      val bookmarks = awaitLoaded().bookmarks
      assertThat(bookmarks.suggested.name).isEqualTo("Memorization")
      assertThat(bookmarks.others.map { it.slot }).containsExactly(ReadingBookmarkType.ORANGE)
      assertThat(bookmarks.areAllInUse).isFalse()
    }
  }

  @Test fun `one that was just cleared still counts on another page`() = runTest {
    suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 100), pin(ReadingBookmarkType.RED, 101))
    tracker.clear(ReadingBookmarkType.TEAL)
    target.value = ReadingBookmarkTarget.Page(101)
    states().test {
      val bookmarks = awaitLoaded().bookmarks
      assertThat(bookmarks.suggested.slot).isEqualTo(ReadingBookmarkType.RED)
      assertThat(bookmarks.others.map { it.slot }).containsExactly(ReadingBookmarkType.TEAL)
    }

    tracker.onOpen(Page(101)).join()
    states().test { assertThat(awaitLoaded().bookmarks.isOnlyOne).isTrue() }
  }

  private suspend fun suggest(slot: ReadingBookmarkType, vararg bookmarks: ReadingBookmark) {
    readingBookmarks.setReadingBookmarks(*bookmarks)
    tracker.onOpen(Page(1), slot).join()
  }

  private fun states(isFromToolbar: Boolean = true) = PageBookmarkPresenter(
    target.filterNotNull(), isFromToolbar, tracker, updater, FakeQuranNaming
  ).let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }.distinctUntilChanged()
  }

  private suspend fun ReceiveTurbine<PageBookmarkState>.awaitLoaded(): PageBookmarkState.Loaded {
    val state = awaitItem()
    return (if (state == PageBookmarkState.Loading) awaitItem() else state) as PageBookmarkState.Loaded
  }

  private fun pin(slot: ReadingBookmarkType, page: Int) =
    PageReadingBookmark(slot, page, Instant.fromEpochSeconds(1))
}
