package com.quran.labs.androidquran.feature.reading.presenter

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.RecentPagesDao
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class RecentPagePresenterTest {

  private val testDispatcher = StandardTestDispatcher()
  private val settings = FakeSettings()
  private val accountGeneration = MutableStateFlow(0)

  private fun tracker(dao: RecentPagesDao) =
    LatestPageTracker(dao, settings, ReadingSessionWrites(accountGeneration))

  private fun presenter(dao: RecentPagesDao) = RecentPagePresenter(tracker(dao), "madani")

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun `unbind persists the latest visited page`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10, 11, 12))
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(Save(null, 10, 12, "1"))
  }

  @Test
  fun `first visit saves without movement`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10, 10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(Save(null, 10, 10, "1"))
  }

  @Test
  fun `unbind moves the start page visit and keeps unrelated visits`() = runTest {
    val recentPagesDao = FakeRecentPagesDao()
    recentPagesDao.replaceRecentPages(
      listOf(
        RecentPage(10, Instant.fromEpochSeconds(1)),
        RecentPage(50, Instant.fromEpochSeconds(1)),
        RecentPage(12, Instant.fromEpochSeconds(1))
      )
    )
    val originalIds = recentPagesDao.sessions.associate { it.recentPage.page to it.id }
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10, 12, 11))
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.sessions.associate { it.recentPage.page to it.id }).containsExactly(
      11, originalIds.getValue(10),
      50, originalIds.getValue(50),
      12, originalIds.getValue(12)
    )
    assertThat(recentPagesDao.recentPages().map { it.page }).containsExactly(11, 50, 12).inOrder()
  }

  @Test
  fun `resuming on the last saved page skips saving the held session`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.runCurrent()
    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(Save(null, 10, 10, "1"))
  }

  @Test
  fun `pause and resume continue the same visit`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10, 11, 12))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.runCurrent()
    presenter.bind(flowOf(12, 13))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 12, "1"),
      Save("1", 12, 13, "1")
    ).inOrder()
  }

  @Test
  fun `resuming on a different page updates the held session`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.bind(flowOf(11))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 10, "1"),
      Save("1", 11, 11, "1")
    ).inOrder()
  }

  @Test
  fun `recreated presenter uses the restored session id on its first read`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.restoreSessionId("7")
    presenter.bind(flowOf(49))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.restoreSessionId("7")

    assertThat(recentPagesDao.saves).containsExactly(Save("7", 49, 49, "1"))
    assertThat(presenter.sessionId).isEqualTo("1")
  }

  @Test
  fun `later saves use the new session id returned after a merge`() = runTest {
    val fake = FakeRecentPagesDao()
    fake.setRecentPages(listOf(RecentPage(13, Instant.fromEpochSeconds(1))))
    val recentPagesDao = RecordingRecentPagesDao(fake)
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10, 12))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    presenter.bind(flowOf(12, 13))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    presenter.bind(flowOf(13, 14))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 12, "2"),
      Save("2", 12, 13, "1"),
      Save("1", 13, 14, "1")
    ).inOrder()
  }

  @Test
  fun `jump starts a new visit and serializes saves in presenter order`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)
    val pages = MutableStateFlow(10)

    presenter.bind(pages)
    testDispatcher.scheduler.runCurrent()
    pages.value = 11
    testDispatcher.scheduler.runCurrent()
    presenter.onJump(20)
    testDispatcher.scheduler.runCurrent()

    pages.value = 20
    testDispatcher.scheduler.runCurrent()
    pages.value = 21
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 11, "1"),
      Save(null, 20, 21, "2")
    ).inOrder()
    assertThat(recentPagesDao.events).containsExactly(
      "start 10->11",
      "finish 10->11",
      "start 20->21",
      "finish 20->21"
    ).inOrder()
  }

  @Test
  fun `same-page jump starts the next read on the destination without a page emission`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)
    val pages = MutableStateFlow(10)

    presenter.bind(pages)
    testDispatcher.scheduler.runCurrent()
    presenter.onJump(10)
    testDispatcher.scheduler.runCurrent()
    pages.value = 11
    testDispatcher.scheduler.runCurrent()
    pages.value = 12
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 10, "1"),
      Save(null, 10, 12, "1")
    ).inOrder()
  }

  @Test
  fun `jump saves the active session before clearing it`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.bind(flowOf(10, 11))
    testDispatcher.scheduler.runCurrent()
    presenter.onJump(20)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 10, "1"),
      Save("1", 10, 11, "1"),
      Save(null, 20, 20, "2")
    ).inOrder()
  }

  @Test
  fun `jump to the last saved page records a new read after a pending save`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = presenter(recentPagesDao)

    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.runCurrent()
    presenter.onJump(10)

    presenter.bind(flowOf(10))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(
      Save(null, 10, 10, "1"),
      Save(null, 10, 10, "1")
    ).inOrder()
  }

  @Test
  fun `page changes update latest page before persistence`() = runTest {
    val tracker = tracker(RecordingRecentPagesDao())
    val presenter = RecentPagePresenter(tracker, "madani")

    presenter.bind(flowOf(10, 11, 12))
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(tracker.latestPage.first()).isEqualTo(12)
  }

  @Test
  fun `pending visit hands off to recents and follows sync without restarting`() = runTest {
    val dao = FakeRecentPagesDao()
    val tracker = tracker(RecordingRecentPagesDao(dao))
    val presenter = RecentPagePresenter(tracker, "madani")

    tracker.latestPage.test {
      assertThat(awaitItem()).isEqualTo(Constants.NO_PAGE)
      presenter.bind(flowOf(50))
      testDispatcher.scheduler.runCurrent()
      presenter.unbind()
      testDispatcher.scheduler.runCurrent()

      assertThat(dao.recentPages()).isEmpty()
      assertThat(awaitItem()).isEqualTo(50)
      assertThat(tracker.latestPage.first()).isEqualTo(50)

      testDispatcher.scheduler.advanceUntilIdle()
      val local = dao.recentPages().single()
      assertThat(local.page).isEqualTo(50)
      expectNoEvents()

      dao.setRecentPages(listOf(RecentPage(200, local.timestamp + 1.seconds), local))
      assertThat(awaitItem()).isEqualTo(200)
      assertThat(tracker.latestPage.first()).isEqualTo(200)

      dao.removeRecentPages()
      assertThat(awaitItem()).isEqualTo(Constants.NO_PAGE)
      assertThat(tracker.latestPage.first()).isEqualTo(Constants.NO_PAGE)
    }
  }

  @Test
  fun `finishing an older save cannot clear a jump even to the same page`() = runTest {
    val dao = FakeRecentPagesDao()
    val tracker = tracker(RecordingRecentPagesDao(dao))
    val presenter = RecentPagePresenter(tracker, "madani")

    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    presenter.onJump(80)
    testDispatcher.scheduler.runCurrent()
    assertThat(tracker.latestPage.first()).isEqualTo(80)
    testDispatcher.scheduler.advanceUntilIdle()
    assertThat(dao.recentPages().single().page).isEqualTo(50)
    assertThat(tracker.latestPage.first()).isEqualTo(80)

    presenter.onJump(80)
    testDispatcher.scheduler.advanceUntilIdle()
    dao.saveRecentPage(null, 200, 200)
    assertThat(tracker.latestPage.first()).isEqualTo(80)
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()
    dao.saveRecentPage(null, 300, 300)
    assertThat(tracker.latestPage.first()).isEqualTo(300)
  }

  @Test
  fun `a replacement reader queues behind the previous reader without losing its position`() = runTest {
    val dao = RecordingRecentPagesDao()
    val tracker = tracker(dao)
    val first = RecentPagePresenter(tracker, "madani")
    val replacement = RecentPagePresenter(tracker, "madani")

    first.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    first.unbind()
    replacement.bind(flowOf(60))
    testDispatcher.scheduler.runCurrent()
    replacement.unbind()
    testDispatcher.scheduler.runCurrent()

    assertThat(dao.events).containsExactly("start 50->50")
    assertThat(tracker.latestPage.first()).isEqualTo(60)
    testDispatcher.scheduler.advanceUntilIdle()
    assertThat(dao.recentPages().map { it.page }).containsExactly(60, 50).inOrder()
    assertThat(tracker.latestPage.first()).isEqualTo(60)
  }

  @Test
  fun `skipped save on resume releases the pending page to synced progress`() = runTest {
    val dao = RecordingRecentPagesDao()
    val tracker = tracker(dao)
    val presenter = RecentPagePresenter(tracker, "madani")

    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()
    dao.replaceRecentPages(listOf(RecentPage(200, Instant.fromEpochSeconds(1))))

    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    assertThat(tracker.latestPage.first()).isEqualTo(50)
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(dao.saves).hasSize(1)
    assertThat(tracker.latestPage.first()).isEqualTo(200)
  }

  @Test
  fun `logout and account changes discard the old pending visit`() = runTest {
    val dao = RecordingRecentPagesDao()
    val tracker = tracker(dao)
    val presenter = RecentPagePresenter(tracker, "madani")

    accountGeneration.value = 1
    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    assertThat(tracker.latestPage.first()).isEqualTo(50)
    accountGeneration.value = 2
    assertThat(tracker.latestPage.first()).isEqualTo(Constants.NO_PAGE)
    accountGeneration.value = 3
    dao.replaceRecentPages(listOf(RecentPage(200, Instant.fromEpochSeconds(1))))
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(dao.saves).isEmpty()
    assertThat(tracker.latestPage.first()).isEqualTo(200)
  }

  @Test
  fun `switching accounts starts a new session even on the same page`() = runTest {
    val dao = RecordingRecentPagesDao()
    val presenter = presenter(dao)

    accountGeneration.value = 1
    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    accountGeneration.value = 2
    dao.removeRecentPages()
    presenter.bind(flowOf(50))
    testDispatcher.scheduler.runCurrent()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(dao.saves).containsExactly(Save(null, 50, 50, "1"), Save(null, 50, 50, "2")).inOrder()
  }

  @Test
  fun `a mushaf switch uses remapped recents and never saves the old page in the new mushaf`() = runTest {
    val dao = RecordingRecentPagesDao()
    val tracker = tracker(dao)
    val presenter = RecentPagePresenter(tracker, "madani")

    presenter.bind(flowOf(48))
    testDispatcher.scheduler.runCurrent()
    assertThat(tracker.latestPage.first()).isEqualTo(48)
    settings.setPageType("warsh")
    dao.replaceRecentPages(listOf(RecentPage(49, Instant.fromEpochSeconds(1))))
    assertThat(tracker.latestPage.first()).isEqualTo(49)
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(dao.saves).isEmpty()
    dao.removeRecentPages()
    settings.setPageType("madani")
    assertThat(tracker.latestPage.first()).isEqualTo(Constants.NO_PAGE)
  }

  private data class Save(val sessionId: String?, val startPage: Int, val page: Int, val resultId: String)

  private class RecordingRecentPagesDao(
    private val delegate: FakeRecentPagesDao = FakeRecentPagesDao()
  ) : RecentPagesDao by delegate {
    val saves = mutableListOf<Save>()
    val events = mutableListOf<String>()

    override suspend fun saveRecentPage(sessionId: String?, startPage: Int, page: Int): String {
      events += "start $startPage->$page"
      delay(100)
      val resultId = delegate.saveRecentPage(sessionId, startPage, page)
      saves += Save(sessionId, startPage, page, resultId)
      events += "finish $startPage->$page"
      return resultId
    }
  }
}
