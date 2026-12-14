package com.quran.mobile.bookmark.migration

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import androidx.sqlite.db.SupportSQLiteDatabase
import app.cash.sqldelight.adapter.primitive.IntColumnAdapter
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.BookmarksDatabase
import com.quran.mobile.bookmark.Bookmarks
import com.quran.mobile.bookmark.Last_pages
import com.quran.mobile.bookmark.mapper.Mappers
import com.quran.mobile.bookmark.mapper.convergeCommonlyTagged
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.runBlocking
import java.io.File

@ContributesBinding(AppScope::class)
@Inject
class LegacyBookmarksDataSourceImpl(
  @param:ApplicationContext private val context: Context,
  private val settings: Settings,
  private val state: LegacyBookmarkMigrationState
) : LegacyBookmarksDataSource {
  private val source get() = context.getDatabasePath("bookmarks.db")

  override fun hasLegacyDatabase() = source.existsOrThrow()

  override fun snapshot(): LegacyBookmarksSnapshot {
    if (!hasLegacyDatabase()) return LegacyBookmarksSnapshot(emptyList(), emptyList(), emptyList())

    // Only SQLite's working copy may be upgraded or recovered. Cache eviction could lose
    // committed rows by removing just the WAL. Access is serialized by the migrator.
    val copy = File(context.noBackupFilesDir, "legacy-bookmarks.db")
    SQLiteDatabase.deleteDatabase(copy)
    try {
      source.copyTo(copy)
      for (suffix in listOf("-wal", "-journal")) {
        val journal = File(source.path + suffix)
        if (journal.existsOrThrow()) journal.copyTo(File(copy.path + suffix))
      }
      return AndroidSqliteDriver(BookmarksDatabase.Schema, context, copy.path, callback = callback()).use { driver ->
        val db = BookmarksDatabase(
          driver,
          Bookmarks.Adapter(IntColumnAdapter, IntColumnAdapter, IntColumnAdapter),
          Last_pages.Adapter(IntColumnAdapter)
        )
        LegacyBookmarksSnapshot(
          tags = db.tagQueries.getTags(::LegacyBookmarkTag).executeAsList(),
          bookmarks = db.bookmarkQueries.getBookmarksByDateAdded(Mappers.bookmarkWithTagMapper)
            .executeAsList().convergeCommonlyTagged(),
          recentPages = db.lastPageQueries.getLastPages(Mappers.recentPageMapper).executeAsList()
        )
      }
    } finally {
      SQLiteDatabase.deleteDatabase(copy)
    }
  }

  private fun File.existsOrThrow() = try {
    Os.stat(path)
    true
  } catch (e: ErrnoException) {
    if (e.errno != OsConstants.ENOENT) throw e
    false
  }

  private fun callback() = object : AndroidSqliteDriver.Callback(
    BookmarksDatabase.Schema,
    AfterVersion(2) {
      val page = runBlocking { settings.lastPage() }
      if (page > -1) {
        val date = "datetime(${state.fallbackTimestamp()}, 'unixepoch')"
        it.execute(null, "INSERT INTO last_pages(page, added_date) VALUES ($page, $date)", 0)
      }
    }
  ) {
    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {
      // Otherwise 3.sqm substitutes the time of this attempt for every unreadable date.
      if (oldVersion == 3) {
        val date = "datetime(${state.fallbackTimestamp()}, 'unixepoch')"
        db.execSQL("UPDATE last_pages SET added_date = $date WHERE strftime('%s', added_date) IS NULL")
      }
      super.onUpgrade(db, oldVersion, newVersion)
    }

    // A corrupt or missing copy must never be replaced by an empty, successful import.
    override fun onCorruption(db: SupportSQLiteDatabase) = throw SQLiteDatabaseCorruptException()
    override fun onCreate(db: SupportSQLiteDatabase) = throw SQLiteDatabaseCorruptException()
  }
}
