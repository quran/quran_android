package com.quran.labs.androidquran.fakes

import com.quran.data.dao.RecentPagesDao
import com.quran.data.model.bookmark.RecentPage
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlin.time.Clock

class FakeRecentPagesDao : RecentPagesDao {
  data class Session(val id: String, val recentPage: RecentPage)

  private val storedSessions = MutableStateFlow<List<Session>>(emptyList())
  private var nextSessionId = 1
  val sessions: List<Session> get() = storedSessions.value

  fun setRecentPages(pages: List<RecentPage>) {
    storedSessions.value = pages.map { Session(newSessionId(), it) }
  }

  override fun recentPagesFlow(): Flow<List<RecentPage>> {
    return storedSessions.map { displayPages(it) }.distinctUntilChanged()
  }

  override suspend fun recentPages(): List<RecentPage> {
    return displayPages(sessions)
  }

  override suspend fun saveRecentPage(sessionId: String?, startPage: Int, page: Int): String {
    val current = sessions
    val destination = current.firstOrNull { it.recentPage.page == page }
    val source = if (sessionId != null) {
      current.firstOrNull { it.id == sessionId }
    } else if (destination == null) {
      current.firstOrNull { it.recentPage.page == startPage }
    } else {
      null
    }
    val id = destination?.id ?: source?.id ?: newSessionId()
    storedSessions.value = listOf(Session(id, RecentPage(page, Clock.System.now()))) +
      current.filterNot { it.id == source?.id || it.id == id }
    return id
  }

  override suspend fun removeRecentPages() {
    storedSessions.value = emptyList()
  }

  override suspend fun replaceRecentPages(pages: List<RecentPage>) {
    setRecentPages(pages)
  }

  override suspend fun removeRecentsForPage(page: Int) {
    storedSessions.update { sessions -> sessions.filterNot { it.recentPage.page == page } }
  }

  private fun displayPages(sessions: List<Session>): List<RecentPage> {
    return sessions.map { it.recentPage }.distinctBy { it.page }.take(MAX_RECENT_PAGES)
  }

  private fun newSessionId(): String = (nextSessionId++).toString()

  companion object {
    private const val MAX_RECENT_PAGES = 3
  }
}
