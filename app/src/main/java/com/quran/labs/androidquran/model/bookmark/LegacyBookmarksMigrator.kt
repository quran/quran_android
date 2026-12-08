package com.quran.labs.androidquran.model.bookmark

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
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
  private val migrationMutex = Mutex()
  private var completed = false

  suspend fun migrateIfNeeded(): Boolean {
    return migrationMutex.withLock {
      if (!completed) completed = migrate()
      completed
    }
  }

  private suspend fun migrate(): Boolean {
    return withContext(Dispatchers.IO) {
      try {
        val previouslyCompleted = quranSettings.haveMigratedLegacyBookmarksToMobileSync()
        val pageType = migrationState.pendingPageType(currentPageType, previouslyCompleted)
        if (pageType != null) {
          importLegacyBookmarks(pageType)
          migrationState.markComplete()
        }
        if (!previouslyCompleted) quranSettings.setMigratedLegacyBookmarksToMobileSync()
        true
      } catch (exception: CancellationException) {
        throw exception
      } catch (exception: Exception) {
        Timber.e(exception, "Unable to migrate legacy bookmarks to mobile-sync.")
        false
      }
    }
  }

  private suspend fun importLegacyBookmarks(pageType: String) {
    val snapshot = legacyBookmarksDataSource.snapshot()
    if (snapshot.isEmpty()) return

    val quranInfo = QuranInfo(pageProviders.getValue(pageType).getDataSource())
    val data = LegacyBookmarkMigrationNormalizer(quranInfo).normalize(snapshot)
    if (!data.isEmpty()) {
      mobileSyncImporter.importData(data, deleteExisting = false, trackHistory = true)
    }
  }
}
