package com.quran.labs.androidquran.model.bookmark

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.page.provider.QuranDataModule
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.bookmark.importdata.MobileSyncImportData
import com.quran.mobile.bookmark.importdata.MobileSyncImportResult
import com.quran.mobile.bookmark.importdata.MobileSyncImporter
import com.quran.mobile.bookmark.importdata.toMobileSyncImportResult
import com.quran.mobile.bookmark.importdata.toPersistenceImportData
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationState
import com.quran.mobile.bookmark.migration.LegacyBookmarksDataSource
import com.quran.mobile.bookmark.migration.LegacyBookmarksSnapshot
import com.quran.shared.persistence.MobileSyncDatabase
import com.quran.shared.persistence.MobileSyncSchema
import com.quran.shared.persistence.repository.importdata.PersistenceImportRepositoryImpl
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], qualifiers = "en")
class LegacyBookmarkMigrationReplayTest {
  private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, schema = MobileSyncSchema)

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
    driver.close()
  }

  @Test
  fun `retry after import commits under Madani does not add Shemerly bookmarks or recents`() = runTest {
    val app = ApplicationProvider.getApplicationContext<Application>()
    QuranSettings.setInstance(null)
    val settings = QuranSettings.getInstance(app)
    val source = object : LegacyBookmarksDataSource {
      override fun snapshot() = LegacyBookmarksSnapshot(
        tags = emptyList(),
        bookmarks = listOf(Bookmark("1", null, null, page = 50, timestamp = 1000L)),
        recentPages = listOf(RecentPage(50, Instant.fromEpochSeconds(1000)))
      )
    }
    val providers = mapOf(
      "madani" to QuranDataModule.provideMadaniPageSet(),
      "shemerly" to QuranDataModule.provideShemerlyPageSet()
    )
    val database = MobileSyncDatabase(driver)
    val repository = PersistenceImportRepositoryImpl(database.quran, database.synced)
    val imports = mutableListOf<MobileSyncImportResult>()
    val importer = object : MobileSyncImporter {
      override suspend fun importData(
        data: MobileSyncImportData,
        deleteExisting: Boolean,
        trackHistory: Boolean
      ): MobileSyncImportResult {
        val result = repository.importData(data.toPersistenceImportData(app), deleteExisting, trackHistory)
          .toMobileSyncImportResult()
        imports += result
        if (imports.size == 1) error("Interrupted after the SDK committed the import")
        return result
      }
    }
    fun migrator(pageType: String) = LegacyBookmarksMigrator(
      quranSettings = settings,
      legacyBookmarksDataSource = source,
      migrationState = LegacyBookmarkMigrationState(database.quran),
      currentPageType = pageType,
      pageProviders = providers,
      mobileSyncImporter = importer
    )

    assertThat(migrator("madani").migrateIfNeeded()).isFalse()
    assertThat(migrator("shemerly").migrateIfNeeded()).isTrue()
    assertThat(imports.map { it.collectionBookmarksImported }).containsExactly(2, 0).inOrder()
    assertThat(imports.map { it.readingSessionsImported }).containsExactly(1, 0).inOrder()
  }
}
