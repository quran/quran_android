package com.quran.data.dao

import com.quran.data.model.bookmark.RecentPage
import kotlinx.coroutines.flow.Flow

interface RecentPagesDao {
  fun recentPagesFlow(): Flow<List<RecentPage>>
  suspend fun recentPages(): List<RecentPage>

  /**
   * Saves a visit. With no [sessionId], reuses the destination visit or continues the
   * first-verse session on [startPage] if the destination is free.
   * Returns the resulting session ID, or the supplied ID if [page] is invalid.
   */
  suspend fun saveRecentPage(sessionId: String?, startPage: Int, page: Int): String?

  suspend fun removeRecentPages()
  suspend fun replaceRecentPages(pages: List<RecentPage>)
  suspend fun removeRecentsForPage(page: Int)
}
