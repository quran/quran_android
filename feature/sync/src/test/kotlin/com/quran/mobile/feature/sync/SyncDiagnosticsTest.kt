package com.quran.mobile.feature.sync

import com.quran.data.model.SyncRecording
import com.quran.shared.auth.model.AuthState
import com.quran.shared.auth.model.UserInfo
import com.quran.shared.logging.MobileSyncLogDetail
import com.quran.shared.logging.MobileSyncLogSeverity
import com.quran.shared.logging.MobileSyncLogSink
import com.quran.shared.pipeline.SyncError
import com.quran.shared.pipeline.SyncErrorKind
import com.quran.shared.pipeline.SyncRun
import com.quran.shared.pipeline.SyncRunResult
import com.quran.shared.pipeline.SyncRunTrigger
import com.quran.shared.pipeline.SyncStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SyncDiagnosticsTest {
  @get:Rule val temporaryFolder = TemporaryFolder()
  private val session = AuthSession(AuthState.Success(UserInfo(id = "user-a")), 1)
  private lateinit var safeLog: SyncLogStore
  private lateinit var privateLog: SyncLogStore
  private val privateDir get() = File(temporaryFolder.root, "sync-detail")
  private lateinit var sink: MobileSyncLogSink
  private lateinit var detail: MobileSyncLogDetail
  private var now = 1_000_000L
  private var saved: SyncRecording? = null

  @Before fun openLog() {
    safeLog = SyncLogStore(File(temporaryFolder.root, "sync-logs"), 512 * 1024, 5)
    privateLog = SyncLogStore.privateRecording(privateDir)
  }

  @After fun closeLog() = runBlocking {
    safeLog.close()
    privateLog.close()
  }

  private suspend fun restart() {
    safeLog.close()
    privateLog.close()
    openLog()
  }

  private fun diagnostics(
    status: () -> SyncStatus = { SyncStatus.Idle },
    restored: AuthSession? = session,
    history: suspend () -> List<SyncRun> = { emptyList() }
  ) = SyncDiagnostics(
    environment = "PRODUCTION",
    safeLog = safeLog,
    privateLog = privateLog,
    history = history,
    status = status,
    initialRecording = saved,
    saveRecording = { saved = it },
    nowMillis = { now }
  ) { installed, level, mode ->
    assertEquals(MobileSyncLogSeverity.DEBUG, level)
    sink = installed
    detail = mode
  }.also { if (restored != null) it.onSession(restored) }

  private fun event(message: String) = sink.log(MobileSyncLogSeverity.DEBUG, "Sync", message)

  @Test fun `a restored session keeps safe events and startup events but never private details`() = runTest {
    val first = diagnostics()
    event("before restart")
    first.start()
    event("private payload")
    sink.log(MobileSyncLogSeverity.INFO, "SyncHttp", "summary")
    first.stop()
    restart()

    val next = diagnostics(restored = null)
    event("during startup")
    assertFalse("before restart" in next.report())
    next.onSession(session)
    event("after restart")
    val report = next.report()
    val events = report.substringAfter("Recent sync events (oldest first)\n").trimEnd().lines()
    assertEquals(
      listOf("before restart", "summary", "during startup", "after restart"),
      events.map { it.split(' ', limit = 4).last() }
    )
    assertFalse("private payload" in safeLog.read())
    assertFalse("user-a" in report)
    event("later")
    assertFalse("later" in report)
  }

  @Test fun `a different account restored with the same generation cannot see earlier events`() = runTest {
    val first = diagnostics()
    event("previous account")
    first.start()
    event("previous recording")
    restart()
    val next = diagnostics(restored = AuthSession(AuthState.Success(UserInfo(id = "user-b")), 1))
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertNull(saved)
    assertTrue(privateLog.read().isEmpty())
    assertTrue(privateDir.list().isNullOrEmpty())
    event("current account")
    val report = next.report()
    assertFalse("previous account" in report)
    assertTrue("current account" in report)
    assertFalse("previous account" in safeLog.read())
  }

  @Test fun `a restored login waits for its user ID before reusing history`() = runTest {
    diagnostics()
    event("previous launch")
    restart()

    val auth = MutableStateFlow<AuthState>(AuthState.Success(null))
    val next = diagnostics(restored = null)
    auth.trackSignedInSession(backgroundScope, 1, next::onSession) {}
    runCurrent()
    event("awaiting profile")
    assertFalse("previous launch" in next.report())
    auth.value = session.state
    runCurrent()
    val report = next.report()
    assertTrue("previous launch" in report && "awaiting profile" in report)
  }

  @Test fun `a report in progress is discarded when the session ends`() = runTest {
    val history = CompletableDeferred<List<SyncRun>>()
    val diagnostics = diagnostics { history.await() }
    val preview = async { diagnostics.report() }
    runCurrent()
    diagnostics.onSession(AuthSession(AuthState.Idle, 1))
    history.complete(emptyList())
    preview.join()
    assertTrue(preview.isCancelled)
  }

  @Test fun `login keeps an active recording but retires the guest sink`() = runTest {
    val diagnostics = diagnostics(restored = AuthSession(AuthState.Idle, 0))
    diagnostics.start()
    val guest = sink
    event("login details")
    diagnostics.onSession(AuthSession(AuthState.Success(null), 1))
    event("waiting for profile")
    assertFalse("waiting for profile" in privateLog.read())
    diagnostics.onSession(session)
    guest.log(MobileSyncLogSeverity.INFO, "Sync", "late guest")
    event("private details")
    val recording = diagnostics.report(includeRecording = true)
    assertTrue("login details" in recording && "private details" in recording)
    assertTrue("waiting for profile" in recording)
    assertFalse("late guest" in recording)
    assertFalse("late guest" in diagnostics.report())
    restart()
    assertTrue("private details" in diagnostics().report(includeRecording = true))
  }

  @Test fun `starting before session restoration waits for an owner before writing to disk`() = runTest {
    val diagnostics = diagnostics(restored = null)
    diagnostics.start()
    event("while restoring")
    assertNull(saved)
    assertTrue(privateLog.read().isEmpty())
    diagnostics.onSession(session)
    assertTrue("while restoring" in diagnostics.report(includeRecording = true))
    assertTrue(saved!!.owner.isNotEmpty())
    assertFalse("user-a" in saved!!.owner)
  }

  @Test fun `a switch clears queued writes and a cold signed out start drops account history`() = runTest {
    val auth = MutableStateFlow<AuthState>(AuthState.Restoring)
    val diagnostics = diagnostics(restored = null)
    auth.trackSignedInSession(backgroundScope, 1, diagnostics::onSession) {}
    runCurrent()
    auth.value = session.state
    runCurrent()
    val oldSink = sink
    event("old account")
    auth.value = AuthState.Success(UserInfo(id = "user-b"))
    runCurrent()
    oldSink.log(MobileSyncLogSeverity.DEBUG, "Sync", "old callback")
    event("new account")
    val current = diagnostics.report()
    assertFalse("old " in current)
    assertTrue("new account" in current)

    restart()
    val guest = diagnostics(restored = AuthSession(AuthState.Idle, 2))
    event("failed login")
    assertFalse("new account" in guest.report())
    restart()
    assertTrue("failed login" in diagnostics(restored = AuthSession(AuthState.Idle, 2)).report())
  }

  @Test fun `ordinary reports include safe events from launch and omit server text`() = runTest {
    val diagnostics = diagnostics {
      List(21) { index ->
        SyncRun(
          Instant.fromEpochMilliseconds(0), Instant.fromEpochMilliseconds(100),
          SyncRunTrigger.MANUAL, SyncRunResult.FAILED, 3, index, 4, 2,
          SyncError(SyncErrorKind.SERVER, 503, "private-code", "private-note-and-token")
        )
      }
    }
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    event("startup event")
    val report = diagnostics.report()
    assertTrue("MANUAL FAILED" in report)
    assertTrue("attempts=3 pushed=19 pulled=4 held=2 error=SERVER http=503" in report)
    assertFalse("pushed=20" in report)
    assertFalse("private-" in report)
    assertTrue("startup event" in report)
  }

  @Test fun `an unfinished retry includes its category but no untrusted server details`() = runTest {
    val now = Instant.fromEpochMilliseconds(0)
    val error = SyncError(SyncErrorKind.SERVER, 503, "private-code", "private-message")
    val diagnostics = diagnostics(status = { SyncStatus.Retrying(now, error, now + 1.minutes) })
    val report = diagnostics.report()
    assertTrue("RETRYING error=SERVER next=1970-01-01T00:01:00Z" in report)
    assertFalse("private-" in report)
  }

  @Test fun `full is opt in and private events never enter the ordinary report`() = runTest {
    val diagnostics = diagnostics()
    event("before")
    diagnostics.start()
    assertEquals(MobileSyncLogDetail.FULL, detail)
    val privateSink = sink
    privateSink.log(MobileSyncLogSeverity.INFO, "SyncHttp", "200 GET /v1/sync")
    val body = "x".repeat(180_000) + "private-end"
    event(body)
    assertFalse("private-end" in diagnostics.report())
    val preview = diagnostics.report(includeRecording = true)
    assertTrue(body in preview)
    event("later")
    assertFalse("later" in preview)
    diagnostics.stop()
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertTrue(saved!!.stopped)
    privateSink.log(MobileSyncLogSeverity.DEBUG, "Sync", "stale")
    event("after")
    val ordinary = diagnostics.report()
    assertTrue("before" in ordinary && "200 GET /v1/sync" in ordinary && "after" in ordinary)
    assertFalse("private-end" in ordinary || "stale" in ordinary || "later" in ordinary)
    val recording = diagnostics.report(includeRecording = true)
    assertTrue("later" in recording)
    assertFalse("stale" in recording || "after" in recording)
    diagnostics.clear()
    assertFalse("later" in diagnostics.report(includeRecording = true))
    assertTrue("after" in diagnostics.report())
    diagnostics.start()
    privateSink.log(MobileSyncLogSeverity.DEBUG, "Sync", "stale")
    event("new recording")
    val replacement = diagnostics.report(includeRecording = true)
    assertTrue("new recording" in replacement)
    assertFalse("stale" in replacement || "later" in replacement)
  }

  @Test fun `a restart keeps private messages and restores full only for the remaining time`() = runTest {
    diagnostics().start()
    val body = "before restart\n" + "multiline\n".repeat(400)
    event(body)
    val original = saved
    val originalDeadline = now + 15.minutes.inWholeMilliseconds
    now += 12.minutes.inWholeMilliseconds
    restart()
    assertTrue(File(privateDir, "sync-detail.log.0").isFile)
    val restarted = diagnostics(restored = null)
    assertEquals(MobileSyncLogDetail.FULL, detail)
    assertEquals(SyncDiagnostics.Recording.RECORDING, restarted.recording.value)
    event("startup details")
    restarted.onSession(AuthSession(AuthState.Success(null), 1))
    assertFalse("before restart" in restarted.report(includeRecording = true))
    restarted.onSession(session)
    restarted.start()
    assertEquals(original, saved)
    now = originalDeadline
    restarted.checkExpiry()
    assertEquals(SyncDiagnostics.Recording.STOPPED, restarted.recording.value)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertTrue(saved!!.stopped)
    val report = restarted.report(includeRecording = true)
    assertTrue("startup details" in report)
    assertTrue(body in report)
    assertFalse("startup details" in restarted.report())
    restart()
    assertEquals(SyncDiagnostics.Recording.STOPPED, diagnostics().recording.value)
  }

  @Test fun `manual stop survives restart and retention is measured from start`() = runTest {
    val first = diagnostics()
    event("safe event")
    first.start()
    event("private content")
    val expiry = now + 24.hours.inWholeMilliseconds
    now += 5.minutes.inWholeMilliseconds
    first.stop()
    restart()
    val next = diagnostics()
    assertEquals(SyncDiagnostics.Recording.STOPPED, next.recording.value)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    now = expiry - 1
    assertTrue("private content" in next.report(includeRecording = true))
    now = expiry
    assertFalse("private content" in next.report(includeRecording = true))
    assertNull(saved)
    assertEquals(SyncDiagnostics.Recording.OFF, next.recording.value)
    assertTrue(privateLog.read().isEmpty())
    assertTrue(privateDir.list().isNullOrEmpty())
    assertTrue("safe event" in next.report())
  }

  @Test fun `capture can expire while the process is dead without losing the recording`() = runTest {
    diagnostics().start()
    event("recorded")
    restart()
    now += 16.minutes.inWholeMilliseconds
    val next = diagnostics()
    assertEquals(SyncDiagnostics.Recording.STOPPED, next.recording.value)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertTrue("recorded" in next.report(includeRecording = true))
  }

  @Test fun `startup purges expired or orphaned recordings even before session restoration`() = runTest {
    for (offset in listOf(-1L, 24.hours.inWholeMilliseconds, 0L)) {
      diagnostics().start()
      event("private")
      restart()
      now += offset
      if (offset == 0L) saved = null
      assertEquals(SyncDiagnostics.Recording.OFF, diagnostics(restored = null).recording.value)
      assertEquals(MobileSyncLogDetail.SAFE, detail)
      assertNull(saved)
      assertTrue(privateLog.read().isEmpty())
      assertTrue(privateDir.list().isNullOrEmpty())
    }
  }

  @Test fun `deleting a recording cancels a private report in progress`() = runTest {
    val history = CompletableDeferred<List<SyncRun>>()
    val diagnostics = diagnostics { history.await() }
    diagnostics.start()
    event("private")
    val preview = async { diagnostics.report(includeRecording = true) }
    runCurrent()
    diagnostics.clear()
    history.complete(emptyList())
    preview.join()
    assertTrue(preview.isCancelled)
    assertTrue(privateLog.read().isEmpty())
    assertTrue(privateDir.list().isNullOrEmpty())
  }

  @Test fun `the first callback after the deadline drops its private message and returns to safe`() = runTest {
    val diagnostics = diagnostics()
    diagnostics.start()
    now += 15.minutes.inWholeMilliseconds + 1
    event("private-late")
    event("ordinary")
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertEquals(SyncDiagnostics.Recording.STOPPED, diagnostics.recording.value)
    assertFalse("private-late" in diagnostics.report(includeRecording = true))
    assertFalse("private-late" in diagnostics.report())
    assertTrue("ordinary" in diagnostics.report())
  }

  @Test fun `ending a session forgets the opt in and both logs including stale writers`() = runTest {
    val diagnostics = diagnostics()
    val oldSafe = sink
    event("old safe")
    diagnostics.start()
    val oldFull = sink
    event("old full")
    diagnostics.onSession(AuthSession(AuthState.Idle, 1))
    oldSafe.log(MobileSyncLogSeverity.DEBUG, "Sync", "old safe callback")
    oldFull.log(MobileSyncLogSeverity.DEBUG, "Sync", "old private callback")
    assertNull(saved)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertEquals(SyncDiagnostics.Recording.OFF, diagnostics.recording.value)
    assertFalse("old " in diagnostics.report())
    assertFalse("old " in diagnostics.report(includeRecording = true))
    restart()
    assertFalse("old " in safeLog.read())
    assertFalse("old " in privateLog.read())
    assertEquals(SyncDiagnostics.Recording.OFF, diagnostics().recording.value)
  }

  @Test fun `both logs bound events and a large batch cannot exhaust the recording`() = runTest {
    val diagnostics = diagnostics()
    repeat(300) { event("event-$it!") }
    safeLog.read() // Drain the bounded writer before exercising the separate report limit.
    event("event-300!")
    val ordinary = diagnostics.report()
    assertFalse("event-0!" in ordinary)
    assertTrue("event-1!" in ordinary && "event-300!" in ordinary)
    diagnostics.start()
    event("older event")
    privateLog.read()
    event("x".repeat(2_100_000))
    val large = diagnostics.report(includeRecording = true)
    assertFalse("older event" in large)
    assertTrue("[truncated]" in large)
    event("last")
    val tail = diagnostics.report(includeRecording = true)
    assertTrue("last" in tail)
    assertFalse("[truncated]" in tail)
  }

  @Test fun `history failures and timeouts never leak the error or block sharing a recording`() = runTest {
    val diagnostics = diagnostics { error("private-error") }
    diagnostics.start()
    event("recorded")
    val report = diagnostics.report(includeRecording = true)
    assertTrue("History unavailable" in report)
    assertFalse("private-error" in report)
    assertTrue("recorded" in report)
    assertTrue("History unavailable" in diagnostics { awaitCancellation() }.report())
  }
}
