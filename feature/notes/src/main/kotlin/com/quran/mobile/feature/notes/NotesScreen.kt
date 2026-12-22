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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.common.search.NoteTextQuery
import com.quran.data.model.note.Note
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.modifier.autoMirror
import com.quran.mobile.feature.notes.presenter.NotesEvent
import com.quran.mobile.feature.notes.presenter.NotesState
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import kotlinx.coroutines.flow.first
import androidx.appcompat.R as AppCompatR

@Composable
internal fun NotesScreen(
  state: NotesState,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider
) {
  var focusSearch by remember { mutableStateOf(false) }
  BackHandler(enabled = state.isSelecting || state.search != null) { state.eventSink(NotesEvent.Back) }
  Scaffold(
    modifier = Modifier.imePadding(),
    snackbarHost = { NotesSnackbar(state) },
    topBar = {
      TopAppBar(
        title = {
          when {
            state.isSelecting -> Text(stringResource(R.string.notes_selected, state.selectedIds.size))
            state.search != null -> NotesSearchField(
              search = state.search,
              focusOnOpen = focusSearch,
              onFocused = { focusSearch = false },
              onClear = { state.eventSink(NotesEvent.ClearSearch) }
            )
            else -> Text(stringResource(R.string.notes_title))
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
          } else if (state.search == null && !state.notes.isNullOrEmpty()) {
            IconButton(onClick = {
              focusSearch = true
              state.eventSink(NotesEvent.Search)
            }) {
              Icon(QuranIcons.Search, stringResource(AppCompatR.string.abc_searchview_description_search))
            }
            NotesMenu { state.eventSink(NotesEvent.ShareAll) }
          }
        }
      )
    }
  ) { padding ->
    val notes = state.notes ?: return@Scaffold
    if (notes.isEmpty()) {
      EmptyNotes(Modifier.padding(padding), state.query.takeIf { state.noMatches })
    } else {
      val query = remember(state.query) { state.query.takeIf { it.isNotEmpty() }?.let(::NoteTextQuery) }
      LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = rememberNotesListState(notes, query = state.query),
        contentPadding = padding
      ) {
        itemsIndexed(notes, key = { _, note -> note.id }) { index, note ->
          SwipeToDeleteNote(
            enabled = !state.isSelecting,
            onDelete = { state.eventSink(NotesEvent.DeleteNote(note.id)) }
          ) { modifier ->
            NoteRow(note, state, query, quranNaming, typefaceProvider, modifier)
          }
          if (index < notes.lastIndex) HorizontalDivider()
        }
      }
    }
  }
}

@Composable
private fun NotesSearchField(
  search: TextFieldState,
  focusOnOpen: Boolean,
  onFocused: () -> Unit,
  onClear: () -> Unit
) {
  val focus = remember { FocusRequester() }
  val keyboard = LocalSoftwareKeyboardController.current
  val window = LocalWindowInfo.current
  LaunchedEffect(focusOnOpen) {
    if (focusOnOpen) {
      snapshotFlow { window.isWindowFocused }.first { it }
      focus.requestFocus()
      keyboard?.show()
      onFocused()
    }
  }
  val style = MaterialTheme.typography.bodyLarge.copy(
    color = MaterialTheme.colorScheme.onSurface,
    textDirection = TextDirection.Content
  )
  Row(verticalAlignment = Alignment.CenterVertically) {
    BasicTextField(
      state = search,
      modifier = Modifier.weight(1f).heightIn(min = 48.dp).focusRequester(focus),
      lineLimits = TextFieldLineLimits.SingleLine,
      keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
      onKeyboardAction = { keyboard?.hide() },
      textStyle = style,
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      decorator = { field ->
        Box(contentAlignment = Alignment.CenterStart) {
          if (search.text.isEmpty()) {
            Text(
              text = stringResource(R.string.notes_search_placeholder),
              style = style,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis
            )
          }
          // Otherwise the field is only ten letters wide, which misplaces right-to-left text.
          Box(modifier = Modifier.fillMaxWidth(), propagateMinConstraints = true) { field() }
        }
      }
    )
    if (search.text.isNotEmpty()) {
      IconButton(onClick = {
        onClear()
        focus.requestFocus()
        keyboard?.show()
      }) {
        Icon(QuranIcons.Close, stringResource(AppCompatR.string.abc_searchview_description_clear))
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
  query: NoteTextQuery?,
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
      state.arabicText[note.ranges]?.let {
        NoteVerse(text = it, typefaceProvider = typefaceProvider, maxLines = 2, modifier = Modifier.fillMaxWidth())
      }
    }
    FormattedNoteText(note.body, maxLines = 3, query = query)
    Text(
      text = noteRelativeDate(note.updatedAt),
      style = MaterialTheme.typography.bodySmall,
      color = colors.onSurfaceVariant
    )
  }
}

@Composable
private fun EmptyNotes(modifier: Modifier, query: String?) {
  Column(
    modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)
  ) {
    Icon(
      imageVector = if (query == null) QuranIcons.Chat else QuranIcons.Search,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(28.dp)
    )
    Text(
      text = if (query == null) {
        stringResource(R.string.notes_empty_title)
      } else {
        stringResource(R.string.notes_search_empty_title, "\u2068$query\u2069")
      },
      style = MaterialTheme.typography.titleMedium,
      fontWeight = FontWeight.Bold,
      maxLines = 3,
      overflow = TextOverflow.Ellipsis,
      textAlign = TextAlign.Center
    )
    Text(
      text = stringResource(if (query == null) R.string.notes_empty_hint else R.string.notes_search_empty_hint),
      style = MaterialTheme.typography.bodyMedium,
      textAlign = TextAlign.Center
    )
  }
}
