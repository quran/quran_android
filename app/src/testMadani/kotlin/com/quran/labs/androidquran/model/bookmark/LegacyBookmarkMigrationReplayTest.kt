package com.quran.labs.androidquran.model.bookmark

import android.app.Application
import android.content.DialogInterface
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Bundle
import android.os.Looper
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.system.StructStat
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.google.common.truth.Truth.assertThat
import com.quran.data.page.provider.QuranDataModule
import com.quran.labs.androidquran.BookmarksDatabase
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.ShortcutsActivity
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.widget.BookmarksWidgetListProvider
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.importdata.MobileSyncImportData
import com.quran.mobile.bookmark.importdata.MobileSyncImportResult
import com.quran.mobile.bookmark.importdata.MobileSyncImporter
import com.quran.mobile.bookmark.importdata.toMobileSyncImportResult
import com.quran.mobile.bookmark.importdata.toPersistenceImportData
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationState
import com.quran.mobile.bookmark.migration.LegacyBookmarksDataSourceImpl
import com.quran.shared.persistence.DriverFactory
import com.quran.shared.persistence.MobileSyncDatabase
import com.quran.shared.persistence.MobileSyncSchema
import com.quran.shared.persistence.di.PersistenceModule
import com.quran.shared.persistence.repository.PersistenceResetRepositoryImpl
import com.quran.shared.persistence.repository.importdata.PersistenceImportRepositoryImpl
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowDialog
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33], qualifiers = "en", shadows = [LegacyFileStat::class])
class LegacyBookmarkMigrationReplayTest {
  private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, schema = MobileSyncSchema)

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
    driver.close()
  }

  @Test
  fun `retry after import commits under Madani does not add Shemerly bookmarks or recents`() = runTest {
    replayAfterInterruption(1)
  }

  @Test
  fun `replaying version three after logout does not recreate a visit with an invalid date`() = runTest {
    replayAfterInterruption(3, logout = true)
  }

  @Test
  @Config(application = TestApplication::class)
  fun `widget failure stays silent and a damaged file is reported once`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val original = app.getDatabasePath("bookmarks.db")
    original.writeText("unreadable")
    val widget = BookmarksWidgetListProvider(app)
    assertThat(widget.count).isEqualTo(1)
    assertThat(widget.getViewAt(0).layoutId).isEqualTo(R.layout.bookmark_migration_pending)
    assertThat(ShadowDialog.getLatestDialog()).isNull()
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      controller.setup()
      val dialog = ShadowDialog.getLatestDialog() as AlertDialog
      assertThat(dialog.getButton(DialogInterface.BUTTON_NEGATIVE).isShown).isFalse()
      dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
      shadowOf(Looper.getMainLooper()).idle()
      controller.recreate()
      assertThat(ShadowDialog.getLatestDialog()).isSameInstanceAs(dialog)
      assertThat(dialog.isShowing).isFalse()
      assertThat(controller.get().isFinishing).isFalse()
      assertThat(widget.legacyBookmarksMigrator.failure.value).isNull()
      widget.onDataSetChanged()
      assertThat(widget.count).isEqualTo(0)
      assertThat(app.quranSettings.sawDamagedLegacyBookmarksNotice()).isTrue()
      assertThat(app.quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
      assertThat(original.readText()).isEqualTo("unreadable")
    }
  }

  @Test
  @Config(application = TestApplication::class)
  fun `restoring the last page shortcut opens the page from migrated history`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val original = app.getDatabasePath("bookmarks.db")
    JdbcSqliteDriver("jdbc:sqlite:$original", schema = BookmarksDatabase.Schema).use { legacy ->
      legacy.execute(null, "INSERT INTO last_pages(page) VALUES (50)", 0)
    }
    try {
      assertRestoredShortcutOpens(app, page = 50, migrationFailed = false)
    } finally {
      // The SDK shares its database across Robolectric applications.
      val database = PersistenceModule.provideMobileSyncDatabase(DriverFactory(app))
      PersistenceResetRepositoryImpl(database.synced).deleteAllData()
      database.quran.key_value_storeQueries.removeValue("android.legacyBookmarksMigration")
    }
  }

  @Test
  @Config(application = TestApplication::class)
  fun `restoring the last page shortcut checks migration without showing recovery`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    app.getDatabasePath("bookmarks.db").writeText("unreadable")
    assertRestoredShortcutOpens(app, page = 1, migrationFailed = true)
  }

  private fun assertRestoredShortcutOpens(app: TestApplication, page: Int, migrationFailed: Boolean) {
    val shortcut = Intent(app, QuranActivity::class.java).setAction(ShortcutsActivity.ACTION_JUMP_TO_LATEST)
    Robolectric.buildActivity(QuranActivity::class.java, shortcut).use { controller ->
      val home = controller.create(Bundle()).start().resume().visible().get()
      runBlocking {
        withTimeout(5_000) {
          while (shadowOf(home).peekNextStartedActivity() == null) {
            shadowOf(Looper.getMainLooper()).idle()
            delay(10)
          }
        }
      }
      assertThat(shadowOf(home).nextStartedActivity.getIntExtra("page", -1)).isEqualTo(page)
      assertThat(home.legacyBookmarksMigrator.failure.value != null).isEqualTo(migrationFailed)
      assertThat(ShadowDialog.getLatestDialog()).isNull()
    }
  }

  private suspend fun replayAfterInterruption(version: Int, logout: Boolean = false) {
    val app = ApplicationProvider.getApplicationContext<Application>()
    QuranSettings.setInstance(null)
    val settings = QuranSettings.getInstance(app)
    val original = app.getDatabasePath("bookmarks.db")
    SQLiteDatabase.openOrCreateDatabase(original, null).use { db ->
      db.execSQL("CREATE TABLE page_bookmarks (_id INTEGER PRIMARY KEY, bookmarked INTEGER NOT NULL)")
      db.execSQL("INSERT INTO page_bookmarks VALUES (50, 1)")
      db.version = 1
    }
    if (version == 3) {
      JdbcSqliteDriver("jdbc:sqlite:$original").use { legacy ->
        BookmarksDatabase.Schema.migrate(legacy, 1, 3)
        legacy.execute(null, "PRAGMA user_version = 3", 0)
        legacy.execute(null, "INSERT INTO last_pages(page, added_date) VALUES (50, 'bad date')", 0)
      }
    }
    val before = original.readBytes()
    val providers = mapOf(
      "madani" to QuranDataModule.provideMadaniPageSet(),
      "shemerly" to QuranDataModule.provideShemerlyPageSet()
    )
    val database = MobileSyncDatabase(driver)
    // Simulate a previous upgrade of the copy on a different day.
    database.quran.key_value_storeQueries.putValue("android.legacyBookmarksMigration.lastPageSeconds", "1000")
    val state = LegacyBookmarkMigrationState(database.quran)
    val source = LegacyBookmarksDataSourceImpl(app, FakeSettings(), state)
    val repository = PersistenceImportRepositoryImpl(database.quran, database.synced)
    val imports = mutableListOf<MobileSyncImportResult>()
    val importer = object : MobileSyncImporter {
      override suspend fun importData(
        data: MobileSyncImportData,
        deleteExisting: Boolean,
        trackHistory: Boolean
      ): MobileSyncImportResult {
        assertThat(data.readingSessions.single().timestampMillis).isEqualTo(1_000_000L)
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
      migrationState = state,
      currentPageType = pageType,
      pageProviders = providers,
      mobileSyncImporter = importer
    )

    assertThat(migrator("madani").migrateIfNeeded()).isFalse()
    if (logout) PersistenceResetRepositoryImpl(database.synced).deleteAllData()
    assertThat(migrator("shemerly").migrateIfNeeded()).isTrue()
    assertThat(original.readBytes()).isEqualTo(before)
    // Old Page Bookmarks only, not Favorites
    assertThat(imports.map { it.collectionBookmarksImported }).containsExactly(1, 0).inOrder()
    assertThat(imports.map { it.readingSessionsImported }).containsExactly(1, 0).inOrder()
  }
}

// Robolectric returns an empty stat for missing files where Android throws ENOENT.
@Implements(Os::class)
class LegacyFileStat {
  companion object {
    @JvmStatic
    @Implementation
    fun stat(path: String): StructStat {
      if (!File(path).exists()) throw ErrnoException("stat", OsConstants.ENOENT)
      return Os.lstat(path)
    }
  }
}
