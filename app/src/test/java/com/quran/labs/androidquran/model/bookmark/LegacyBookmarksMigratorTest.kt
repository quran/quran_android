package com.quran.labs.androidquran.model.bookmark

import android.content.Context
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.database.sqlite.SQLiteDatabaseLockedException
import android.system.ErrnoException
import android.system.OsConstants
import androidx.test.core.app.ApplicationProvider
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.Bookmark
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.bookmark.importdata.MobileSyncImportData
import com.quran.mobile.bookmark.importdata.MobileSyncImportResult
import com.quran.mobile.bookmark.importdata.MobileSyncImporter
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationState
import com.quran.mobile.bookmark.migration.LegacyBookmarksDamagedException
import com.quran.mobile.bookmark.migration.LegacyBookmarksDataSource
import com.quran.mobile.bookmark.migration.LegacyBookmarksSnapshot
import com.quran.shared.persistence.QuranDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.Executor

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class LegacyBookmarksMigratorTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private lateinit var quranSettings: QuranSettings
  private lateinit var dataSource: FakeLegacyBookmarksDataSource
  private lateinit var importer: FakeMobileSyncImporter
  private lateinit var migrator: LegacyBookmarksMigrator
  private lateinit var driver: JdbcSqliteDriver

  @Before
  fun setUp() {
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(context)
    resetMigrationFlag()
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(context)
    dataSource = FakeLegacyBookmarksDataSource()
    importer = FakeMobileSyncImporter()
    driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, schema = QuranDatabase.Schema)
    migrator = newMigrator()
  }

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
    driver.close()
  }

  private fun newMigrator(): LegacyBookmarksMigrator {
    return LegacyBookmarksMigrator(
      quranSettings = quranSettings,
      legacyBookmarksDataSource = dataSource,
      migrationState = LegacyBookmarkMigrationState(QuranDatabase(driver)),
      currentPageType = "madani",
      pageProviders = mapOf("madani" to FakePageProvider()),
      mobileSyncImporter = importer
    )
  }

  @Test
  fun `successful migration imports data and marks flag`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()

    val migrated = migrator.migrateIfNeeded()

    assertThat(migrated).isTrue()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isTrue()
    assertThat(importer.importedData?.bookmarks).hasSize(1)
    assertThat(importer.deleteExisting).isFalse()
    assertThat(importer.trackHistory).isTrue()
  }

  @Test
  fun `only migrated page bookmarks offer the old page bookmarks card`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    assertThat(migrator.migrateIfNeeded()).isTrue()
    assertThat(quranSettings.shouldShowOldPageBookmarksCard()).isFalse()
  }

  @Test
  fun `a replayed migration does not bring back a dismissed old page bookmarks card`() = runTest {
    dataSource.snapshot = snapshotWithPageBookmark()
    importer.exception = IllegalStateException("interrupted")
    assertThat(migrator.migrateIfNeeded()).isFalse()
    assertThat(quranSettings.shouldShowOldPageBookmarksCard()).isFalse()

    importer.exception = null
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(quranSettings.shouldShowOldPageBookmarksCard()).isTrue()

    quranSettings.dismissOldPageBookmarksCard()
    resetMigrationFlag()
    QuranDatabase(driver).key_value_storeQueries.removeValue("android.legacyBookmarksMigration")
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(importer.importCount).isEqualTo(3)
    assertThat(quranSettings.shouldShowOldPageBookmarksCard()).isFalse()
  }

  @Test
  fun `destination remembers a completed migration after restore`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    assertThat(migrator.migrateIfNeeded()).isTrue()

    resetMigrationFlag()
    dataSource.exception = IllegalStateException("Completed migration should skip the legacy database")
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isTrue()
    assertThat(importer.importCount).isEqualTo(1)
  }

  @Test
  fun `existing installation flag is adopted before a later restore`() = runTest {
    quranSettings.setMigratedLegacyBookmarksToMobileSync()
    dataSource.snapshot = snapshotWithBookmark()
    assertThat(migrator.migrateIfNeeded()).isTrue()

    resetMigrationFlag()
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(importer.importCount).isEqualTo(0)
  }

  @Test
  fun `concurrent migrations import data once`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.duringImport = { delay(1) }

    val results = awaitAll(
      async { migrator.migrateIfNeeded() },
      async { migrator.migrateIfNeeded() }
    )

    assertThat(results).containsExactly(true, true)
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isTrue()
    assertThat(importer.importCount).isEqualTo(1)
  }

  @Test
  fun `snapshot failures are caught and leave migration pending`() = runTest {
    dataSource.exception = RuntimeException("corrupt legacy database")

    val migrated = migrator.migrateIfNeeded()

    assertThat(migrated).isFalse()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
    assertThat(importer.importedData).isNull()
  }

  @Test
  fun `import failures are caught and leave migration pending`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = IllegalStateException("Cannot import into a non-empty database.")

    val migrated = migrator.migrateIfNeeded()

    assertThat(migrated).isFalse()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
  }

  @Test
  fun `concurrent callers share one failure and only an explicit retry tries again`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = RuntimeException(ErrnoException("write", OsConstants.ENOSPC))
    awaitAll(async { migrator.migrateIfNeeded() }, async { migrator.migrateIfNeeded() })
    val failure = checkNotNull(migrator.failure.value)
    assertThat(failure.storageFull).isTrue()
    importer.exception = null
    assertThat(migrator.migrateIfNeeded()).isFalse()
    assertThat(importer.importCount).isEqualTo(1)
    assertThat(migrator.migrateIfNeeded(failure)).isTrue()
    assertThat(migrator.failure.value).isNull()
    assertThat(importer.importCount).isEqualTo(2)
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isTrue()
  }

  @Test
  fun `Continue only dismisses the warning and a fresh launch retries`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = SQLiteDatabaseLockedException()
    assertThat(migrator.migrateIfNeeded()).isFalse()
    val failure = checkNotNull(migrator.failure.value)
    failure.dismissed = true
    importer.exception = null
    assertThat(failure.canRetry).isFalse()
    assertThat(migrator.migrateIfNeeded(failure)).isFalse()
    assertThat(migrator.migrateIfNeeded()).isFalse()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(importer.importCount).isEqualTo(2)
  }

  @Test
  fun `a damaged legacy file is reported until dismissed, then never again`() = runTest {
    dataSource.exception = RuntimeException(LegacyBookmarksDamagedException())
    assertThat(migrator.migrateIfNeeded()).isFalse()
    val failure = checkNotNull(migrator.failure.value)
    assertThat(failure.damaged).isTrue()
    assertThat(failure.canRetry).isFalse()
    assertThat(newMigrator().migrateIfNeeded()).isFalse()

    migrator.dismiss(failure)
    assertThat(migrator.failure.value).isNull()
    assertThat(migrator.migrateIfNeeded()).isTrue()
    assertThat(newMigrator().migrateIfNeeded()).isTrue()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
  }

  @Test
  fun `a later successful import forgets the damaged notice`() = runTest {
    quranSettings.setSawDamagedLegacyBookmarksNotice()
    dataSource.snapshot = snapshotWithBookmark()
    assertThat(migrator.migrateIfNeeded()).isTrue()
    assertThat(quranSettings.sawDamagedLegacyBookmarksNotice()).isFalse()
  }

  @Test
  fun `corruption in the destination database is not reported as a damaged legacy file`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = SQLiteDatabaseCorruptException()
    assertThat(migrator.migrateIfNeeded()).isFalse()
    val failure = checkNotNull(migrator.failure.value)
    assertThat(failure.damaged).isFalse()

    migrator.dismiss(failure)
    assertThat(quranSettings.sawDamagedLegacyBookmarksNotice()).isFalse()
    assertThat(newMigrator().migrateIfNeeded()).isFalse()
  }

  @Test
  fun `a retry reports progress while it runs`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = RuntimeException("interrupted")
    assertThat(migrator.migrateIfNeeded()).isFalse()
    val failure = checkNotNull(migrator.failure.value)
    assertThat(failure.damaged).isFalse()

    importer.exception = null
    var retryingDuringImport = false
    importer.duringImport = { retryingDuringImport = migrator.isRetrying.value }
    assertThat(migrator.migrateIfNeeded(failure)).isTrue()
    assertThat(retryingDuringImport).isTrue()
    assertThat(migrator.isRetrying.value).isFalse()
  }

  @Test
  fun `cancelling the caller leaves a pending transfer even if the importer returns`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    val started = CompletableDeferred<Unit>()
    importer.duringImport = {
      started.complete(Unit)
      try {
        delay(Long.MAX_VALUE)
      } catch (_: CancellationException) {
        // Simulate an importer that finishes its work despite cancellation.
      }
    }
    val attempt = launch { migrator.migrateIfNeeded() }
    started.await()
    attempt.cancelAndJoin()
    assertThat(migrator.failure.value).isNull()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
    importer.duringImport = {}
    assertThat(migrator.migrateIfNeeded()).isTrue()
    assertThat(importer.importCount).isEqualTo(2)
  }

  @Test
  fun `cancelling the caller after retry commits does not restore the previous failure`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = RuntimeException("interrupted")
    assertThat(migrator.migrateIfNeeded()).isFalse()
    val failure = checkNotNull(migrator.failure.value)

    // Force the retry to suspend, then hold its return to the activity until after cancellation.
    importer.exception = null
    val finishImport = CompletableDeferred<Unit>()
    importer.duringImport = { finishImport.await() }
    val resume = CompletableDeferred<Runnable>()
    val caller = Executor { resume.complete(it) }.asCoroutineDispatcher()
    val retry = launch(caller, start = CoroutineStart.UNDISPATCHED) { migrator.migrateIfNeeded(failure) }
    finishImport.complete(Unit)
    val continuation = resume.await()
    retry.cancel()
    continuation.run()
    retry.join()

    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isTrue()
    assertThat(migrator.failure.value).isNull()
    assertThat(migrator.migrateIfNeeded()).isTrue()
    assertThat(importer.importCount).isEqualTo(2)
  }

  @Test
  fun `independent importer cancellation allows launch with recovery`() = runTest {
    dataSource.snapshot = snapshotWithBookmark()
    importer.exception = CancellationException("cancelled")
    assertThat(migrator.migrateIfNeeded()).isFalse()
    assertThat(migrator.failure.value).isNotNull()
    assertThat(quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
  }

  private fun resetMigrationFlag() {
    context
      .getSharedPreferences(PER_INSTALLATION_PREFS, Context.MODE_PRIVATE)
      .edit()
      .remove(Constants.PREF_MOBILE_SYNC_LEGACY_BOOKMARKS_MIGRATED)
      .commit()
  }

  private fun snapshotWithBookmark(): LegacyBookmarksSnapshot {
    return LegacyBookmarksSnapshot(
      tags = emptyList(),
      bookmarks = listOf(Bookmark(legacyBookmarkId(1L), 2, 255, page = 50, timestamp = 1000L)),
      recentPages = emptyList()
    )
  }

  private fun snapshotWithPageBookmark(): LegacyBookmarksSnapshot {
    return snapshotWithBookmark()
      .copy(bookmarks = listOf(Bookmark(legacyBookmarkId(1L), null, null, page = 50, timestamp = 1000L)))
  }

  private fun legacyBookmarkId(id: Long): String = id.toString()

  private class FakeLegacyBookmarksDataSource : LegacyBookmarksDataSource {
    var snapshot: LegacyBookmarksSnapshot = LegacyBookmarksSnapshot(
      tags = emptyList(),
      bookmarks = emptyList(),
      recentPages = emptyList()
    )
    var exception: RuntimeException? = null

    override fun hasLegacyDatabase() = true
    override fun snapshot(): LegacyBookmarksSnapshot {
      exception?.let { throw it }
      return snapshot
    }
  }

  private class FakeMobileSyncImporter : MobileSyncImporter {
    var importedData: MobileSyncImportData? = null
    var exception: Exception? = null
    var duringImport: suspend () -> Unit = {}
    var importCount: Int = 0
    var deleteExisting: Boolean? = null
    var trackHistory: Boolean? = null

    override suspend fun importData(
      data: MobileSyncImportData,
      deleteExisting: Boolean,
      trackHistory: Boolean
    ): MobileSyncImportResult {
      importCount++
      duringImport()
      exception?.let { throw it }
      this.deleteExisting = deleteExisting
      this.trackHistory = trackHistory
      importedData = data
      return MobileSyncImportResult(
        bookmarksImported = data.bookmarks.size,
        collectionsImported = data.collections.size,
        collectionBookmarksImported = data.collectionBookmarks.size,
        readingSessionsImported = data.readingSessions.size,
        readingBookmarkImported = 0
      )
    }
  }

  companion object {
    private const val PER_INSTALLATION_PREFS = "com.quran.labs.androidquran.per_installation"
  }
}
