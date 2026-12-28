package com.quran.mobile.feature.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.data.model.note.Note
import com.quran.labs.androidquran.common.ui.core.QuranIcons

@Composable
internal fun rememberNotesListState(notes: List<Note>, headerCount: Int = 0, query: String = ""): LazyListState {
  val state = rememberLazyListState()
  val seenIds = remember(query) { mutableSetOf<String>() }
  var previousQuery by remember { mutableStateOf(query) }
  var previous by remember { mutableStateOf(notes) }
  SideEffect(notes, query) {
    fun restored(id: String?) = id != null && id in seenIds && previous.none { it.id == id }

    val index = state.firstVisibleItemIndex
    val noteIndex = index - headerCount
    val oldId = previous.getOrNull(noteIndex)?.id
    val newId = notes.getOrNull(noteIndex)?.id
    // Keyed scrolling can hide a restored row or pass a deleted row's offset to its successor.
    if (query != previousQuery) {
      state.requestScrollToItem(0)
      previousQuery = query
    } else if (!state.canScrollForward && restored(notes.lastOrNull()?.id)) {
      state.requestScrollToItem(headerCount + notes.lastIndex)
    } else if (oldId != null && oldId != newId) {
      val atTop = index == 0 && state.firstVisibleItemScrollOffset == 0
      if (atTop || restored(newId) || notes.none { it.id == oldId }) state.requestScrollToItem(index)
    }
    notes.mapTo(seenIds) { it.id }
    previous = notes
  }
  return state
}

@Composable
internal fun SwipeToDeleteNote(
  onDelete: () -> Unit,
  enabled: Boolean = true,
  otherActions: List<CustomAccessibilityAction> = emptyList(),
  content: @Composable (Modifier) -> Unit
) {
  // LazyColumn would restore a saveable swipe in the dismissed position on Undo.
  val state = remember {
    SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled) { width -> width / 2 }
  }
  val currentOnDelete by rememberUpdatedState(onDelete)
  val deleteAction = CustomAccessibilityAction(stringResource(R.string.notes_delete)) {
    currentOnDelete()
    true
  }
  SwipeToDismissBox(
    state = state,
    enableDismissFromStartToEnd = false,
    // Still consume horizontal drags so they don't toggle selection as taps.
    enableDismissFromEndToStart = enabled,
    onDismiss = remember { { _ -> currentOnDelete() } },
    backgroundContent = {
      Box(
        modifier = Modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.errorContainer)
          .padding(end = 20.dp),
        contentAlignment = Alignment.CenterEnd
      ) {
        Icon(QuranIcons.Close, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
      }
    }
  ) {
    content(Modifier.semantics {
      if (enabled) customActions = otherActions + deleteAction
    })
  }
}
