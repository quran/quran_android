package com.quran.mobile.feature.sync

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.quran.labs.androidquran.common.ui.core.LocalQuranColors
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.mobile.feature.sync.SyncDiagnostics.Recording
import com.quran.mobile.feature.sync.presenter.SendLogsPresenter
import com.quran.mobile.feature.sync.state.SendLogsState
import androidx.appcompat.R as AppCompatR

/** Reads and prepares the attachment on IO. The returned share action runs on main after revalidation. */
@Composable
fun SendLogs(
  manager: QuranSyncManager,
  appInfo: () -> String,
  logs: () -> String,
  onBack: () -> Unit,
  prepareShare: (String) -> () -> Unit
) {
  val context = LocalContext.current
  val diagnostics = manager.diagnostics.takeIf { manager.isConfigured }
  val presenter = remember {
    SendLogsPresenter(diagnostics, appInfo, logs, prepareShare, onBack) {
      Toast.makeText(context, R.string.quran_sync_error_unknown, Toast.LENGTH_LONG).show()
    }
  }
  val state = presenter.present()
  LifecycleResumeEffect(diagnostics) {
    diagnostics?.checkExpiry()
    onPauseOrDispose { }
  }
  BackHandler(enabled = state.preview != null, onBack = state.onBack)
  SendLogsScreen(state)
}

@Composable
internal fun SendLogsScreen(state: SendLogsState) {
  val reviewing = state.preview != null
  BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
    val compact = maxHeight < 240.dp
    Scaffold(
      topBar = {
        if (!compact || reviewing) {
          TopAppBar(
            title = {
              val title = if (reviewing) R.string.quran_send_logs_review else R.string.quran_send_logs_title
              Text(stringResource(title), maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            navigationIcon = {
              IconButton(onClick = state.onBack) {
                Icon(QuranIcons.ArrowBack, stringResource(AppCompatR.string.abc_action_bar_up_description))
              }
            }
          )
        }
      }
    ) { padding ->
      Column(
        modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
      ) {
        val content = Modifier.widthIn(max = 600.dp).fillMaxWidth()
        if (state.preview == null) {
          LogForm(state, content.weight(1f))
        } else {
          LogPreview(state, state.preview, content.weight(1f))
        }
        Button(
          onClick = if (reviewing) state.onShare else state.onReview,
          enabled = if (reviewing) !state.busy else state.canReview,
          modifier = content.padding(vertical = if (compact) 0.dp else 12.dp).heightIn(min = 48.dp)
        ) {
          Text(stringResource(if (reviewing) R.string.quran_send_logs_share else R.string.quran_send_logs_review))
        }
      }
    }
  }
}

@Composable
private fun LogForm(state: SendLogsState, modifier: Modifier) {
  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(24.dp)
  ) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
      Text(stringResource(R.string.quran_send_logs_problem), style = MaterialTheme.typography.titleMedium)
      OutlinedTextField(
        value = state.description,
        onValueChange = state.onDescriptionChange,
        readOnly = state.busy,
        placeholder = { Text(stringResource(R.string.quran_send_logs_hint)) },
        minLines = 4,
        maxLines = 8,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
      )
      HelpText(stringResource(R.string.quran_send_logs_help))
    }
    val recording = state.recording ?: return@Column
    HorizontalDivider()
    val recordingOn = recording == Recording.RECORDING
    val row = if (recording == Recording.STOPPED) Modifier else Modifier.toggleable(
      value = recordingOn,
      enabled = !state.busy,
      role = Role.Switch,
      onValueChange = state.onRecordingChange
    )
    Row(modifier = row, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.quran_send_logs_detailed), style = MaterialTheme.typography.titleMedium)
        val message = if (recording == Recording.STOPPED) {
          R.string.quran_send_logs_ready
        } else R.string.quran_send_logs_warning
        HelpText(stringResource(message))
      }
      if (recording != Recording.STOPPED) {
        Switch(checked = recordingOn, enabled = !state.busy, onCheckedChange = null)
      }
    }
    if (recordingOn) {
      CautionCard {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            stringResource(R.string.quran_send_logs_reproduce),
            color = LocalQuranColors.current.caution,
            style = MaterialTheme.typography.titleMedium
          )
          HelpText(stringResource(R.string.quran_send_logs_return))
        }
      }
    } else if (recording == Recording.STOPPED) {
      OutlinedButton(onClick = state.onDelete, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(R.string.quran_sync_record_delete))
      }
    }
  }
}

@Composable
private fun HelpText(text: String) {
  Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CautionCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
  val colors = LocalQuranColors.current
  Surface(
    shape = MaterialTheme.shapes.medium,
    color = colors.cautionBackground,
    border = BorderStroke(1.dp, colors.cautionSeparator),
    modifier = Modifier.fillMaxWidth()
  ) {
    Row(modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      content()
    }
  }
}

@Composable
private fun IncludeRecording(state: SendLogsState) {
  CautionCard(
    Modifier.toggleable(
      value = state.includeRecording,
      enabled = !state.busy,
      role = Role.Checkbox,
      onValueChange = state.onIncludeChange
    )
  ) {
    Checkbox(checked = state.includeRecording, onCheckedChange = null, enabled = !state.busy)
    Column {
      Text(stringResource(R.string.quran_send_logs_include), style = MaterialTheme.typography.titleMedium)
      HelpText(stringResource(R.string.quran_send_logs_privacy))
    }
  }
}

@Composable
private fun LogPreview(state: SendLogsState, text: String, modifier: Modifier) {
  // A single response batch can contain hundreds of thousands of characters.
  val lines = remember(text) {
    text.lineSequence().flatMap { if (it.length > 1024) it.chunked(1024) else listOf(it) }.toList()
  }
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
    if (state.hasRecording) IncludeRecording(state)
    Surface(
      modifier = Modifier.fillMaxSize(),
      shape = MaterialTheme.shapes.medium,
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
      LazyColumn(contentPadding = PaddingValues(16.dp)) {
        items(lines) { line ->
          Text(
            line,
            color = when {
              line == "# Detailed Sync Logs" -> LocalQuranColors.current.caution
              line.startsWith("# ") -> MaterialTheme.colorScheme.primary
              else -> MaterialTheme.colorScheme.onSurface
            },
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodySmall.copy(
              fontFamily = FontFamily.Monospace,
              textDirection = TextDirection.Ltr
            )
          )
        }
      }
    }
  }
}
