package com.quran.mobile.bookmark.migration

interface LegacyBookmarksDataSource {
  /** A lookup error must not be treated as a fresh installation. */
  fun hasLegacyDatabase(): Boolean

  fun snapshot(): LegacyBookmarksSnapshot
}
