package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import com.quran.shared.logging.MobileSyncLogDetail
import com.quran.shared.logging.MobileSyncLogSeverity
import com.quran.shared.logging.MobileSyncLogSink
import com.quran.shared.logging.MobileSyncLogging
import com.quran.shared.pipeline.SyncRun
import com.quran.shared.pipeline.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.security.MessageDigest
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Install before graph creation so a restart can capture startup within the original opt-in window.
 * SAFE events survive process death. Only the deadline survives for a private recording.
 */
internal class SyncDiagnostics(
  private val environment: String,
  private val safeLog: SyncLogStore,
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

  private var startup: EventLog? = EventLog()
  private var signedInSession: Int? = null
  private var loggerGeneration = 0
  private var privateLog = EventLog()
  private var deadline = initialDeadlineMillis

  init {
    if (deadline != 0L) {
      if (withinWindow()) state.value = Recording.RECORDING else updateDeadline(0L)
    }
    installLogger()
  }

  /** Hold startup events until the SDK can identify the owner of the restored session. */
  @Synchronized
  fun onSession(auth: AuthSession) {
    if (signedInSession != auth.signedInSession) {
      if (signedInSession != null) {
        startup = null
        clear()
      } else if (startup == null) {
        // A recording started before login stays active. Retire the guest sink.
        installLogger()
      }
      signedInSession = auth.signedInSession
    } else if (startup == null) {
      return // Profile refresh in the same session.
    }

    // Older sessions can restore before the user ID is available. Never share a log
    // between unidentified accounts.
    if (auth.state is AuthState.Success && auth.state.userInfo == null) {
      if (startup == null) startup = EventLog()
      return
    }
    safeLog.selectOwner(logOwner(auth))
    startup?.snapshot()?.forEach(safeLog::append)
    startup = null
  }

  // A different account can be restored before the saved generation advances. Only persist
  // a fingerprint alongside the files, never the account ID or any part of it in a report.
  private fun logOwner(auth: AuthSession): String {
    val account = when (val state = auth.state) {
      is AuthState.Success -> "account:${state.userInfo?.id}"
      else -> "guest"
    }
    val owner = "$environment:${auth.session}:$account"
    return MessageDigest.getInstance("SHA-256").digest(owner.toByteArray()).toHexString()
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
  fun clear() {
    if (deadline != 0L) updateDeadline(0L)
    privateLog = EventLog()
    state.value = Recording.OFF
    installLogger()
  }

  private fun installLogger() {
    val generation = ++loggerGeneration
    val full = state.value == Recording.RECORDING
    val detail = if (full) MobileSyncLogDetail.FULL else MobileSyncLogDetail.SAFE
    configure({ severity, tag, message ->
      synchronized(this) {
        // A callback can arrive after stop, logout or a new recording. Never redirect it.
        if (full) checkExpiry()
        if (generation != loggerGeneration) return@synchronized
        val prefix = "${Clock.System.now()} $severity ${tag.take(64)} "
        val line = if (message.length > MAX_CHARS - prefix.length) {
          prefix + message.take(MAX_CHARS - prefix.length - TRUNCATED.length) + TRUNCATED
        } else prefix + message
        if (full) privateLog.add(line)
        // The SDK guarantees identical INFO and higher messages in both modes. Keep those
        // summaries available even when the user chooses not to share the private recording.
        if (!full || severity >= MobileSyncLogSeverity.INFO) {
          // One SAFE event per line so report limits still count events after a restart.
          val event = line.replace('\n', ' ').replace('\r', ' ')
          startup?.add(event) ?: safeLog.append(event)
        }
      }
    }, MobileSyncLogSeverity.DEBUG, detail)
  }

  /** Freeze the preview so the recipient gets precisely what was reviewed. */
  suspend fun report(includeRecording: Boolean = false): String {
    val session = synchronized(this) { signedInSession }
    val runs = try {
      withTimeoutOrNull(3.seconds) { history() }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
    val details = synchronized(this) {
      if (includeRecording) privateLog.snapshot() else startup?.snapshot()
    } ?: withContext(Dispatchers.Default) {
      val events = EventLog()
      safeLog.read().lineSequence().filter { it.isNotEmpty() }.forEach(events::add)
      events.snapshot()
    }
    if (session != synchronized(this) { signedInSession }) {
      throw CancellationException("Sync session changed")
    }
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

    fun add(line: String) {
      if (line.length > MAX_CHARS) return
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
