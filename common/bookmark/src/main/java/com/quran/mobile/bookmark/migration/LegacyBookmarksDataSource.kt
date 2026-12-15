package com.quran.mobile.bookmark.migration

import android.database.sqlite.SQLiteDatabaseCorruptException

/** The legacy file itself is unreadable, as opposed to the database it's imported into. */
class LegacyBookmarksDamagedException : SQLiteDatabaseCorruptException()

interface LegacyBookmarksDataSource {
  /** Throws if it can't tell, rather than reporting a fresh install. */
  fun hasLegacyDatabase(): Boolean

  fun snapshot(): LegacyBookmarksSnapshot
}
