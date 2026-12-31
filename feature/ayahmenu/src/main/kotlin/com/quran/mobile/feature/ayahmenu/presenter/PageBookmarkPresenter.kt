package com.quran.mobile.feature.ayahmenu.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.isAt
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import com.quran.mobile.feature.ayahmenu.state.readingBookmarksFor
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.readingBookmarkLocation
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.Flow

@AssistedInject
class PageBookmarkPresenter(
  @Assisted private val targets: Flow<ReadingBookmarkTarget.Page>,
  @Assisted private val isFromToolbar: Boolean,
  private val readingBookmarkTracker: ReadingBookmarkTracker,
  private val readingBookmarkUpdater: ReadingBookmarkUpdater,
  private val quranNaming: QuranNaming
) {
  @AssistedFactory
  fun interface Factory {
    fun create(targets: Flow<ReadingBookmarkTarget.Page>, isFromToolbar: Boolean): PageBookmarkPresenter
  }

  @Composable
  fun present(): PageBookmarkState {
    val currentTarget by targets.collectAsState(null)
    val readingBookmarks by readingBookmarkTracker.bookmarks.collectAsState(null)
    val session by readingBookmarkTracker.session.collectAsState()

    val target = currentTarget ?: return PageBookmarkState.Loading
    val loadedBookmarks = readingBookmarks ?: return PageBookmarkState.Loading
    return remember(target, loadedBookmarks, session) {
      val bookmarks = readingBookmarksFor(target, loadedBookmarks, session)
      val slot = bookmarks.suggested.slot
      PageBookmarkState.Loaded(
        target = target,
        bookmarks = bookmarks,
        bookmarksHere = loadedBookmarks.all.filter { it.isAt(target) }.toImmutableList(),
        locationResolver = quranNaming::readingBookmarkLocation,
        eventSink = { event ->
          when (event) {
            PageBookmarkEvent.Place -> readingBookmarkUpdater.placeReadingBookmark(slot, target, isFromToolbar)
            PageBookmarkEvent.Clear -> readingBookmarkUpdater.clearReadingBookmark(slot, isFromToolbar)
            PageBookmarkEvent.ShowOthers -> readingBookmarkUpdater.showReadingBookmarks(target)
          }
        }
      )
    }
  }
}
