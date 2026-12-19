package com.quran.mobile.feature.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons

@Composable
internal fun SwipeToDeleteNote(
  onDelete: () -> Unit,
  enabled: Boolean = true,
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
        Icon(QuranIcons.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer)
      }
    }
  ) {
    content(Modifier.semantics {
      if (enabled) customActions = listOf(deleteAction)
    })
  }
}
