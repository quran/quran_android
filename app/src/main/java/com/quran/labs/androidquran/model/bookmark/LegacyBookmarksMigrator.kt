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
import com.quran.mobile.bookmark.migration.LegacyBookmarksDamagedException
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
  class Failure(val storageFull: Boolean, val canRetry: Boolean, val damaged: Boolean) {
    // whether this process already prompted
    internal var dismissed = false
  }

  private val migrationMutex = Mutex()
  private val lastFailure = MutableStateFlow<Failure?>(null)
  val failure = lastFailure.asStateFlow()
  private val retrying = MutableStateFlow(false)
  val isRetrying = retrying.asStateFlow()
  private var checked = false

  /**
   * Runs once per process, or again for [retry] after that failure. Returns true when there is
   * nothing to warn about.
   */
  suspend fun migrateIfNeeded(retry: Failure? = null): Boolean = migrationMutex.withLock {
    val previous = lastFailure.value
    val retryRequested = retry != null && retry === previous && retry.canRetry
    if (checked && !retryRequested) return previous == null
    retrying.value = retryRequested
    try {
      withContext(Dispatchers.IO) {
        val result = try {
          migrate()
          null
        } catch (e: Exception) {
          // only the caller's cancellation aborts; an importer's own counts as a failure
          currentCoroutineContext().ensureActive()
          val causes = generateSequence<Throwable>(e) { it.cause }.take(10).toList()
          if (previous == null && e !is CancellationException) {
            // messages can contain bookmark data
            Timber.e(IllegalStateException("Legacy bookmark migration failed: ${causes.last().javaClass.simpleName}"))
          }
          val damaged = causes.any { it is LegacyBookmarksDamagedException }
          Failure(
            storageFull = causes.any { it is SQLiteFullException || (it is ErrnoException && it.errno == OsConstants.ENOSPC) },
            // SQLDelight can leave a stale transaction on the worker after a SQLite failure
            canRetry = causes.none { it is SQLiteException },
            damaged = damaged
          ).takeUnless { damaged && quranSettings.sawDamagedLegacyBookmarksNotice() }
        }
        // inside withContext, so a caller cancelled after a retry commits still records it
        checked = true
        lastFailure.value = result
        result == null
      }
    } finally {
      retrying.value = false
    }
  }

  /** Answers this process's prompt. A damaged file is only reported once. */
  fun dismiss(failure: Failure) {
    failure.dismissed = true
    if (failure.damaged) {
      quranSettings.setSawDamagedLegacyBookmarksNotice()
      lastFailure.compareAndSet(failure, null)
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

  // nothing is missing; leaving the flags unset replays the import next launch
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
