package com.quran.data.model.bookmark

import com.squareup.moshi.JsonClass

/** Reading bookmark colors, in mobile-sync slot order (1, 2, and 3). */
@JsonClass(generateAdapter = false)
enum class ReadingBookmarkType {
  TEAL, ORANGE, RED
}
