package com.quran.mobile.feature.ayahmenu.state

import android.content.Context
import androidx.compose.runtime.Immutable
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget

@Immutable
sealed interface PageBookmarkState {
  data object Loading : PageBookmarkState

  data class Loaded(
    val target: ReadingBookmarkTarget.Page,
    val bookmarks: AyahMenuReadingBookmarks,
    val locationResolver: (Context, ReadingBookmark) -> String?,
    val eventSink: (PageBookmarkEvent) -> Unit
  ) : PageBookmarkState
}

sealed interface PageBookmarkEvent {
  data object Place : PageBookmarkEvent
  data object Clear : PageBookmarkEvent
  data object ShowOthers : PageBookmarkEvent
}
