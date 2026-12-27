package com.quran.data.model.bookmark

import com.quran.shared.persistence.model.ReadingBookmarkSession

/** The reading bookmarks at one moment. mobile-core has the rules, so Android and iOS follow the same ones. */
interface ReadingBookmarks {
  /** All three, the empty ones too, as teal, red, orange. */
  val all: List<ReadingBookmark>

  /** The one to offer at [target]. */
  fun suggested(target: ReadingBookmarkTarget, session: ReadingBookmarkSession): ReadingBookmark
}
