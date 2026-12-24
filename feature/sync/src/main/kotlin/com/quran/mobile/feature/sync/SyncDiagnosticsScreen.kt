package com.quran.mobile.feature.sync

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.mobile.feature.sync.SyncDiagnostics.Recording
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import androidx.appcompat.R as AppCompatR
import com.quran.mobile.common.ui.core.R as UiCoreR

private data class ReportPreview(val text: String, val includesRecording: Boolean)

/** Available even before sign-in, so a failed login can be recorded and reported. */
@Composable
fun SyncDiagnosticsScreen(
  manager: QuranSyncManager,
  buildInfo: String,
  onBack: () -> Unit,
  onShare: suspend (String) -> Unit
) {
  val session by manager.signedInSession.collectAsStateWithLifecycle()
  // Discard any preview and pending work on a session change. Never save a report in a Bundle.
  key(session) {
    DiagnosticsContent(manager.diagnostics, buildInfo, onBack, onShare)
  }
}

@Composable
private fun DiagnosticsContent(
  diagnostics: SyncDiagnostics,
  buildInfo: String,
  onBack: () -> Unit,
  onShare: suspend (String) -> Unit
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val recording by diagnostics.recording.collectAsStateWithLifecycle()
  var preview by remember { mutableStateOf<ReportPreview?>(null) }
  var confirmRecording by remember { mutableStateOf(false) }
  var busy by remember { mutableStateOf(false) }
  val report = preview
  fun reviewOrShare(includeRecording: Boolean = false) {
    if (busy) return
    if (includeRecording || report?.includesRecording == true) {
      diagnostics.checkExpiry()
      if (diagnostics.recording.value == Recording.OFF) {
        preview = null
        return
      }
    }
    busy = true
    scope.launch {
      try {
        if (report == null) {
          preview = ReportPreview("$buildInfo\n${diagnostics.report(includeRecording)}", includeRecording)
        } else {
          onShare(report.text)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        Toast.makeText(context, R.string.quran_sync_error_unknown, Toast.LENGTH_LONG).show()
      } finally {
        busy = false
      }
    }
  }

  LifecycleResumeEffect(diagnostics) {
    diagnostics.checkExpiry()
    onPauseOrDispose { }
  }
  LaunchedEffect(recording) {
    if (recording == Recording.OFF && preview?.includesRecording == true) preview = null
  }
  BackHandler(enabled = report != null) { preview = null }
  if (confirmRecording) {
    AlertDialog(
      onDismissRequest = { confirmRecording = false },
      title = { Text(stringResource(R.string.quran_sync_diagnostics)) },
      text = { Text(stringResource(R.string.quran_sync_record_help)) },
      confirmButton = {
        TextButton(onClick = {
          confirmRecording = false
          diagnostics.start()
        }) { Text(stringResource(R.string.quran_sync_record_start)) }
      },
      dismissButton = {
        TextButton(onClick = { confirmRecording = false }) { Text(stringResource(UiCoreR.string.cancel)) }
      }
    )
  }
  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          val title = if (report?.includesRecording == true) {
            R.string.quran_sync_review_recording
          } else R.string.quran_sync_diagnostics
          Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        navigationIcon = {
          IconButton(onClick = { if (report != null) preview = null else onBack() }) {
            Icon(
              QuranIcons.ArrowBack,
              stringResource(AppCompatR.string.abc_action_bar_up_description)
            )
          }
        }
      )
    }
  ) { padding ->
    Column(
      modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
      horizontalAlignment = Alignment.CenterHorizontally
    ) {
      val content = Modifier.widthIn(max = 600.dp).fillMaxWidth()
      if (report != null) {
        // A single response batch can contain hundreds of thousands of characters.
        val lines = remember(report) {
          report.text.lines().flatMap { if (it.length > 1024) it.chunked(1024) else listOf(it) }
        }
        LazyColumn(modifier = content.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
          items(lines) { line ->
            Text(
              line,
              modifier = Modifier.fillMaxWidth(),
              style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = FontFamily.Monospace,
                textDirection = TextDirection.Ltr
              )
            )
          }
        }
        Button(
          onClick = { reviewOrShare() },
          enabled = !busy,
          modifier = content.padding(vertical = 12.dp)
        ) { Text(stringResource(R.string.quran_sync_share_report)) }
      } else {
        LazyColumn(
          modifier = content,
          contentPadding = PaddingValues(vertical = 16.dp),
          verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
          item { Text(stringResource(R.string.quran_sync_report_summary)) }
          item {
            Button(onClick = { reviewOrShare() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
              Text(stringResource(R.string.quran_sync_review_report))
            }
          }
          item { HorizontalDivider() }
          if (recording != Recording.OFF) {
            item { Text(stringResource(R.string.quran_sync_record_help)) }
            item {
              OutlinedButton(
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                onClick = { reviewOrShare(includeRecording = true) }
              ) { Text(stringResource(R.string.quran_sync_review_recording)) }
            }
          }
          item {
            val label = when (recording) {
              Recording.OFF -> R.string.quran_sync_record_start
              Recording.RECORDING -> R.string.quran_sync_record_stop
              Recording.STOPPED -> R.string.quran_sync_record_delete
            }
            OutlinedButton(
              modifier = Modifier.fillMaxWidth(),
              enabled = !busy,
              onClick = {
                when (recording) {
                  Recording.OFF -> confirmRecording = true
                  Recording.RECORDING -> diagnostics.stop()
                  Recording.STOPPED -> diagnostics.clear()
                }
              }
            ) { Text(stringResource(label)) }
          }
        }
      }
    }
  }
}
