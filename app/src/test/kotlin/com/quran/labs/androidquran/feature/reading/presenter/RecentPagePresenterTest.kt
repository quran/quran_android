package com.quran.labs.androidquran.feature.reading.presenter

import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.RecentPagesDao
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Instant

class RecentPagePresenterTest {

  private val testDispatcher = StandardTestDispatcher()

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

    presenter.bind(flowOf(10, 11, 12))
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.unbind()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(recentPagesDao.saves).containsExactly(Save(null, 10, 12, "1"))
  }

  @Test
  fun `first visit saves without movement`() = runTest {
    val recentPagesDao = RecordingRecentPagesDao()
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")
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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")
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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val presenter = RecentPagePresenter(recentPagesDao, LatestPageTracker(), "madani")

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
    val tracker = LatestPageTracker()
    val presenter = RecentPagePresenter(RecordingRecentPagesDao(), tracker, "madani")

    presenter.bind(flowOf(10, 11, 12))
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(tracker.latestPage.value?.page).isEqualTo(12)
    assertThat(tracker.latestPage.value?.pageType).isEqualTo("madani")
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
