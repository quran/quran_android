package com.quran.mobile.feature.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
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
import com.quran.page.common.data.UthmaniTypefaceProvider
import androidx.appcompat.R as AppCompatR

@Composable
internal fun NotesScreen(
  state: NotesState,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider
) {
  BackHandler(enabled = state.isSelecting) { state.eventSink(NotesEvent.Back) }
  Scaffold(
    snackbarHost = { NotesSnackbar(state) },
    topBar = {
      TopAppBar(
        title = {
          if (state.isSelecting) {
            Text(stringResource(R.string.notes_selected, state.selectedIds.size))
          } else {
            Text(stringResource(R.string.notes_title))
          }
        },
        navigationIcon = {
          IconButton(onClick = { state.eventSink(NotesEvent.Back) }) {
            if (state.isSelecting) {
              Icon(QuranIcons.Close, stringResource(R.string.notes_close))
            } else {
              Icon(
                imageVector = QuranIcons.ArrowBack,
                contentDescription = stringResource(AppCompatR.string.abc_action_bar_up_description),
                modifier = Modifier.autoMirror()
              )
            }
          }
        },
        actions = {
          if (state.isSelecting) {
            IconButton(onClick = { state.eventSink(NotesEvent.ShareSelected) }) {
              Icon(QuranIcons.Share, stringResource(R.string.notes_share))
            }
            IconButton(onClick = { state.eventSink(NotesEvent.Delete) }) {
              Icon(QuranIcons.Delete, stringResource(R.string.notes_delete))
            }
          } else if (!state.notes.isNullOrEmpty()) {
            NotesMenu { state.eventSink(NotesEvent.ShareAll) }
          }
        }
      )
    }
  ) { padding ->
    val notes = state.notes ?: return@Scaffold
    if (notes.isEmpty()) {
      EmptyNotes(Modifier.padding(padding))
    } else {
      val listState = rememberLazyListState()
      // Keyed rows hold their place, so a note that returns to the top would stay out of sight above them.
      SideEffect(notes.first().id) {
        if (listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0) {
          listState.requestScrollToItem(0)
        }
      }
      LazyColumn(modifier = Modifier.fillMaxSize(), state = listState, contentPadding = padding) {
        itemsIndexed(notes, key = { _, note -> note.id }) { index, note ->
          if (index > 0) HorizontalDivider()
          SwipeToDeleteNote(
            enabled = !state.isSelecting,
            onDelete = { state.eventSink(NotesEvent.DeleteNote(note.id)) }
          ) { modifier ->
            NoteRow(note, state, quranNaming, typefaceProvider, modifier)
          }
        }
      }
    }
  }
}

@Composable
private fun NotesMenu(onShareAll: () -> Unit) {
  var expanded by remember { mutableStateOf(false) }
  Box {
    IconButton(onClick = { expanded = true }) {
      Icon(
        painterResource(AppCompatR.drawable.abc_ic_menu_overflow_material),
        stringResource(AppCompatR.string.abc_action_menu_overflow_description)
      )
    }
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
      DropdownMenuItem(
        text = { Text(stringResource(R.string.notes_share_all)) },
        onClick = {
          expanded = false
          onShareAll()
        }
      )
    }
  }
}

@Composable
private fun NotesSnackbar(state: NotesState) {
  val host = remember { SnackbarHostState() }
  SnackbarHost(host)
  val count = state.pendingCount
  if (count > 0) {
    val message = pluralStringResource(R.plurals.notes_deleted, count, count)
    val undo = stringResource(R.string.notes_undo)
    LaunchedEffect(count) {
      val result = host.showSnackbar(message, undo, duration = SnackbarDuration.Indefinite)
      if (result == SnackbarResult.ActionPerformed) state.eventSink(NotesEvent.Undo)
    }
  } else if (state.deleteFailed || state.shareFailed) {
    val message = stringResource(if (state.deleteFailed) R.string.notes_delete_failed else R.string.notes_share_failed)
    LaunchedEffect(message) {
      host.showSnackbar(message)
      state.eventSink(NotesEvent.DismissError)
    }
  }
}

@Composable
private fun NoteRow(
  note: Note,
  state: NotesState,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider,
  modifier: Modifier
) {
  val context = LocalContext.current
  val first = note.ranges.firstOrNull()?.start
  val colors = MaterialTheme.colorScheme
  val isSelected = note.id in state.selectedIds
  Column(
    modifier = modifier
      .fillMaxWidth()
      .background(if (isSelected) colors.secondaryContainer else colors.background)
      .combinedClickable(
        onClick = { state.eventSink(NotesEvent.Tap(note.id)) },
        onLongClick = { state.eventSink(NotesEvent.LongPress(note.id)) }
      )
      .semantics { if (state.isSelecting) selected = isSelected }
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
            color = colors.onSurfaceVariant
          )
        }
        if (state.isSelecting) {
          Spacer(Modifier.size(48.dp))
        } else {
          IconButton(onClick = { state.eventSink(NotesEvent.OpenAyah(first)) }, modifier = Modifier.size(48.dp)) {
            Icon(
              imageVector = QuranIcons.MenuBook,
              contentDescription = stringResource(R.string.notes_go_to_ayah),
              tint = colors.primary
            )
          }
        }
      }
      state.arabicText[first]?.let {
        NoteVerse(text = it, typefaceProvider = typefaceProvider, maxLines = 1, modifier = Modifier.fillMaxWidth())
      }
    }
    FormattedNoteText(note.body, maxLines = 3)
    Text(
      text = noteRelativeDate(note.updatedAt),
      style = MaterialTheme.typography.bodySmall,
      color = colors.onSurfaceVariant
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
