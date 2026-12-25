package com.quran.mobile.feature.sync.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.quran.mobile.feature.sync.SyncDiagnostics
import com.quran.mobile.feature.sync.state.SendLogsState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class SendLogsPresenter(
  private val diagnostics: SyncDiagnostics?,
  private val appInfo: () -> String,
  private val logs: () -> String,
  private val prepareShare: (String) -> () -> Unit,
  private val onClose: () -> Unit,
  private val io: CoroutineDispatcher = Dispatchers.IO,
  private val onError: () -> Unit
) {
  @Composable
  fun present(): SendLogsState {
    var description by rememberSaveable { mutableStateOf("") }
    val recording = diagnostics?.recording?.collectAsState()?.value
    val generation = diagnostics?.reportGeneration?.collectAsState()?.value

    // Only the description survives a session change, a deleted recording or recreation.
    return key(generation) {
      val scope = rememberCoroutineScope()
      var report by remember { mutableStateOf<LogReport?>(null) }
      var includeRecording by remember { mutableStateOf(true) }
      var busy by remember { mutableStateOf(false) }
      val snapshot = report
      val included = includeRecording
      val preview = remember(snapshot, included) { snapshot?.text(included) }

      LaunchedEffect(recording) {
        diagnostics?.millisUntilRecordingChange()?.let {
          delay(it)
          diagnostics.checkExpiry()
        }
      }

      fun isCurrent(): Boolean {
        diagnostics?.checkExpiry()
        return diagnostics?.reportGeneration?.value == generation
      }

      fun runAction(action: suspend () -> Unit) {
        if (busy || !isCurrent()) return
        busy = true
        scope.launch {
          try {
            action()
          } catch (e: CancellationException) {
            throw e
          } catch (_: Exception) {
            onError()
          } finally {
            busy = false
          }
        }
      }

      SendLogsState(
        description = description,
        recording = recording,
        preview = preview,
        includeRecording = includeRecording,
        busy = busy,
        onDescriptionChange = { if (!busy) description = it },
        onRecordingChange = { enabled ->
          if (!busy && isCurrent()) {
            if (enabled) diagnostics?.start() else diagnostics?.stop()
          }
        },
        onDelete = { if (!busy && isCurrent()) diagnostics?.clear() },
        onIncludeChange = { if (!busy && isCurrent()) includeRecording = it },
        onReview = {
          val problem = description
          if (problem.isNotBlank() && report == null) runAction {
            val result = withContext(io) {
              LogReport(appInfo(), problem, logs(), diagnostics?.report())
            }
            if (isCurrent()) {
              includeRecording = true
              report = result
              delay(300) // A second tap on Review must not trigger Share.
            }
          }
        },
        onShare = {
          if (preview != null && snapshot === report && included == includeRecording) runAction {
            val share = withContext(io) { prepareShare(preview) }
            if (isCurrent() && report != null) share()
          }
        },
        onBack = { if (report != null) report = null else onClose() }
      )
    }
  }
}

private class LogReport(appInfo: String, problem: String, logs: String, sync: SyncDiagnostics.Report?) {
  private val standard = buildString {
    appendLine(appInfo.trimEnd('\n'))
    appendLine()
    appendLine("# Problem")
    appendLine(problem)
    appendLine()
    appendLine("# Logs")
    append(logs)
    if (sync != null) {
      if (!endsWith('\n')) appendLine()
      appendLine()
      appendLine("# Sync Diagnostics")
      append(sync.safe)
    }
  }
  private val detailed = sync?.detailed.orEmpty()

  fun text(includeRecording: Boolean): String =
    if (includeRecording && detailed.isNotEmpty()) {
      "$standard\n# Detailed Sync Logs\n$detailed"
    } else standard
}
