package com.quran.labs.androidquran.model.bookmark

import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import android.system.ErrnoException
import android.system.OsConstants
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.bookmark.importdata.MobileSyncImporter
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationNormalizer
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationState
import com.quran.mobile.bookmark.migration.LegacyBookmarksDataSource
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber

@SingleIn(AppScope::class)
class LegacyBookmarksMigrator @Inject constructor(
  private val quranSettings: QuranSettings,
  private val legacyBookmarksDataSource: LegacyBookmarksDataSource,
  private val migrationState: LegacyBookmarkMigrationState,
  @param:Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE) private val currentPageType: String,
  private val pageProviders: Map<@JvmSuppressWildcards String, @JvmSuppressWildcards PageProvider>,
  private val mobileSyncImporter: MobileSyncImporter
) {
  class Failure(val storageFull: Boolean, val canRetry: Boolean) {
    // Continue dismisses only this prompt. The library still shows the warning.
    internal var dismissed = false
  }

  private val migrationMutex = Mutex()
  private val lastFailure = MutableStateFlow<Failure?>(null)
  val failure = lastFailure.asStateFlow()
  private var checked = false

  /**
   * The widget and restored activities share the launch attempt. Only Retry or a new
   * launcher entry can supply the previous failure. Concurrent retries share one result.
   * Returns true when there is no missing data to warn about, even if a marker was deferred.
   */
  suspend fun migrateIfNeeded(retry: Failure? = null): Boolean = migrationMutex.withLock {
    val previous = lastFailure.value
    val retryRequested = retry != null && retry === previous && retry.canRetry
    if (checked && !retryRequested) return previous == null
    withContext(Dispatchers.IO) {
      val result = try {
        migrate()
        null
      } catch (e: Exception) {
        // An independently cancelled importer must not abort launch. Respect caller cancellation.
        currentCoroutineContext().ensureActive()
        val causes = generateSequence<Throwable>(e) { it.cause }.take(10).toList()
        val full = causes.any { it is SQLiteFullException || (it is ErrnoException && it.errno == OsConstants.ENOSPC) }
        if (previous == null && e !is CancellationException) {
          // Exception messages can include the user's bookmark or collection data.
          Timber.e(IllegalStateException("Legacy bookmark migration failed: ${causes.last().javaClass.simpleName}"))
        }
        // SQLDelight 2.4.1 can leave a stale transaction on the worker after a SQLite failure.
        Failure(full, canRetry = causes.none { it is SQLiteException })
      }
      // The caller can be cancelled on the way back to Main after a retry has committed.
      checked = true
      lastFailure.value = result
      result == null
    }
  }

  private suspend fun migrate() {
    val adopted = quranSettings.haveMigratedLegacyBookmarksToMobileSync()
    val pageType = try {
      migrationState.pendingPageType(quranSettings.legacyBookmarkPageType(currentPageType), adopted)
    } catch (e: Exception) {
      if (e is CancellationException || (!adopted && legacyBookmarksDataSource.hasLegacyDatabase())) throw e
      return deferMarker(e)
    }
    if (pageType != null) {
      importLegacyBookmarks(pageType)
      currentCoroutineContext().ensureActive()
      try {
        migrationState.markComplete()
      } catch (e: Exception) {
        return deferMarker(e)
      }
    }
    if (!adopted) quranSettings.setMigratedLegacyBookmarksToMobileSync()
  }

  // No data is missing. Leave the durable flags untouched for a tracked replay on next launch.
  private fun deferMarker(e: Exception) {
    if (e is CancellationException) throw e
    Timber.w("Legacy bookmark marker deferred (%s)", e.javaClass.simpleName)
  }

  private suspend fun importLegacyBookmarks(pageType: String) {
    val snapshot = legacyBookmarksDataSource.snapshot()
    if (snapshot.isEmpty()) return

    val quranInfo = QuranInfo(pageProviders.getValue(pageType).getDataSource())
    val data = LegacyBookmarkMigrationNormalizer(quranInfo).normalize(snapshot)
    if (!data.isEmpty()) {
      currentCoroutineContext().ensureActive()
      mobileSyncImporter.importData(data, deleteExisting = false, trackHistory = true)
    }
    if (snapshot.bookmarks.any { it.isPageBookmark() }) {
      quranSettings.offerOldPageBookmarksCard()
    }
  }
}
