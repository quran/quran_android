@file:OptIn(kotlin.time.ExperimentalTime::class)

package com.quran.mobile.bookmark.model

import com.quran.data.core.QuranInfo
import com.quran.data.dao.RecentPagesDao
import com.quran.data.dao.Settings
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.bookmark.RecentPage
import com.quran.mobile.bookmark.time.MobileSyncTimestampProvider
import com.quran.shared.persistence.model.ReadingSession
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepository
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class RecentPagesDaoImpl(
  private val quranInfoProvider: () -> QuranInfo,
  settings: Settings,
  private val readingSessionsRepository: ReadingSessionsRepository,
  private val timestampProvider: MobileSyncTimestampProvider,
  appCoroutineScope: AppCoroutineScope
) : RecentPagesDao {
  private val readingSessionsState: StateFlow<List<ReadingSession>?> =
    readingSessionsRepository.getReadingSessionsFlow()
      .distinctUntilChanged()
      .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

  private val pageTypeState: StateFlow<String?> =
    settings.pageTypeFlow()
      .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

  override fun recentPagesFlow(): Flow<List<RecentPage>> {
    return combine(
      readingSessionsState.filterNotNull(),
      pageTypeState.filterNotNull()
    ) { sessions, _ ->
      recentPagesForSessions(sessions)
    }.distinctUntilChanged()
  }

  override suspend fun recentPages(): List<RecentPage> {
    return recentPagesForSessions(readingSessionsRepository.getReadingSessions())
  }

  override suspend fun saveRecentPage(sessionId: String?, startPage: Int, page: Int): String? {
    return withContext(Dispatchers.IO) {
      val quranInfo = quranInfoProvider()
      if (!quranInfo.isValidPage(page)) return@withContext sessionId

      val timestamp = timestampProvider.now()
      val bounds = quranInfo.getPageBounds(page)
      var id = sessionId
      if (id == null && startPage != page && quranInfo.isValidPage(startPage)) {
        val sessions = readingSessionsRepository.getReadingSessions()
        if (sessions.none { it.sura == bounds[0] && it.ayah == bounds[1] }) {
          val start = quranInfo.getPageBounds(startPage)
          id = sessions.firstOrNull { it.sura == start[0] && it.ayah == start[1] }?.id
        }
      }
      val session = if (id == null) {
        readingSessionsRepository.addReadingSession(bounds[0], bounds[1], timestamp)
      } else {
        readingSessionsRepository.updateReadingSession(id, bounds[0], bounds[1], timestamp)
      }
      session.id
    }
  }

  override suspend fun removeRecentPages() {
    withContext(Dispatchers.IO) {
      removeRecentPagesInternal()
    }
  }

  override suspend fun replaceRecentPages(pages: List<RecentPage>) {
    withContext(Dispatchers.IO) {
      val quranInfo = quranInfoProvider()
      removeRecentPagesInternal()
      for (recentPage in pages.asReversed()) {
        if (quranInfo.isValidPage(recentPage.page)) {
          val bounds = quranInfo.getPageBounds(recentPage.page)
          readingSessionsRepository.addReadingSession(bounds[0], bounds[1], recentPage.timestamp)
        }
      }
    }
  }

  override suspend fun removeRecentsForPage(page: Int) {
    withContext(Dispatchers.IO) {
      val quranInfo = quranInfoProvider()
      sortedSessions().filter { pageForSession(it, quranInfo) == page }
        .forEach { readingSessionsRepository.deleteReadingSession(it.sura, it.ayah) }
    }
  }

  private suspend fun removeRecentPagesInternal() {
    sortedSessions().forEach { readingSessionsRepository.deleteReadingSession(it.sura, it.ayah) }
  }

  private suspend fun sortedSessions(): List<ReadingSession> {
    return readingSessionsRepository.getReadingSessions()
      .sortedWith(newestSessionFirst)
  }

  private fun recentPagesForSessions(sessions: List<ReadingSession>): List<RecentPage> {
    val quranInfo = quranInfoProvider()
    val seenPages = mutableSetOf<Int>()
    return sessions
      .sortedWith(newestSessionFirst)
      .mapNotNull { session ->
        val page = pageForSession(session, quranInfo)
        if (page != null && seenPages.add(page)) {
          RecentPage(page, session.lastUpdated)
        } else {
          null
        }
      }
      .take(MAX_RECENT_PAGES)
  }

  private fun pageForSession(session: ReadingSession, quranInfo: QuranInfo): Int? {
    val page = quranInfo.getPageFromSuraAyah(session.sura, session.ayah)
    return page.takeIf { quranInfo.isValidPage(it) }
  }

  companion object {
    private const val MAX_RECENT_PAGES = 3
    private val newestSessionFirst = compareByDescending<ReadingSession> { it.lastUpdated.toEpochMilliseconds() }
      .thenByDescending { it.id.toLongOrNull() ?: Long.MIN_VALUE }
  }
}
