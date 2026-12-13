package com.quran.mobile.feature.sync

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quran.shared.auth.model.AuthState
import com.quran.mobile.common.ui.core.R as UiCoreR

enum class BookmarksSignInCardState { Hidden, Loading, SignIn, SigningIn }

internal fun bookmarksSignInCardState(
  auth: AuthState,
  configured: Boolean,
  dismissed: Boolean,
  hasPendingLogin: Boolean = false
): BookmarksSignInCardState {
  if (!configured || dismissed) return BookmarksSignInCardState.Hidden
  return when (auth) {
    AuthState.Restoring -> BookmarksSignInCardState.Loading
    // stays put while the browser is open, so the list keeps its place if sign-in is cancelled
    AuthState.Loading -> BookmarksSignInCardState.SigningIn
    AuthState.Idle, is AuthState.Error ->
      if (hasPendingLogin) BookmarksSignInCardState.SigningIn else BookmarksSignInCardState.SignIn
    is AuthState.Success -> BookmarksSignInCardState.Hidden
  }
}

/** Signed in, signed out, or null while the stored session is read or a login is underway. */
internal fun signedInState(auth: AuthState, configured: Boolean, hasPendingLogin: Boolean): Boolean? {
  if (!configured) return false
  return when (auth) {
    is AuthState.Success -> true
    AuthState.Restoring, AuthState.Loading -> null
    AuthState.Idle, is AuthState.Error -> if (hasPendingLogin) null else false
  }
}

/**
 * Shows progress while the stored session is read, then offers sign-in if the user is signed out.
 *
 * The card is hidden entirely (renders nothing) when sync isn't configured for this build, the
 * user is already signed in, or they previously dismissed it.
 */
@Composable
fun BookmarksSignInCard(
  syncManager: QuranSyncManager,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier
) {
  val state by syncManager.bookmarksSignInCardStateFlow.collectAsState()
  when (state) {
    BookmarksSignInCardState.Hidden -> Unit
    // The pager keeps Bookmarks composed offscreen, so use a loading label that needs no animation.
    BookmarksSignInCardState.Loading -> Text(
      text = stringResource(UiCoreR.string.loading),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = modifier.padding(12.dp)
    )
    BookmarksSignInCardState.SignIn, BookmarksSignInCardState.SigningIn -> QuranIdEntryCard(
      onSignIn = onSignIn,
      signInEnabled = state == BookmarksSignInCardState.SignIn,
      onDismiss = { syncManager.dismissBookmarksSignInCard() },
      modifier = modifier.padding(12.dp)
    )
  }
}
