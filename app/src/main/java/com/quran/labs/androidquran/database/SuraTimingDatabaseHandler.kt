package com.quran.labs.androidquran.database

import android.database.Cursor
import android.database.DefaultDatabaseErrorHandler
import android.database.SQLException
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteDatabaseCorruptException
import timber.log.Timber
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class SuraTimingDatabaseHandler private constructor(path: String) {
  private var database: SQLiteDatabase? = null

  @Volatile
  private var cachedSchemaVersion: Int? = null

  @Volatile
  private var cachedVersion: Int? = null

  object TimingsTable {
    const val TABLE_NAME = "timings"
    const val COL_SURA = "sura"
    const val COL_AYAH = "ayah"
    const val COL_TIME = "time"

    // only in version 2
    const val COL_WORDS = "words"
  }

  object PropertiesTable {
    const val TABLE_NAME = "properties"
    const val COL_PROPERTY = "property"
    const val COL_VALUE = "value"
  }

  companion object {
    private const val READ_ONLY_CACHE_SIZE_KB = -1024
    private const val READ_ONLY_MMAP_SIZE_BYTES = 8L * 1024L * 1024L
    private val TIMINGS_V1_COLUMNS = arrayOf(
      TimingsTable.COL_SURA,
      TimingsTable.COL_AYAH,
      TimingsTable.COL_TIME
    )
    private val TIMINGS_V2_COLUMNS = arrayOf(
      TimingsTable.COL_SURA,
      TimingsTable.COL_AYAH,
      TimingsTable.COL_TIME,
      TimingsTable.COL_WORDS
    )
    private val PROPERTY_VALUE_COLUMNS = arrayOf(PropertiesTable.COL_VALUE)

    private val databaseMap: ConcurrentHashMap<String, SuraTimingDatabaseHandler> = ConcurrentHashMap()

    @JvmStatic
    fun getDatabaseHandler(path: String): SuraTimingDatabaseHandler {
      val existing = databaseMap[path]
      if (existing != null) {
        return existing
      }
      synchronized(this) {
        var handler = databaseMap[path]
        if (handler == null) {
          handler = SuraTimingDatabaseHandler(path)
          databaseMap[path] = handler
        }
        return handler
      }
    }

    @Synchronized
    fun clearDatabaseHandlerIfExists(databasePath: String) {
      try {
        val handler = databaseMap.remove(databasePath)
        handler?.database?.close()
      } catch (e: Exception) {
        Timber.e(e)
      }
    }

    private fun configureReadOnlyPragmas(db: SQLiteDatabase) {
      if (!db.isOpen) return
      try {
        db.execSQL("PRAGMA query_only = ON")
      } catch (_: Exception) {
        // ignore if unsupported
      }
      try {
        db.execSQL("PRAGMA temp_store = MEMORY")
      } catch (_: Exception) {
        // ignore if unsupported
      }
      try {
        db.execSQL("PRAGMA cache_size = $READ_ONLY_CACHE_SIZE_KB")
      } catch (_: Exception) {
        // keep default cache size if PRAGMA is unsupported
      }
      try {
        db.rawQuery("PRAGMA mmap_size = $READ_ONLY_MMAP_SIZE_BYTES", null).use { cursor ->
          cursor.moveToFirst()
        }
      } catch (_: Exception) {
        // ignore if mmap is unsupported
      }
    }
  }

  init {
    val dbFileName = File(path).name
    Timber.d("opening gapless data file: %s", dbFileName)
    database = try {
      SQLiteDatabase.openDatabase(
        path, null,
        SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        DefaultDatabaseErrorHandler()
      ).also { db ->
        configureReadOnlyPragmas(db)
      }
    } catch (sce: SQLiteDatabaseCorruptException) {
      Timber.d("database corrupted: %s", dbFileName)
      null
    } catch (se: SQLException) {
      Timber.d("database $dbFileName ${if (File(path).exists()) "exists" else "doesn't exist"}")
      Timber.e(se)
      null
    }
  }

  private fun validDatabase(): Boolean = database?.isOpen ?: false

  fun getAyahTimings(sura: Int): Cursor? {
    return if (!validDatabase()) {
      null
    } else {
      val columns = if (getSchemaVersion() > 1) TIMINGS_V2_COLUMNS else TIMINGS_V1_COLUMNS

      try {
        database?.query(
          TimingsTable.TABLE_NAME,
          columns,
          TimingsTable.COL_SURA + " = ?",
          arrayOf(sura.toString()), null, null, TimingsTable.COL_AYAH + " ASC"
        )
      } catch (_: Exception) {
        null
      }
    }
  }

  @Synchronized
  fun getVersion(): Int {
    val cached = cachedVersion
    if (cached != null) {
      return cached
    }
    if (!validDatabase()) {
      return -1
    }
    return findIntegerProperty("version").also {
      cachedVersion = it
    }
  }

  @Synchronized
  fun getSchemaVersion(): Int {
    val cached = cachedSchemaVersion
    if (cached != null) {
      return cached
    }
    if (!validDatabase()) {
      return -1
    }
    return findIntegerProperty("schema_version").also {
      cachedSchemaVersion = it
    }
  }

  private fun findIntegerProperty(property: String): Int {
    if (!validDatabase()) {
      return -1
    }
    var cursor: Cursor? = null
    return try {
      cursor = database?.query(
        PropertiesTable.TABLE_NAME, PROPERTY_VALUE_COLUMNS,
        "${PropertiesTable.COL_PROPERTY} = ?", arrayOf(property), null, null, null
      )
      if (cursor != null && cursor.moveToFirst()) {
        cursor.getInt(0)
      } else {
        1
      }
    } catch (_: Exception) {
      1
    } finally {
      DatabaseUtils.closeCursor(cursor)
    }
  }
}
