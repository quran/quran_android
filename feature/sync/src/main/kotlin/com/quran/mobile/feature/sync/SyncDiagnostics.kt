package com.quran.mobile.feature.sync

import com.quran.shared.logging.MobileSyncLogDetail
import com.quran.shared.logging.MobileSyncLogSeverity
import com.quran.shared.logging.MobileSyncLogSink
import com.quran.shared.logging.MobileSyncLogging
import com.quran.shared.pipeline.SyncRun
import com.quran.shared.pipeline.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Install before graph creation so a restart can capture startup within the original opt-in window.
 * Only the deadline survives process death. Private details never enter an ordinary report.
 */
internal class SyncDiagnostics(
  private val environment: String,
  private val history: suspend () -> List<SyncRun>,
  private val status: () -> SyncStatus,
  initialDeadlineMillis: Long,
  private val saveDeadline: (Long) -> Unit,
  private val nowMillis: () -> Long = System::currentTimeMillis,
  private val configure: (MobileSyncLogSink, MobileSyncLogSeverity, MobileSyncLogDetail) -> Unit = MobileSyncLogging::configure
) {
  enum class Recording { OFF, RECORDING, STOPPED }

  private val state = MutableStateFlow(Recording.OFF)
  val recording = state.asStateFlow()

  private var safe = EventLog()
  private var privateLog = EventLog()
  private var deadline = initialDeadlineMillis

  init {
    if (deadline != 0L) {
      if (withinWindow()) state.value = Recording.RECORDING else updateDeadline(0L)
    }
    installLogger()
  }

  @Synchronized
  fun start() {
    if (state.value != Recording.OFF) return
    updateDeadline(nowMillis() + DURATION_MILLIS)
    state.value = Recording.RECORDING
    installLogger()
  }

  // A clock change must not turn a short recording into an open-ended one.
  private fun withinWindow() = deadline - nowMillis() in 1..DURATION_MILLIS

  private fun updateDeadline(value: Long) {
    deadline = value
    saveDeadline(value)
  }

  @Synchronized
  fun checkExpiry() {
    if (state.value == Recording.RECORDING && !withinWindow()) stop()
  }

  /** Resume SAFE logging and keep the private recording available for separate review. */
  @Synchronized
  fun stop() {
    if (state.value != Recording.RECORDING) return
    updateDeadline(0L)
    state.value = Recording.STOPPED
    installLogger()
  }

  @Synchronized
  fun clear(endSession: Boolean = false) {
    if (deadline != 0L) updateDeadline(0L)
    if (endSession) safe = EventLog()
    privateLog = EventLog()
    state.value = Recording.OFF
    installLogger()
  }

  private val activeLog get() = if (state.value == Recording.RECORDING) privateLog else safe

  private fun installLogger() {
    val target = activeLog
    val detail = if (target === privateLog) MobileSyncLogDetail.FULL else MobileSyncLogDetail.SAFE
    configure({ severity, tag, message ->
      synchronized(this) {
        // A callback can arrive after stop, logout or a new recording. Never redirect it.
        if (detail == MobileSyncLogDetail.FULL) checkExpiry()
        if (target !== activeLog) return@synchronized
        val prefix = "${Clock.System.now()} $severity ${tag.take(64)} "
        target.add(prefix, message)
        // The SDK guarantees identical INFO and higher messages in both modes. Keep those
        // summaries available even when the user chooses not to share the private recording.
        if (detail == MobileSyncLogDetail.FULL && severity >= MobileSyncLogSeverity.INFO) {
          safe.add(prefix, message)
        }
      }
    }, MobileSyncLogSeverity.DEBUG, detail)
  }

  /** Freeze the preview so the recipient gets precisely what was reviewed. */
  suspend fun report(includeRecording: Boolean = false): String {
    val runs = try {
      withTimeoutOrNull(3.seconds) { history() }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
    val details = synchronized(this) { (if (includeRecording) privateLog else safe).snapshot() }
    return buildString {
      appendLine("Sync environment $environment")
      appendLine("Generated ${Clock.System.now()}")
      // A running or retrying sync will not appear in the history until it finishes.
      val current = when (val value = status()) {
        SyncStatus.Idle -> "IDLE"
        SyncStatus.Syncing -> "SYNCING"
        is SyncStatus.Retrying -> "RETRYING error=${value.error.kind.name} next=${value.nextAttemptAt}"
        is SyncStatus.Failed -> "FAILED error=${value.error.kind.name}"
        is SyncStatus.Succeeded -> "SUCCEEDED"
      }
      appendLine("Current status $current")
      appendLine()
      appendLine("Recent syncs (newest first)")
      when {
        runs == null -> appendLine("History unavailable")
        runs.isEmpty() -> appendLine("No syncs recorded")
        else -> runs.take(20).forEach { run ->
          append("${run.endedAt} ${run.trigger.name} ${run.result.name} duration=${run.endedAt - run.startedAt}")
          append(" attempts=${run.attempts} pushed=${run.pushed} pulled=${run.pulled} held=${run.held}")
          // Never render SyncRun, SyncError, serverCode or message. The server controls free text.
          run.error?.let { error ->
            append(" error=${error.kind.name}")
            error.httpStatus?.let { append(" http=$it") }
          }
          appendLine()
        }
      }
      if (details.isNotEmpty()) {
        appendLine()
        appendLine(if (includeRecording) "Private sync recording (oldest first)" else "Recent sync events (oldest first)")
        details.forEach { appendLine(it) }
      }
    }
  }

  // One FULL message can contain an entire batch of notes. Bound total memory while retaining
  // complete HTTP bodies whenever they fit, instead of clipping every message at 512 characters.
  private class EventLog {
    private val entries = ArrayDeque<String>()
    private var characters = 0

    fun add(prefix: String, message: String) {
      val line = prefix + if (message.length > MAX_CHARS - prefix.length) {
        message.take(MAX_CHARS - prefix.length - TRUNCATED.length) + TRUNCATED
      } else message
      while (entries.size >= MAX_ENTRIES || characters + line.length > MAX_CHARS) {
        characters -= entries.removeFirst().length
      }
      entries.addLast(line)
      characters += line.length
    }

    fun snapshot() = entries.toList()
  }

  private companion object {
    val DURATION_MILLIS = 15.minutes.inWholeMilliseconds
    const val MAX_ENTRIES = 300
    const val MAX_CHARS = 2 * 1024 * 1024
    const val TRUNCATED = " [truncated]"
  }
}
