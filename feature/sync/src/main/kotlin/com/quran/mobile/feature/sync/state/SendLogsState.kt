package com.quran.mobile.feature.sync.state

import com.quran.mobile.feature.sync.SyncDiagnostics.Recording

internal class SendLogsState(
  val description: String,
  val recording: Recording?,
  val preview: String?,
  val includeRecording: Boolean,
  val busy: Boolean,
  val onDescriptionChange: (String) -> Unit,
  val onRecordingChange: (Boolean) -> Unit,
  val onDelete: () -> Unit,
  val onIncludeChange: (Boolean) -> Unit,
  val onReview: () -> Unit,
  val onShare: () -> Unit,
  val onBack: () -> Unit
) {
  val canReview = description.isNotBlank() && !busy
  val hasRecording = recording == Recording.RECORDING || recording == Recording.STOPPED
}
