package com.quran.labs.androidquran.feature.reading.model

import com.quran.data.dao.RecentPagesDao
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.data.Constants
import com.quran.mobile.feature.sync.QuranSyncManager
import com.quran.mobile.feature.sync.ReadingSessionWrites
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

@SingleIn(AppScope::class)
class LatestPageTracker internal constructor(
  private val recentPagesDao: RecentPagesDao,
  private val settings: Settings,
  private val writes: ReadingSessionWrites
) {
  @Inject constructor(
    recentPagesDao: RecentPagesDao,
    settings: Settings,
    syncManager: QuranSyncManager
  ) : this(recentPagesDao, settings, syncManager.readingSessionWrites)

  internal class Visit(val startPage: Int, val page: Int, val pageType: String, val account: Int)

  private val pending = MutableStateFlow<Visit?>(null)

  val latestPage: Flow<Int> =
    combine(pending, settings.pageTypeFlow(), writes.accountGeneration) { visit, type, account ->
      visit?.takeIf { it.pageType == type && it.account == account }?.page
    }.distinctUntilChanged()
      .flatMapLatest { page ->
        if (page != null) {
          flowOf(page)
        } else {
          recentPagesDao.recentPagesFlow().map { it.firstOrNull()?.page ?: Constants.NO_PAGE }
        }
      }
      .distinctUntilChanged()

  internal fun visit(page: Int, pageType: String, previous: Visit?): Visit {
    val account = writes.accountGeneration.value
    val startPage = previous?.takeIf { it.account == account }?.startPage ?: page
    return Visit(startPage, page, pageType, account).also { pending.value = it }
  }

  internal suspend fun finishVisit(visit: Visit?, save: suspend (RecentPagesDao, Visit?) -> Unit) {
    writes.serialized { account ->
      try {
        val current = visit?.takeIf { it.account == account && it.pageType == settings.pageType() }
        save(recentPagesDao, current)
      } finally {
        pending.compareAndSet(visit, null)
      }
    }
  }
}
