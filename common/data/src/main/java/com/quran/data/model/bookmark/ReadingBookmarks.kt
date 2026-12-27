package com.quran.data.model.bookmark

import com.quran.shared.persistence.model.ReadingBookmarkSession

/** The reading bookmarks at one moment. mobile-core has the rules, so Android and iOS follow the same ones. */
interface ReadingBookmarks {
  /** All three, the empty ones too, as teal, red, orange. */
  val all: List<ReadingBookmark>

  /** Those with a name or a place, or an empty teal when there are none. */
  val enabled: List<ReadingBookmark>

  /** The colors a new one can take. */
  val slotsToAdd: List<ReadingBookmarkType>

  /** The one to offer at [target]. */
  fun suggested(target: ReadingBookmarkTarget, session: ReadingBookmarkSession): ReadingBookmark

  /** Those in use, with [slot] and the last one used, which may have just been cleared. */
  fun inUseWith(slot: ReadingBookmarkType, session: ReadingBookmarkSession): List<ReadingBookmark> =
    all.filter { it.slot == slot || it.slot.toSyncSlot() == session.lastUsed || it.slot !in slotsToAdd }
}
