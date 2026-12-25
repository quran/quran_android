package com.quran.mobile.feature.sync

import com.quran.data.model.SyncRecording
import com.quran.shared.auth.model.AuthState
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
import java.security.MessageDigest
import java.util.UUID
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Install before graph creation so a restart can capture startup within the original opt-in window.
 * Keep private startup events in memory until the restored account matches the recording.
 */
internal class SyncDiagnostics(
  private val environment: String,
  private val safeLog: SyncLogStore,
  private val privateLog: SyncLogStore,
  private val history: suspend () -> List<SyncRun>,
  private val status: () -> SyncStatus,
  initialRecording: SyncRecording?,
  private val saveRecording: (SyncRecording?) -> Unit,
  private val nowMillis: () -> Long = System::currentTimeMillis,
  private val configure: (MobileSyncLogSink, MobileSyncLogSeverity, MobileSyncLogDetail) -> Unit = MobileSyncLogging::configure
) {
  enum class Recording { OFF, RECORDING, STOPPED }

  private val state = MutableStateFlow(Recording.OFF)
  val recording = state.asStateFlow()

  // A delete followed immediately by a new recording can skip OFF for collectors.
  private val generation = MutableStateFlow(0)
  val reportGeneration = generation.asStateFlow()

  private var startup: EventLog? = EventLog()
  private var signedInSession: Int? = null
  private var loggerGeneration = 0
  private var owner: String? = null
  private var current = initialRecording
  private var privateStartup = EventLog()

  init {
    updateRecording(unexpiredRecording())
  }

  /** Hold startup events until the SDK can identify the owner of the restored session. */
  @Synchronized
  fun onSession(auth: AuthSession) {
    checkExpiry()
    if (signedInSession != auth.signedInSession) {
      if (signedInSession != null) {
        startup = null
        clear()
      } else if (startup == null) {
        // A recording started before login stays active. Retire the guest sink.
        installLogger()
      }
      signedInSession = auth.signedInSession
      generation.value++
    } else if (startup == null) {
      return // Profile refresh in the same session.
    }

    // Older sessions can restore before the user ID is available. Never share a log
    // between unidentified accounts.
    if (auth.state is AuthState.Success && auth.state.userInfo == null) {
      if (startup == null) startup = EventLog()
      return
    }
    val previousOwner = owner
    val resolved = logOwner(auth)
    owner = resolved
    safeLog.selectOwner(resolved)
    startup?.snapshot()?.forEach(safeLog::append)
    startup = null

    val saved = current ?: return
    if (saved.owner != resolved) {
      // A recording started here can follow the guest into login. A restored recording
      // must match its owner before any of its contents become available.
      if (saved.owner.isNotEmpty() && saved.owner != previousOwner) {
        clear()
        return
      }
      updateRecording(saved.copy(owner = resolved))
    }
    privateLog.selectOwner(saved.id)
    privateStartup.snapshot().forEach(privateLog::append)
    privateStartup = EventLog()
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
    checkExpiry()
    if (state.value != Recording.OFF) return
    // An interrupted deletion must not mix two recordings from the same session.
    val id = UUID.randomUUID().toString()
    val resolved = if (startup == null) owner else null
    if (resolved != null) privateLog.selectOwner(id)
    updateRecording(SyncRecording(id, resolved.orEmpty(), nowMillis()))
  }

  private fun updateRecording(value: SyncRecording?) {
    if (value != current) {
      if (current?.id != value?.id) generation.value++
      current = value
      // A new recording stays in memory until we know which session owns it.
      saveRecording(value?.takeIf { it.owner.isNotEmpty() })
    }
    if (value == null) {
      // Also clean up an interrupted deletion at launch.
      privateStartup = EventLog()
      privateLog.selectOwner(null)
    }
    state.value = when {
      value == null -> Recording.OFF
      value.stopped -> Recording.STOPPED
      else -> Recording.RECORDING
    }
    installLogger()
  }

  private fun unexpiredRecording(): SyncRecording? {
    val saved = current ?: return null
    val age = nowMillis() - saved.startedAtMillis
    return when {
      age !in 0 until RETENTION_MILLIS -> null
      !saved.stopped && age >= DURATION_MILLIS -> saved.copy(stopped = true)
      else -> saved
    }
  }

  @Synchronized
  fun checkExpiry() {
    val valid = unexpiredRecording()
    if (valid != current) updateRecording(valid)
  }

  @Synchronized
  fun millisUntilRecordingChange(): Long? {
    val saved = current ?: return null
    val limit = if (saved.stopped) RETENTION_MILLIS else DURATION_MILLIS
    return limit - (nowMillis() - saved.startedAtMillis)
  }

  /** Resume SAFE logging and keep the private recording available for separate review. */
  @Synchronized
  fun stop() {
    checkExpiry()
    val saved = current ?: return
    if (saved.stopped) return
    updateRecording(saved.copy(stopped = true))
  }

  @Synchronized
  fun clear() = updateRecording(null)

  private fun installLogger() {
    val generation = ++loggerGeneration
    val full = state.value == Recording.RECORDING
    val detail = if (full) MobileSyncLogDetail.FULL else MobileSyncLogDetail.SAFE
    configure({ severity, tag, message ->
      synchronized(this) {
        // A callback can arrive after stop, logout or a new recording. Never redirect it.
        if (generation != loggerGeneration) return@synchronized
        checkExpiry()
        if (full && state.value != Recording.RECORDING) return@synchronized
        val prefix = "${Clock.System.now()} $severity ${tag.take(64)} "
        val line = if (message.length > MAX_CHARS - prefix.length) {
          prefix + message.take(MAX_CHARS - prefix.length - TRUNCATED.length) + TRUNCATED
        } else prefix + message
        if (full) {
          if (startup == null) privateLog.append(line) else privateStartup.add(line)
        }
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

  class Report(val safe: String, val detailed: String)

  suspend fun report(): Report {
    val version = synchronized(this) {
      checkExpiry()
      generation.value
    }
    val events = synchronized(this) { startup?.snapshot() } ?: safeLog.recentEvents()
    val includeDetails = synchronized(this) { current != null && startup == null }
    val detailed = if (includeDetails) privateLog.recentEvents().joinToString("\n") else ""
    val runs = try {
      withTimeoutOrNull(3.seconds) { history() }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      null
    }
    val safe = buildString {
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
      if (events.isNotEmpty()) {
        appendLine()
        appendLine("Recent sync events (oldest first)")
        events.forEach { appendLine(it) }
      }
    }
    synchronized(this) {
      checkExpiry()
      if (version != generation.value) throw CancellationException("Sync session or recording changed")
    }
    return Report(safe, detailed)
  }

  private suspend fun SyncLogStore.recentEvents(): List<String> {
    val events = EventLog()
    forEachEntry(events::add)
    return events.snapshot()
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
    val RETENTION_MILLIS = 24.hours.inWholeMilliseconds
    const val MAX_ENTRIES = 300
    const val MAX_CHARS = 2 * 1024 * 1024
    const val TRUNCATED = " [truncated]"
  }
}
