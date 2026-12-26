package com.quran.data.core

import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType

interface ReadingBookmarkUpdater {
  /** A quiet change only shows a message when the bookmark leaves another place. */
  fun placeReadingBookmark(slot: ReadingBookmarkType, target: ReadingBookmarkTarget, isQuiet: Boolean = false)
  fun clearReadingBookmark(slot: ReadingBookmarkType, isQuiet: Boolean = false)
}
