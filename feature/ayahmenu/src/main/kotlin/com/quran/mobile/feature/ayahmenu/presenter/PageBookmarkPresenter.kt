package com.quran.mobile.feature.ayahmenu.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.core.SuggestedReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import com.quran.mobile.feature.ayahmenu.state.readingBookmarksFor
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.readingBookmarkLocation
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.flow.Flow

@AssistedInject
class PageBookmarkPresenter(
  @Assisted private val targets: Flow<ReadingBookmarkTarget.Page>,
  @Assisted private val onShowOthers: (ReadingBookmarkTarget.Page) -> Unit,
  private val readingBookmarksInUse: ReadingBookmarksInUse,
  private val suggestedReadingBookmark: SuggestedReadingBookmark,
  private val readingBookmarkUpdater: ReadingBookmarkUpdater,
  private val quranNaming: QuranNaming
) {
  @AssistedFactory
  fun interface Factory {
    fun create(
      targets: Flow<ReadingBookmarkTarget.Page>,
      onShowOthers: (ReadingBookmarkTarget.Page) -> Unit
    ): PageBookmarkPresenter
  }

  @Composable
  fun present(): PageBookmarkState {
    val currentTarget by targets.collectAsState(null)
    val readingBookmarks by readingBookmarksInUse.bookmarks.collectAsState(null)
    val suggestedType by suggestedReadingBookmark.bookmarkType.collectAsState()

    val target = currentTarget ?: return PageBookmarkState.Loading
    val loadedBookmarks = readingBookmarks ?: return PageBookmarkState.Loading
    return remember(target, loadedBookmarks, suggestedType) {
      val bookmarks = readingBookmarksFor(target, loadedBookmarks, suggestedType)
      val slot = bookmarks.suggested.slot
      PageBookmarkState.Loaded(
        target = target,
        bookmarks = bookmarks,
        locationResolver = quranNaming::readingBookmarkLocation,
        eventSink = { event ->
          when (event) {
            PageBookmarkEvent.Place -> readingBookmarkUpdater.placeReadingBookmark(slot, target, isQuiet = bookmarks.isOnlyOne)
            PageBookmarkEvent.Clear -> readingBookmarkUpdater.clearReadingBookmark(slot, isQuiet = bookmarks.isOnlyOne)
            PageBookmarkEvent.ShowOthers -> onShowOthers(target)
          }
        }
      )
    }
  }
}
