package com.quran.data.core

import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType

interface ReadingBookmarkUpdater {
  fun placeReadingBookmark(slot: ReadingBookmarkType, target: ReadingBookmarkTarget, isFromToolbar: Boolean = false)
  /** Adds a bookmark called [name] at [target], in another free color if [slot] was just taken. */
  fun addReadingBookmark(slot: ReadingBookmarkType, name: String, target: ReadingBookmarkTarget)
  fun clearReadingBookmark(slot: ReadingBookmarkType, isFromToolbar: Boolean = false)
  /** Opens the list of reading bookmarks, to place one at [target]. */
  fun showReadingBookmarks(target: ReadingBookmarkTarget)
}
