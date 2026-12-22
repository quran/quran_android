package com.quran.mobile.feature.notes.state

import androidx.compose.foundation.text.input.TextFieldState
import com.quran.data.model.note.NoteRange
import kotlin.time.Instant

internal sealed interface NoteEditorTarget {
  data class New(val range: NoteRange) : NoteEditorTarget
  data class Existing(val id: String, val startReading: Boolean = false) : NoteEditorTarget
}

internal data class NoteEditorState(
  val text: TextFieldState?,
  val ranges: List<NoteRange>,
  val updatedAt: Instant?,
  val arabicText: String?,
  val isNew: Boolean,
  val isReading: Boolean,
  val isWriting: Boolean,
  val result: NoteEditorResult?,
  val canSave: Boolean,
  val minimumLengthHint: Int?,
  val dialog: NoteEditorDialog?,
  val error: NoteEditorError?,
  val eventSink: (NoteEditorEvent) -> Unit
) {
  val isDismissed: Boolean
    get() = result != null

  val isEditable: Boolean
    get() = text != null && !isWriting && !isDismissed && dialog == null

  val showDelete: Boolean
    get() = !isNew && text != null && minimumLengthHint == null

  companion object {
    /** Leave room to trim a paste before the 10,000-unit save limit. */
    const val MAX_INPUT_LENGTH = 20_000
  }
}

internal enum class NoteEditorResult { NewNoteSaved, Closed }

internal enum class NoteEditorDialog { DiscardChanges, DeleteNote }

internal sealed interface NoteEditorError {
  data object LoadFailed : NoteEditorError
  data object NoteMissing : NoteEditorError
  data class TooShort(val minLength: Int) : NoteEditorError
  data class TooLong(val maxLength: Int) : NoteEditorError
  data object SaveFailed : NoteEditorError
  data object DeleteFailed : NoteEditorError
}

internal sealed interface NoteEditorEvent {
  data object Close : NoteEditorEvent
  data object Edit : NoteEditorEvent
  data object Save : NoteEditorEvent
  data object Delete : NoteEditorEvent
  data object ConfirmDiscard : NoteEditorEvent
  data object ConfirmDelete : NoteEditorEvent
  data object DismissDialog : NoteEditorEvent
  data object DismissError : NoteEditorEvent
}
