package com.quran.data.model.bookmark

import com.quran.shared.persistence.model.ReadingBookmarkSlot
import com.squareup.moshi.JsonClass

/** Reading bookmark colors, in mobile-sync slot order (1, 2, and 3). */
@JsonClass(generateAdapter = false)
enum class ReadingBookmarkType {
  TEAL, ORANGE, RED
}

fun ReadingBookmarkType.toSyncSlot(): ReadingBookmarkSlot =
  when (this) {
    ReadingBookmarkType.TEAL -> ReadingBookmarkSlot.TEAL
    ReadingBookmarkType.ORANGE -> ReadingBookmarkSlot.ORANGE
    ReadingBookmarkType.RED -> ReadingBookmarkSlot.RED
  }
