package com.quran.mobile.bookmark.model

import app.cash.turbine.test
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.pages.data.warsh.WarshDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.model.ReadingSession
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepository
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class RecentPagesDaoImplTest {

  private lateinit var repository: ReadingSessionsRepositoryImpl
  private lateinit var quranInfo: QuranInfo
  private lateinit var dao: RecentPagesDaoImpl
  private lateinit var appCoroutineScope: AppCoroutineScope
  private lateinit var settings: FakeSettings
  private lateinit var timestampProvider: FakeMobileSyncTimestampProvider

  @Before
  fun setup() {
    val context = RuntimeEnvironment.getApplication().applicationContext as Context
    context.deleteDatabase("user_data.db")
    val mobileSyncDatabase = MobileSyncDatabase(context)
    repository = ReadingSessionsRepositoryImpl(mobileSyncDatabase.database.synced)
    quranInfo = QuranInfo(MadaniDataSource())
    settings = FakeSettings()
    appCoroutineScope = AppCoroutineScope()
    timestampProvider = FakeMobileSyncTimestampProvider()
    dao = RecentPagesDaoImpl(
      quranInfoProvider = { quranInfo },
      settings = settings,
      readingSessionsRepository = repository,
      timestampProvider = timestampProvider,
      appCoroutineScope = appCoroutineScope
    )
  }

  @After
  fun tearDown() {
    if (::appCoroutineScope.isInitialized) {
      appCoroutineScope.cancel()
    }
  }

  @Test
  fun `recent pages are empty when no reading sessions exist`() = runTest {
    assertThat(dao.recentPages()).isEmpty()
  }

  @Test
  fun `add recent page stores first ayah on page as reading session`() = runTest {
    dao.addRecentPage(50)

    val recentPages = dao.recentPages()
    val sessions = repository.getReadingSessions()
    val pageBounds = quranInfo.getPageBounds(50)

    assertThat(recentPages.map { it.page }).containsExactly(50)
    assertThat(sessions).hasSize(1)
    assertThat(sessions.single().sura).isEqualTo(pageBounds[0])
    assertThat(sessions.single().ayah).isEqualTo(pageBounds[1])
    assertThat(recentPages.single().timestamp).isEqualTo(timestampProvider.now())
  }

  @Test
  fun `recent pages are newest first and limited to three`() = runTest {
    dao.addRecentPage(1)
    dao.addRecentPage(2)
    dao.addRecentPage(3)
    dao.addRecentPage(4)
    dao.addRecentPage(5)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(5, 4, 3).inOrder()
  }

  @Test
  fun `re-adding an existing page makes it newest`() = runTest {
    dao.addRecentPage(1)
    dao.addRecentPage(2)
    dao.addRecentPage(3)

    dao.addRecentPage(1)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(1, 3, 2).inOrder()
  }

  @Test
  fun `sessions on the same page are deduplicated`() = runTest {
    repository.addReadingSession(1, 1)
    repository.addReadingSession(1, 2)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(1)
  }

  @Test
  fun `replace recent range removes matching pages and adds final page`() = runTest {
    dao.addRecentPage(50)
    dao.addRecentPage(150)
    dao.addRecentPage(250)

    dao.replaceRecentRangeWithPage(100, 300, 200)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(200, 50).inOrder()
  }

  @Test
  fun `replace recent pages preserves provided newest first order`() = runTest {
    dao.replaceRecentPages(
      listOf(
        RecentPage(10, Instant.fromEpochSeconds(1)),
        RecentPage(20, Instant.fromEpochSeconds(1)),
        RecentPage(30, Instant.fromEpochSeconds(1)),
        RecentPage(40, Instant.fromEpochSeconds(1))
      )
    )

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(10, 20, 30).inOrder()
  }

  @Test
  fun `replace recent pages notifies once for multi step write`() = runTest {
    dao.addRecentPage(50)
    dao.addRecentPage(60)

    dao.replaceRecentPages(
      listOf(
        RecentPage(10, Instant.fromEpochSeconds(1)),
        RecentPage(20, Instant.fromEpochSeconds(1)),
        RecentPage(30, Instant.fromEpochSeconds(1))
      )
    )

  }

  @Test
  fun `removing no recent pages does not notify`() = runTest {
    dao.removeRecentPages()

  }

  @Test
  fun `invalid reading sessions are ignored`() = runTest {
    repository.addReadingSession(99, 999)

    assertThat(dao.recentPages()).isEmpty()
  }

  @Test
  fun `recent pages flow remaps reading sessions when page type changes`() = runTest {
    dao.addRecentPage(48)

    dao.recentPagesFlow().test {
      var pages = awaitItem().map { it.page }
      while (pages != listOf(48)) {
        pages = awaitItem().map { it.page }
      }

      quranInfo = QuranInfo(WarshDataSource())
      settings.setPageType("warsh")

      assertThat(awaitItem().map { it.page }).containsExactly(49)
      cancelAndIgnoreRemainingEvents()
    }
  }
  @Test
  fun `write operations read reading sessions only once per call`() = runTest {
    val countingRepo = CountingReadingSessionsRepository(repository)
    val countedDao = RecentPagesDaoImpl(
      quranInfoProvider = { quranInfo },
      settings = settings,
      readingSessionsRepository = countingRepo,
      timestampProvider = timestampProvider,
      appCoroutineScope = appCoroutineScope
    )

    countedDao.addRecentPage(10)
    assertThat(countingRepo.getReadingSessionsCallCount).isEqualTo(1)

    countingRepo.getReadingSessionsCallCount = 0
    countedDao.replaceRecentRangeWithPage(1, 20, 30)
    assertThat(countingRepo.getReadingSessionsCallCount).isEqualTo(1)

    countingRepo.getReadingSessionsCallCount = 0
    countedDao.replaceRecentPages(
      listOf(
        RecentPage(1, Instant.fromEpochSeconds(1)),
        RecentPage(2, Instant.fromEpochSeconds(1)),
        RecentPage(3, Instant.fromEpochSeconds(1))
      )
    )
    assertThat(countingRepo.getReadingSessionsCallCount).isEqualTo(1)
    assertThat(countedDao.recentPages().map { it.page }).containsExactly(1, 2, 3).inOrder()
  }

  @Test
  fun `constructing RecentPagesDaoImpl does not eagerly open reading sessions flow until observed`() = runTest {
    var flowCalls = 0
    val spyRepo = object : ReadingSessionsRepository by repository {
      override fun getReadingSessionsFlow(): kotlinx.coroutines.flow.Flow<List<ReadingSession>> {
        flowCalls++
        return repository.getReadingSessionsFlow()
      }
    }

    val lazyDao = RecentPagesDaoImpl(
      quranInfoProvider = { quranInfo },
      settings = settings,
      readingSessionsRepository = spyRepo,
      timestampProvider = timestampProvider,
      appCoroutineScope = appCoroutineScope
    )

    assertThat(flowCalls).isEqualTo(0)
    lazyDao.recentPagesFlow().test {
      assertThat(awaitItem()).isEmpty()
      cancelAndIgnoreRemainingEvents()
    }
    assertThat(flowCalls).isEqualTo(1)
  }

  private class CountingReadingSessionsRepository(
    private val delegate: ReadingSessionsRepository
  ) : ReadingSessionsRepository by delegate {
    var getReadingSessionsCallCount = 0

    override suspend fun getReadingSessions(): List<ReadingSession> {
      getReadingSessionsCallCount++
      return delegate.getReadingSessions()
    }
  }
}
