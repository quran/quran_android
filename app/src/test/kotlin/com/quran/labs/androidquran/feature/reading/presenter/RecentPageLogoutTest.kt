package com.quran.labs.androidquran.feature.reading.presenter

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeSettings
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.bookmark.model.RecentPagesDaoImpl
import com.quran.mobile.bookmark.time.DefaultMobileSyncTimestampProvider
import com.quran.mobile.feature.sync.ReadingSessionWrites
import com.quran.shared.persistence.DriverFactory
import com.quran.shared.persistence.MobileSyncDatabase
import com.quran.shared.persistence.model.ReadingSession
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepository
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepositoryImpl
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class RecentPageLogoutTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  @Test
  fun `logout drains a suspended save and rejects old visits queued behind the reset`() = runTest {
    DriverFactory(RuntimeEnvironment.getApplication()).makeDriver().use { driver ->
      val store = ReadingSessionsRepositoryImpl(MobileSyncDatabase(driver).synced)
      val lookupStarted = CompletableDeferred<Unit>()
      val releaseLookup = CompletableDeferred<Unit>()
      val sessions = object : ReadingSessionsRepository by store {
        override suspend fun getReadingSessions(): List<ReadingSession> {
          val result = store.getReadingSessions()
          if (lookupStarted.complete(Unit)) releaseLookup.await()
          return result
        }
      }
      val settings = FakeSettings()
      val accountGeneration = MutableStateFlow(0)
      val writes = ReadingSessionWrites(accountGeneration)
      val info = QuranInfo(MadaniDataSource())
      val dao = RecentPagesDaoImpl({ info }, settings, sessions, DefaultMobileSyncTimestampProvider())
      val tracker = LatestPageTracker(dao, settings, writes)
      val reader = RecentPagePresenter(tracker, "madani")
      reader.bind(flowOf(50, 51))
      testScheduler.runCurrent()
      reader.unbind()
      lookupStarted.await()

      val logout = launch {
        writes.serialized {
          accountGeneration.value++
          dao.removeRecentPages()
        }
      }
      testScheduler.runCurrent()
      reader.bind(flowOf(52))
      testScheduler.runCurrent()
      reader.unbind()
      testScheduler.runCurrent()
      assertThat(accountGeneration.value).isEqualTo(0)
      releaseLookup.complete(Unit)
      logout.join()
      testScheduler.runCurrent()

      assertThat(store.getReadingSessions()).isEmpty()
      assertThat(tracker.latestPage.first()).isEqualTo(Constants.NO_PAGE)
    }
  }
}
