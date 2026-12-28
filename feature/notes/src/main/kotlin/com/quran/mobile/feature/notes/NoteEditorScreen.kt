package com.quran.mobile.feature.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLengthReject
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.mobile.feature.notes.state.NoteEditorDialog
import com.quran.mobile.feature.notes.state.NoteEditorError
import com.quran.mobile.feature.notes.state.NoteEditorEvent
import com.quran.mobile.feature.notes.state.NoteEditorState
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import kotlinx.coroutines.flow.first
import androidx.appcompat.R as AppCompatR

@Composable
internal fun NoteEditorScreen(
  state: NoteEditorState,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider
) {
  val scroll = rememberScrollState()
  // Only new notes and an explicit Edit from the reader should request focus.
  val focusOnOpen = remember { state.isNew || state.isReading }
  var focused by remember { mutableStateOf(false) }
  LaunchedEffect(focused) {
    if (focused) snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) }
  }
  Surface {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .systemBarsPadding()
        .displayCutoutPadding()
        .imePadding()
    ) {
      val page = Modifier.weight(1f).fillMaxWidth()
      if (state.isReading) {
        // Scrolling before the note loads would lose a restored position.
        Column(if (state.text == null) page else page.verticalScroll(scroll)) {
          NoteHeader(state, quranNaming, typefaceProvider)
          state.text?.let { text ->
            FormattedNoteText(text.text.toString(), Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
          }
        }
      } else {
        Layout(
          modifier = page.verticalScroll(scroll),
          content = {
            NoteHeader(state, quranNaming, typefaceProvider)
            Box(Modifier.onFocusChanged { focused = it.hasFocus }) {
              state.text?.let { NoteField(it, focusOnOpen, state.isEditable) }
            }
          }
        ) { (header, field), constraints ->
          val heading = header.measure(constraints.copy(minHeight = 0))
          // Let the header scroll away in short windows. The field scrolls its own cursor into view.
          val viewport = constraints.minHeight
          val height = (viewport - heading.height).coerceAtLeast(minOf(viewport, 96.dp.roundToPx()))
          val editor = field.measure(constraints.copy(minHeight = height, maxHeight = height))
          layout(constraints.maxWidth, heading.height + height) {
            heading.placeRelative(0, 0)
            editor.placeRelative(0, heading.height)
          }
        }
      }
      HorizontalDivider()
      NoteBottomBar(state)
    }
  }

  state.dialog?.let { ConfirmationDialog(it, state.eventSink) }
  state.error?.let { error ->
    val dismiss = { state.eventSink(NoteEditorEvent.DismissError) }
    AlertDialog(
      onDismissRequest = dismiss,
      text = { Text(errorMessage(error, state.text != null)) },
      confirmButton = {
        TextButton(onClick = dismiss) { Text(stringResource(android.R.string.ok)) }
      }
    )
  }
}

@Composable
private fun NoteHeader(
  state: NoteEditorState,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider
) {
  Column {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      IconButton(onClick = { state.eventSink(NoteEditorEvent.Close) }, enabled = !state.isWriting) {
        if (state.isReading) {
          Icon(QuranIcons.ArrowBack, stringResource(AppCompatR.string.abc_action_bar_up_description))
        } else {
          Icon(QuranIcons.Close, stringResource(R.string.notes_close))
        }
      }
      Column(modifier = Modifier.weight(1f).padding(horizontal = 4.dp)) {
        Text(
          text = quranNaming.noteRangesName(LocalContext.current, state.ranges),
          style = MaterialTheme.typography.titleMedium
        )
        state.updatedAt?.let {
          var isTimeExact by rememberExactTimes()
          Text(
            text = stringResource(R.string.notes_edited, noteTime(it, isTimeExact)),
            modifier = Modifier
              .clickable(onClickLabel = timesActionLabel(isTimeExact)) { isTimeExact = !isTimeExact }
              .dottedLine(MaterialTheme.colorScheme.onSurfaceVariant),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
      if (state.isReading) {
        TextButton(onClick = { state.eventSink(NoteEditorEvent.Edit) }, enabled = state.isEditable) {
          Text(stringResource(R.string.notes_edit))
        }
      } else {
        TextButton(onClick = { state.eventSink(NoteEditorEvent.Save) }, enabled = state.canSave) {
          Text(stringResource(R.string.notes_save))
        }
      }
    }
    state.arabicText?.let {
      NoteVerse(
        text = it,
        typefaceProvider = typefaceProvider,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        maxLines = 2
      )
    }
    HorizontalDivider()
  }
}

@Composable
private fun NoteVerse(
  text: String,
  typefaceProvider: UthmaniTypefaceProvider,
  maxLines: Int,
  modifier: Modifier = Modifier
) {
  Text(
    text = text,
    modifier = modifier,
    style = MaterialTheme.typography.bodyLarge.copy(
      textDirection = TextDirection.Rtl,
      fontFamily = remember(typefaceProvider) { FontFamily(typefaceProvider.typeface()) },
      fontSize = 18.sp,
      letterSpacing = 0.sp,
      lineHeight = 30.sp,
      platformStyle = PlatformTextStyle(includeFontPadding = true)
    ),
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis
  )
}

@Composable
private fun NoteField(text: TextFieldState, focusOnOpen: Boolean, editable: Boolean) {
  val focus = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val window = LocalWindowInfo.current
  var openKeyboard by rememberSaveable { mutableStateOf(focusOnOpen) }
  LaunchedEffect(text) {
    if (editable && openKeyboard) {
      snapshotFlow { window.isWindowFocused }.first { it }
      focus.requestFocus()
      keyboard?.show()
      openKeyboard = false
    }
  }
  val style = MaterialTheme.typography.bodyLarge.copy(
    color = MaterialTheme.colorScheme.onSurface,
    textDirection = TextDirection.Content
  )
  BasicTextField(
    state = text,
    modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp).focusRequester(focus),
    readOnly = !editable,
    inputTransformation = InputTransformation.maxLengthReject(NoteEditorState.MAX_INPUT_LENGTH),
    textStyle = style,
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    decorator = { field ->
      Box(propagateMinConstraints = true) {
        if (text.text.isEmpty()) {
          Text(
            text = stringResource(R.string.notes_placeholder),
            style = style,
            textAlign = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Right else TextAlign.Left,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
        field()
      }
    }
  )
}

@Composable
private fun NoteBottomBar(state: NoteEditorState) {
  Box(
    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
    contentAlignment = Alignment.CenterEnd
  ) {
    if (state.minimumLengthHint != null) {
      Text(
        text = stringResource(R.string.notes_min_length, state.minimumLengthHint),
        modifier = Modifier.padding(end = 8.dp),
        style = MaterialTheme.typography.bodySmall,
        textAlign = TextAlign.End,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    } else if (state.showDelete) {
      IconButton(
        onClick = { state.eventSink(NoteEditorEvent.Delete) },
        enabled = state.isEditable,
        modifier = Modifier.size(48.dp)
      ) {
        Icon(QuranIcons.Close, stringResource(R.string.notes_delete_note), tint = MaterialTheme.colorScheme.error)
      }
    }
  }
}

@Composable
private fun ConfirmationDialog(dialog: NoteEditorDialog, eventSink: (NoteEditorEvent) -> Unit) {
  val deleting = dialog == NoteEditorDialog.DeleteNote
  val dismiss = { eventSink(NoteEditorEvent.DismissDialog) }
  AlertDialog(
    onDismissRequest = dismiss,
    title = {
      Text(stringResource(if (deleting) R.string.notes_confirm_delete else R.string.notes_confirm_discard))
    },
    confirmButton = {
      TextButton(onClick = {
        eventSink(if (deleting) NoteEditorEvent.ConfirmDelete else NoteEditorEvent.ConfirmDiscard)
      }) {
        Text(
          text = stringResource(if (deleting) R.string.notes_delete else R.string.notes_discard),
          color = MaterialTheme.colorScheme.error
        )
      }
    },
    dismissButton = {
      TextButton(onClick = dismiss) {
        Text(stringResource(if (deleting) android.R.string.cancel else R.string.notes_keep_editing))
      }
    }
  )
}

@Composable
private fun errorMessage(error: NoteEditorError, hasDraft: Boolean): String = when (error) {
  NoteEditorError.LoadFailed -> stringResource(R.string.notes_load_failed)
  NoteEditorError.NoteMissing -> stringResource(if (hasDraft) R.string.notes_missing_draft else R.string.notes_missing)
  is NoteEditorError.TooShort -> stringResource(R.string.notes_min_length, error.minLength)
  is NoteEditorError.TooLong -> stringResource(R.string.notes_too_long, error.maxLength)
  NoteEditorError.SaveFailed -> stringResource(R.string.notes_save_failed)
  NoteEditorError.DeleteFailed -> stringResource(R.string.notes_delete_failed)
}
