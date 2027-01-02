package com.quran.labs.androidquran.data

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.WorkerThread
import androidx.core.content.edit
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * The searches the user ran most recently, newest first.
 *
 * Kept in its own preferences file so it can be cleared or left out of backups independently.
 */
@SingleIn(AppScope::class)
class SearchHistory @Inject constructor(@ApplicationContext appContext: Context) {
  // lazy so that the file is first touched on a background thread
  private val prefs: SharedPreferences by lazy {
    appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
  }

  private val adapter = Moshi.Builder().build().adapter<List<String>>(
    Types.newParameterizedType(List::class.java, String::class.java)
  )

  @WorkerThread
  @Synchronized
  fun queries(): List<String> {
    val json = prefs.getString(KEY_QUERIES, null) ?: return emptyList()
    return try {
      adapter.fromJson(json) ?: emptyList()
    } catch (e: Exception) {
      Timber.e(e, "Failed to parse search history")
      emptyList()
    }
  }

  /** Puts [query] at the top, ignoring blank queries. Finishes even if the caller is cancelled. */
  suspend fun add(query: String) {
    val trimmed = query.trim()
    if (trimmed.isEmpty()) return
    update { queries -> (listOf(trimmed) + (queries - trimmed)).take(MAX_QUERIES) }
  }

  /** Forgets [query]. Finishes even if the caller is cancelled. */
  suspend fun remove(query: String) = update { queries -> queries - query }

  private suspend fun update(transform: (List<String>) -> List<String>) {
    withContext(NonCancellable + Dispatchers.IO) {
      synchronized(this@SearchHistory) {
        prefs.edit { putString(KEY_QUERIES, adapter.toJson(transform(queries()))) }
      }
    }
  }

  companion object {
    const val MAX_QUERIES = 20
    private const val PREFS_NAME = "search_history"
    private const val KEY_QUERIES = "queries"
  }
}
