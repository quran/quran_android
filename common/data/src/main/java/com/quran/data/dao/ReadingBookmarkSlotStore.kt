package com.quran.data.dao

import com.quran.data.model.bookmark.ReadingBookmarkType

/** Keeps the reading bookmarks in use on this device, with the names that aren't stored with a place yet. */
interface ReadingBookmarkSlotStore {
  fun load(): Map<ReadingBookmarkType, String?>
  fun save(slots: Map<ReadingBookmarkType, String?>)
}
