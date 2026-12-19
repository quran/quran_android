package com.quran.mobile.feature.notes.sheet

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.mobile.feature.notes.FormattedNoteText
import com.quran.mobile.feature.notes.R
import com.quran.mobile.feature.notes.SwipeToDeleteNote
import com.quran.mobile.feature.notes.noteRangeName
import com.quran.mobile.feature.notes.noteRangesName
import com.quran.mobile.feature.notes.noteRelativeDate
import com.quran.mobile.feature.notes.rememberNotesListState
import com.quran.page.common.data.QuranNaming

@Composable
internal fun AyahNotesSheet(
  state: AyahNotesState,
  quranNaming: QuranNaming,
  modifier: Modifier = Modifier
) {
  Column(modifier = modifier.fillMaxWidth()) {
    Box(
      modifier = Modifier
        .align(Alignment.CenterHorizontally)
        .padding(top = 18.dp, bottom = 14.dp)
        .size(width = 36.dp, height = 4.dp)
        .clip(RoundedCornerShape(percent = 100))
        .background(MaterialTheme.colorScheme.outlineVariant)
    )

    LazyColumn(
      modifier = Modifier.weight(1f, fill = false),
      state = rememberNotesListState(state.notes, headerCount = 1)
    ) {
      item(key = R.string.notes_title) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp)
        ) {
          Text(
            text = stringResource(R.string.notes_title),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
          )
          Text(
            text = quranNaming.noteRangeName(LocalContext.current, state.selection),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 9.dp)
          )
        }
      }

      itemsIndexed(state.notes, key = { _, note -> note.id }) { index, note ->
        SwipeToDeleteNote(onDelete = { state.eventSink(AyahNotesEvent.DeleteNote(note.id)) }) { rowModifier ->
          Column(
            modifier = rowModifier
              .fillMaxWidth()
              .background(MaterialTheme.colorScheme.surface)
              .clickable { state.eventSink(AyahNotesEvent.OpenNote(note.id)) }
              .padding(horizontal = 22.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
          ) {
            FormattedNoteText(note.body)
            Text(
              text = noteCaption(note, state.selection, quranNaming),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
        if (index < state.notes.lastIndex) HorizontalDivider(modifier = Modifier.padding(horizontal = 18.dp))
      }
    }

    SheetSnackbar(state)
    HorizontalDivider()
    NewNoteRow { state.eventSink(AyahNotesEvent.AddNote) }
  }
}

@Composable
private fun SheetSnackbar(state: AyahNotesState) {
  val count = state.pendingCount
  if (count > 0) {
    val message = pluralStringResource(R.plurals.notes_deleted, count, count)
    // Measure Undo in the same frame as the removal so the bottom-anchored sheet doesn't jump.
    Snackbar(
      modifier = Modifier.padding(12.dp).semantics { paneTitle = message },
      action = {
        TextButton(
          onClick = { state.eventSink(AyahNotesEvent.Undo) },
          colors = ButtonDefaults.textButtonColors(contentColor = SnackbarDefaults.actionColor)
        ) {
          Text(stringResource(R.string.notes_undo))
        }
      }
    ) {
      Text(message)
    }
  } else if (state.deleteFailed) {
    val host = remember { SnackbarHostState() }
    SnackbarHost(host)
    val message = stringResource(R.string.notes_delete_failed)
    LaunchedEffect(message) {
      host.showSnackbar(message)
      state.eventSink(AyahNotesEvent.DismissError)
    }
  }
}

@Composable
private fun noteCaption(note: Note, selection: NoteRange, quranNaming: QuranNaming): String {
  val date = noteRelativeDate(note.updatedAt)
  if (note.ranges.none { it.start < selection.start || it.end > selection.end }) return date

  val headingSura = selection.start.sura.takeIf { it == selection.end.sura }
  val ranges = quranNaming.noteRangesName(LocalContext.current, note.ranges, headingSura)
  return stringResource(R.string.notes_range_and_date, ranges, date)
}

@Composable
private fun NewNoteRow(onClick: () -> Unit) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .padding(horizontal = 22.dp, vertical = 13.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    Text(
      text = "+",
      fontSize = 20.sp,
      color = MaterialTheme.colorScheme.primary,
      textAlign = TextAlign.Center,
      modifier = Modifier.width(21.dp)
    )
    Text(
      text = stringResource(R.string.notes_new_note),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.primary
    )
  }
}
