package com.quran.mobile.feature.ayahmenu.state

import android.content.Context
import androidx.compose.runtime.Immutable
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import kotlinx.collections.immutable.ImmutableList

@Immutable
sealed interface PageBookmarkState {
  data object Loading : PageBookmarkState

  data class Loaded(
    val target: ReadingBookmarkTarget.Page,
    val bookmarks: AyahMenuReadingBookmarks,
    /** The ones on this page itself, not on an ayah of it. */
    val bookmarksHere: ImmutableList<ReadingBookmark>,
    val locationResolver: (Context, ReadingBookmark) -> String?,
    val eventSink: (PageBookmarkEvent) -> Unit
  ) : PageBookmarkState
}

sealed interface PageBookmarkEvent {
  data object Place : PageBookmarkEvent
  data object Clear : PageBookmarkEvent
  data object ShowOthers : PageBookmarkEvent
}
