package com.quran.mobile.feature.sync

import com.quran.shared.logging.MobileSyncLogDetail
import com.quran.shared.logging.MobileSyncLogSeverity
import com.quran.shared.logging.MobileSyncLogSink
import com.quran.shared.pipeline.SyncError
import com.quran.shared.pipeline.SyncErrorKind
import com.quran.shared.pipeline.SyncRun
import com.quran.shared.pipeline.SyncRunResult
import com.quran.shared.pipeline.SyncRunTrigger
import com.quran.shared.pipeline.SyncStatus
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SyncDiagnosticsTest {
  private lateinit var sink: MobileSyncLogSink
  private lateinit var detail: MobileSyncLogDetail
  private var now = 1_000_000L
  private var deadline = 0L

  private fun diagnostics(
    status: () -> SyncStatus = { SyncStatus.Idle },
    history: suspend () -> List<SyncRun> = { emptyList() }
  ) = SyncDiagnostics(
    environment = "PRODUCTION",
    history = history,
    status = status,
    initialDeadlineMillis = deadline,
    saveDeadline = { deadline = it },
    nowMillis = { now }
  ) { installed, level, mode ->
    assertEquals(MobileSyncLogSeverity.DEBUG, level)
    sink = installed
    detail = mode
  }

  private fun event(message: String) = sink.log(MobileSyncLogSeverity.DEBUG, "Sync", message)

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
    assertEquals(0L, deadline)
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
    assertFalse("stale" in diagnostics.report(includeRecording = true))
  }

  @Test fun `a restart restores full for only the remaining time and no old messages`() = runTest {
    diagnostics().start()
    event("before restart")
    val originalDeadline = now + 15.minutes.inWholeMilliseconds
    assertEquals(originalDeadline, deadline)
    now += 12.minutes.inWholeMilliseconds
    val restarted = diagnostics()
    assertEquals(MobileSyncLogDetail.FULL, detail)
    assertEquals(SyncDiagnostics.Recording.RECORDING, restarted.recording.value)
    event("startup details")
    restarted.start()
    assertEquals(originalDeadline, deadline)
    now = originalDeadline
    restarted.checkExpiry()
    assertEquals(SyncDiagnostics.Recording.STOPPED, restarted.recording.value)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertEquals(0L, deadline)
    val report = restarted.report(includeRecording = true)
    assertTrue("startup details" in report)
    assertFalse("before restart" in report)
    assertFalse("startup details" in restarted.report())
    assertEquals(SyncDiagnostics.Recording.OFF, diagnostics().recording.value)
  }

  @Test fun `a cold start after expiry or a backward clock jump starts safe`() {
    for (offset in listOf(-1L, 16.minutes.inWholeMilliseconds)) {
      deadline = now + offset
      assertEquals(SyncDiagnostics.Recording.OFF, diagnostics().recording.value)
      assertEquals(MobileSyncLogDetail.SAFE, detail)
      assertEquals(0L, deadline)
    }
  }

  @Test fun `the first callback after the deadline drops its private message and returns to safe`() = runTest {
    val diagnostics = diagnostics()
    diagnostics.start()
    now = deadline + 1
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
    diagnostics.clear(endSession = true)
    oldSafe.log(MobileSyncLogSeverity.DEBUG, "Sync", "old safe callback")
    oldFull.log(MobileSyncLogSeverity.DEBUG, "Sync", "old private callback")
    assertEquals(0L, deadline)
    assertEquals(MobileSyncLogDetail.SAFE, detail)
    assertEquals(SyncDiagnostics.Recording.OFF, diagnostics.recording.value)
    assertFalse("old " in diagnostics.report())
    assertFalse("old " in diagnostics.report(includeRecording = true))
    assertEquals(SyncDiagnostics.Recording.OFF, diagnostics().recording.value)
  }

  @Test fun `both logs bound events and a large batch cannot exhaust the recording`() = runTest {
    val diagnostics = diagnostics()
    repeat(301) { event("event-$it!") }
    val ordinary = diagnostics.report()
    assertFalse("event-0!" in ordinary)
    assertTrue("event-1!" in ordinary && "event-300!" in ordinary)
    diagnostics.start()
    event("older event")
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
