package com.quran.mobile.feature.mutashabihat.data

import android.content.Context
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import com.quran.data.core.QuranFileManager
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException

@SingleIn(AppScope::class)
@Inject
class MutashabihatDatabaseProvider(
  @param:ApplicationContext private val appContext: Context,
  private val quranFileManager: QuranFileManager
) {
  private val mutex = Mutex()
  private var cachedDatabase: MutashabihatDatabase? = null

  /** Returns null if this build has no mutashabihat asset. */
  suspend fun provideDatabase(): MutashabihatDatabase? = withContext(Dispatchers.IO) {
    mutex.withLock {
      cachedDatabase ?: installedDatabase()?.let { file ->
        val driver = AndroidSqliteDriver(MutashabihatDatabase.Schema, appContext, name = file.absolutePath)
        MutashabihatDatabase(driver).also { cachedDatabase = it }
      }
    }
  }

  private fun installedDatabase(): File? {
    val directory = quranFileManager.databaseDirectory()
    val database = File(directory, DATABASE_NAME)
    if (database.exists()) return database

    return try {
      // rename once complete, so that an interrupted copy is never opened.
      val partial = File(directory, "$DATABASE_NAME.part")
      quranFileManager.copyFromAssetsRelative(DATABASE_NAME, partial.name, directory)
      directory.listFiles { file -> OLD_DATABASE.matches(file.name) }?.forEach { it.delete() }
      database.takeIf { partial.renameTo(it) }
    } catch (e: IOException) {
      Timber.w(e, "Unable to install the mutashabihat database")
      null
    }
  }

  private companion object {
    // An installed copy is never replaced, so new data needs a new version in this name.
    const val DATABASE_NAME = "mutashabihat.v2.db"
    val OLD_DATABASE = Regex("""mutashabihat\.v\d+\.db(-journal|-wal|-shm)?""")
  }
}
