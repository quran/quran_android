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

  // Every upgrade works on a fresh copy. Keep synthesized dates stable for SDK replay fingerprints.
  internal fun fallbackTimestamp(): Long =
    queries.getValue(LAST_PAGE_SECONDS).executeAsOneOrNull()?.toLong()
      ?: (System.currentTimeMillis() / 1000).also { queries.putValue(LAST_PAGE_SECONDS, it.toString()) }

  fun markComplete() {
    queries.putValue(KEY, COMPLETE)
  }

  private companion object {
    const val KEY = "android.legacyBookmarksMigration"
    const val LAST_PAGE_SECONDS = "android.legacyBookmarksMigration.lastPageSeconds"
    const val COMPLETE = "complete"
  }
}
