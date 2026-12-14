package com.quran.labs.androidquran.feature.reading.presenter

import com.quran.data.constant.DependencyInjectionConstants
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

@ActivityScope
@Inject
class RecentPagePresenter(
  private val latestPageTracker: LatestPageTracker,
  @param:Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE) private val pageType: String
) {
  private val scope = MainScope()
  private var currentJob: Job? = null

  private var recentPage: LatestPageTracker.Visit? = null
  private var lastSaved: LatestPageTracker.Visit? = null
  var sessionId: String? = null
    private set

  fun restoreSessionId(id: String?) {
    if (sessionId == null) sessionId = id
  }

  private fun onPageChanged(page: Int) {
    recentPage = latestPageTracker.visit(page, pageType, recentPage)
  }

  fun onJump(page: Int) {
    saveAndReset(endSession = true)
    onPageChanged(page)
  }

  fun bind(pageFlow: Flow<Int>) {
    currentJob?.cancel()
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
      latestPageTracker.finishVisit(lastRecent) { dao, visit ->
        if (visit != null) {
          val previous = lastSaved
          if (previous != null && previous.account != visit.account) sessionId = null
          if (sessionId == null || visit.page != previous?.page) {
            sessionId = dao.saveRecentPage(sessionId, visit.startPage, visit.page)
            lastSaved = visit
          }
        }
        if (endSession || visit == null) {
          sessionId = null
          lastSaved = null
        }
      }
    }
  }
}
