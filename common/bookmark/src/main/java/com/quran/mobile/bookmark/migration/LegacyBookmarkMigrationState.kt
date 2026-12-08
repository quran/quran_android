package com.quran.mobile.bookmark.migration

import com.quran.shared.persistence.QuranDatabase

class LegacyBookmarkMigrationState(database: QuranDatabase) {
  private val queries = database.key_value_storeQueries

  /**
   * Returns the page type chosen on the first attempt, or null after migration. The choice must
   * reach the destination database before import so even a retry immediately after commit uses
   * the same page boundaries. Older installations may already have completed the migration.
   */
  fun pendingPageType(currentPageType: String, previouslyCompleted: Boolean): String? {
    val state = queries.transactionWithResult {
      queries.getValue(KEY).executeAsOneOrNull() ?: run {
        val initial = if (previouslyCompleted) COMPLETE else currentPageType
        queries.putValue(KEY, initial)
        initial
      }
    }
    return state.takeUnless { it == COMPLETE }
  }

  fun markComplete() {
    queries.putValue(KEY, COMPLETE)
  }

  private companion object {
    const val KEY = "android.legacyBookmarksMigration"
    const val COMPLETE = "complete"
  }
}
