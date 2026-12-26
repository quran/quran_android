package com.quran.mobile.feature.ayahmenu.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.LastJumpLocation
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkSelector
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.core.SuggestedReadingBookmark
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.Page
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PageBookmarkPresenterTest {
  private val target = MutableStateFlow<ReadingBookmarkTarget.Page?>(null)
  private val readingBookmarks = FakeReadingBookmarksDao()
  private val updater = FakeReadingBookmarkUpdater()
  private val appScope = AppCoroutineScope()
  private val inUse = ReadingBookmarksInUse(readingBookmarks, FakeReadingBookmarkSlotStore(), appScope)
  private val suggestion = SuggestedReadingBookmark(
    LastJumpLocation(), inUse, ReadingBookmarkSelector(QuranInfo(FakeQuranDataSource)), appScope
  )
  private val shownTargets = mutableListOf<ReadingBookmarkTarget.Page>()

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
      onPage.eventSink(PageBookmarkEvent.ShowOthers)
      assertThat(shownTargets).containsExactly(ReadingBookmarkTarget.Page(50))
    }
  }

  @Test fun `changes are quiet only with one bookmark in use`() = runTest {
    target.value = ReadingBookmarkTarget.Page(51)
    states().test {
      val only = awaitLoaded()
      assertThat(only.bookmarks.isOnlyOne).isTrue()
      only.eventSink(PageBookmarkEvent.Place)

      suggest(ReadingBookmarkType.TEAL, pin(ReadingBookmarkType.TEAL, 42), pin(ReadingBookmarkType.ORANGE, 50))
      val several = expectMostRecentItem() as PageBookmarkState.Loaded
      assertThat(several.bookmarks.isOnlyOne).isFalse()
      several.eventSink(PageBookmarkEvent.Place)
      assertThat(updater.quiet).containsExactly(true, false).inOrder()
    }
  }

  @Test fun `an unplaced suggestion does not stay once bookmarks are placed`() = runTest {
    inUse.clear(ReadingBookmarkType.TEAL)
    suggestion.bookmarkType.first { it == ReadingBookmarkType.TEAL }
    readingBookmarks.bookmarks.value = listOf(
      PageReadingBookmark(ReadingBookmarkType.TEAL, 42, Instant.fromEpochSeconds(1)),
      PageReadingBookmark(ReadingBookmarkType.RED, 50, Instant.fromEpochSeconds(2))
    )
    withContext(Dispatchers.Default) {
      withTimeout(5.seconds) { suggestion.bookmarkType.first { it == ReadingBookmarkType.RED } }
    }
  }

  @Test fun `a bookmark that was just added is offered first`() = runTest {
    suggest(ReadingBookmarkType.ORANGE, pin(ReadingBookmarkType.ORANGE, 42))
    inUse.add("Memorization")
    suggestion.bookmarkType.first { it == ReadingBookmarkType.TEAL }
    target.value = ReadingBookmarkTarget.Page(51)
    states().test {
      val bookmarks = awaitLoaded().bookmarks
      assertThat(bookmarks.suggested.name).isEqualTo("Memorization")
      assertThat(bookmarks.others.map { it.slot }).containsExactly(ReadingBookmarkType.ORANGE)
      assertThat(bookmarks.areAllInUse).isFalse()
    }
  }

  private suspend fun suggest(slot: ReadingBookmarkType, vararg bookmarks: ReadingBookmark) {
    readingBookmarks.bookmarks.value = bookmarks.toList()
    suggestion.onJump(Page(1), slot)
    suggestion.bookmarkType.first { it == slot }
  }

  private fun states() = PageBookmarkPresenter(
    target.filterNotNull(), { shownTargets += it }, inUse, suggestion, updater, FakeQuranNaming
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
