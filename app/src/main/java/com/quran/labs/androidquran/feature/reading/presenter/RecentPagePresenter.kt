package com.quran.labs.androidquran.feature.reading.presenter

import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.dao.RecentPagesDao
import com.quran.data.di.ActivityScope
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@ActivityScope
class RecentPagePresenter @Inject constructor(
  private val recentPagesDao: RecentPagesDao,
  private val latestPageTracker: LatestPageTracker,
  @param:Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE) private val pageType: String
) {
  private val scope = MainScope()
  private val saveMutex = Mutex()
  private var currentJob: Job? = null

  private data class Page(val startPage: Int, val page: Int)

  private var recentPage: Page? = null
  private var lastSavedPage: Int? = null
  var sessionId: String? = null
    private set

  fun restoreSessionId(id: String?) {
    if (sessionId == null) sessionId = id
  }

  private fun onPageChanged(page: Int) {
    latestPageTracker.updateLatestPage(page, pageType)
    recentPage = recentPage?.copy(page = page) ?: Page(startPage = page, page = page)
  }

  fun onJump(page: Int) {
    saveAndReset(endSession = true)
    recentPage = Page(startPage = page, page = page)
  }

  fun bind(pageFlow: Flow<Int>) {
    currentJob?.cancel()
    recentPage = null
    currentJob = pageFlow
      .onEach { onPageChanged(it) }
      .launchIn(scope)
  }

  fun unbind() {
    currentJob?.cancel()
    currentJob = null
    saveAndReset()
  }

  private fun saveAndReset(endSession: Boolean = false) {
    val lastRecent = recentPage
    recentPage = null
    if (lastRecent == null && !endSession) return

    scope.launch {
      saveMutex.withLock {
        if (lastRecent != null && (sessionId == null || lastRecent.page != lastSavedPage)) {
          sessionId = recentPagesDao.saveRecentPage(sessionId, lastRecent.startPage, lastRecent.page)
          lastSavedPage = lastRecent.page
        }
        if (endSession) {
          sessionId = null
          lastSavedPage = null
        }
      }
    }
  }
}
