package com.quran.mobile.feature.sync.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.test
import com.quran.mobile.feature.sync.AuthSession
import com.quran.mobile.feature.sync.SyncDiagnostics
import com.quran.mobile.feature.sync.SyncDiagnostics.Recording
import com.quran.mobile.feature.sync.SyncLogStore
import com.quran.shared.auth.model.AuthState
import com.quran.shared.auth.model.UserInfo
import com.quran.shared.logging.MobileSyncLogSeverity
import com.quran.shared.logging.MobileSyncLogSink
import com.quran.shared.pipeline.SyncStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.time.Duration.Companion.days

@OptIn(ExperimentalCoroutinesApi::class)
class SendLogsPresenterTest {
  @get:Rule val folder = TemporaryFolder()
  private lateinit var sink: MobileSyncLogSink
  private var now = 0L
  private var reads = 0
  private val shared = mutableListOf<String>()
  private var beforeShare: () -> Unit = {}
  private val signedIn = AuthSession(AuthState.Success(UserInfo(id = "user")), 1)

  private fun TestScope.states(diagnostics: SyncDiagnostics?) = moleculeFlow(RecompositionMode.Immediate) {
    SendLogsPresenter(
      diagnostics = diagnostics,
      appInfo = { "Quran version\ndebug info\n\n" },
      logs = { "app log ${++reads}\n" },
      prepareShare = { text ->
        beforeShare()
        return@SendLogsPresenter { shared.add(text) }
      },
      onClose = { error("Unexpected close") },
      io = StandardTestDispatcher(testScheduler),
      onError = { error("Unexpected report error") }
    ).present()
  }

  private fun withSync(test: suspend TestScope.(SyncDiagnostics) -> Unit) = runTest {
    val io = StandardTestDispatcher(testScheduler)
    val safe = SyncLogStore(folder.newFolder(), 1024, 2, io)
    val detailed = SyncLogStore(folder.newFolder(), 1024, 2, io)
    val diagnostics = SyncDiagnostics(
      environment = "TEST",
      safeLog = safe,
      privateLog = detailed,
      history = { emptyList() },
      status = { SyncStatus.Idle },
      initialRecording = null,
      saveRecording = {},
      nowMillis = { now + testScheduler.currentTime }
    ) { installed, _, _ -> sink = installed }
    diagnostics.onSession(AuthSession(AuthState.Idle, 0))
    try {
      test(diagnostics)
    } finally {
      safe.close()
      detailed.close()
    }
  }

  @Test fun `unconfigured builds require a problem and share only app information and logs`() = runTest {
    states(null).test {
      val initial = awaitItem()
      assertNull(initial.recording)
      assertFalse(initial.canReview)
      initial.onDescriptionChange(" \n ")
      val blank = awaitItem()
      blank.onReview()
      assertFalse(blank.canReview)
      assertEquals(0, reads)
      blank.onDescriptionChange("Problem\nnext line")
      val form = awaitItem()
      assertTrue(form.canReview)
      form.onReview()
      runCurrent()
      val review = expectMostRecentItem()
      val expected = "Quran version\ndebug info\n\n# Problem\nProblem\nnext line\n\n# Logs\napp log 1\n"
      assertEquals(expected, review.preview)
      assertFalse(review.hasRecording)
      assertTrue(review.busy)
      advanceTimeBy(299)
      review.onShare()
      runCurrent()
      assertTrue(shared.isEmpty())
      advanceTimeBy(1)
      runCurrent()
      val ready = expectMostRecentItem()
      assertFalse(ready.busy)
      ready.onShare()
      runCurrent()
      assertEquals(listOf(expected), shared)
      expectMostRecentItem().onBack()
      val back = awaitItem()
      assertNull(back.preview)
      assertEquals(form.description, back.description)
    }
  }

  @Test fun `signed out users can record stop and delete without replacing a stopped capture`() = withSync { sync ->
    states(sync).test {
      val off = awaitItem()
      assertEquals(Recording.OFF, off.recording)
      off.onRecordingChange(true)
      runCurrent()
      val recording = expectMostRecentItem()
      assertEquals(Recording.RECORDING, recording.recording)
      recording.onRecordingChange(false)
      runCurrent()
      val stopped = expectMostRecentItem()
      assertEquals(Recording.STOPPED, stopped.recording)
      stopped.onDelete()
      runCurrent()
      assertEquals(Recording.OFF, expectMostRecentItem().recording)
    }
  }

  @Test fun `review freezes both logs and shares exactly the selected sections`() = withSync { sync ->
    sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "safe event")
    sync.start()
    sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "private event")
    states(sync).test {
      awaitItem().onDescriptionChange("failed login")
      awaitItem().onReview()
      advanceTimeBy(300)
      runCurrent()
      val review = expectMostRecentItem()
      val full = checkNotNull(review.preview)
      assertTrue(review.hasRecording && review.includeRecording)
      assertTrue("app log 1\n\n# Sync Diagnostics\nSync environment TEST" in full)
      assertTrue("safe event" in full && "\n# Detailed Sync Logs\n" in full && "private event" in full)
      sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "later event")
      sync.stop()
      runCurrent()
      val stopped = expectMostRecentItem()
      assertEquals(full, stopped.preview)
      stopped.onIncludeChange(false)
      stopped.onShare()
      runCurrent()
      assertTrue(shared.isEmpty())
      val limited = awaitItem()
      assertEquals(full.substringBefore("\n# Detailed Sync Logs"), limited.preview)
      assertFalse("private event" in limited.preview.orEmpty())
      limited.onShare()
      runCurrent()
      assertEquals(listOf(limited.preview), shared)
      expectMostRecentItem().onIncludeChange(true)
      val restored = awaitItem()
      assertEquals(full, restored.preview)
      restored.onShare()
      runCurrent()
      assertEquals(listOf(limited.preview, full), shared)
      assertEquals(1, reads)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `signing in drops even an empty guest recording preview`() = withSync { sync ->
    sync.start()
    states(sync).test {
      awaitItem().onDescriptionChange("issue")
      awaitItem().onReview()
      advanceTimeBy(300)
      runCurrent()
      val review = expectMostRecentItem()
      assertTrue(review.hasRecording)
      assertFalse("# Detailed Sync Logs" in checkNotNull(review.preview))
      sync.onSession(signedIn)
      runCurrent()
      assertNull(expectMostRecentItem().preview)
      review.onShare()
      runCurrent()
      assertTrue(shared.isEmpty())
    }
  }

  @Test fun `deleting and immediately restarting discards unchecked details too`() = withSync { sync ->
    sync.start()
    sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "private event")
    states(sync).test {
      awaitItem().onDescriptionChange("issue")
      awaitItem().onReview()
      advanceTimeBy(300)
      runCurrent()
      expectMostRecentItem().onIncludeChange(false)
      assertFalse(awaitItem().includeRecording)
      sync.clear()
      sync.start()
      runCurrent()
      val state = expectMostRecentItem()
      assertNull(state.preview)
      assertEquals("issue", state.description)
    }
  }

  @Test fun `a recording expires while review stays open without interaction`() = withSync { sync ->
    sync.start()
    sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "private event")
    states(sync).test {
      awaitItem().onDescriptionChange("issue")
      awaitItem().onReview()
      advanceTimeBy(300)
      runCurrent()
      assertTrue("private event" in checkNotNull(expectMostRecentItem().preview))
      advanceTimeBy(1.days)
      runCurrent()
      val form = expectMostRecentItem()
      assertNull(form.preview)
      assertEquals(Recording.OFF, form.recording)
    }
  }

  @Test fun `expiry during attachment preparation prevents sharing`() = withSync { sync ->
    sync.start()
    sink.log(MobileSyncLogSeverity.DEBUG, "Sync", "private event")
    beforeShare = { now += 1.days.inWholeMilliseconds }
    states(sync).test {
      awaitItem().onDescriptionChange("issue")
      awaitItem().onReview()
      advanceTimeBy(300)
      runCurrent()
      expectMostRecentItem().onShare()
      runCurrent()
      assertNull(expectMostRecentItem().preview)
      assertTrue(shared.isEmpty())
    }
  }
}
