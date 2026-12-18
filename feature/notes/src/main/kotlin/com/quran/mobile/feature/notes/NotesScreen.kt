package com.quran.mobile.feature.notes

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.note.Note
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.modifier.autoMirror
import com.quran.mobile.feature.notes.presenter.NotesEvent
import com.quran.mobile.feature.notes.presenter.NotesState
import com.quran.page.common.data.QuranNaming
import androidx.appcompat.R as AppCompatR

@Composable
internal fun NotesScreen(state: NotesState, quranNaming: QuranNaming) {
  Scaffold(
    topBar = {
      TopAppBar(
        title = { Text(stringResource(R.string.notes_title)) },
        navigationIcon = {
          IconButton(onClick = { state.eventSink(NotesEvent.Back) }) {
            Icon(
              imageVector = QuranIcons.ArrowBack,
              contentDescription = stringResource(AppCompatR.string.abc_action_bar_up_description),
              modifier = Modifier.autoMirror()
            )
          }
        }
      )
    }
  ) { padding ->
    val notes = state.notes ?: return@Scaffold
    if (notes.isEmpty()) {
      EmptyNotes(Modifier.padding(padding))
    } else {
      LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = padding) {
        itemsIndexed(notes, key = { _, note -> note.id }) { index, note ->
          if (index > 0) HorizontalDivider()
          NoteRow(note, state, quranNaming)
        }
      }
    }
  }
}

@Composable
private fun NoteRow(note: Note, state: NotesState, quranNaming: QuranNaming) {
  val context = LocalContext.current
  val first = note.ranges.firstOrNull()?.start
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clickable { state.eventSink(NotesEvent.OpenNote(note.id)) }
      .padding(horizontal = 20.dp, vertical = 16.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    if (first != null) {
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = quranNaming.noteRangesName(context, note.ranges),
            style = MaterialTheme.typography.bodyMedium,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
          )
          Text(
            text = quranNaming.getPageSubtitle(context, first),
            style = MaterialTheme.typography.bodySmall,
            color = muted
          )
        }
        IconButton(onClick = { state.eventSink(NotesEvent.OpenAyah(first)) }, modifier = Modifier.size(48.dp)) {
          Icon(
            imageVector = QuranIcons.MenuBook,
            contentDescription = stringResource(R.string.notes_go_to_ayah),
            tint = MaterialTheme.colorScheme.primary
          )
        }
      }
      state.arabicText[first]?.let {
        NoteVerse(text = it, maxLines = 1, modifier = Modifier.fillMaxWidth())
      }
    }
    FormattedNoteText(note.body, maxLines = 3)
    Text(
      text = noteRelativeDate(note.updatedAt),
      style = MaterialTheme.typography.bodySmall,
      color = muted
    )
  }
}

@Composable
private fun EmptyNotes(modifier: Modifier) {
  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
  ) {
    Icon(
      imageVector = QuranIcons.Chat,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(28.dp)
    )
    Text(
      text = stringResource(R.string.notes_empty_title),
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      textAlign = TextAlign.Center
    )
    Text(
      text = stringResource(R.string.notes_empty_hint),
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center
    )
  }
}
