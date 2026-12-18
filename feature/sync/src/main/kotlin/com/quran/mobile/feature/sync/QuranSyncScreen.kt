package com.quran.mobile.feature.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.modifier.autoMirror
import com.quran.shared.auth.model.AuthState
import com.quran.mobile.common.ui.core.R as UiCoreR

@Composable
internal fun QuranSyncScreen(
  syncManager: QuranSyncManager,
  isSigningIn: Boolean,
  signInError: String?,
  onSignIn: () -> Unit,
  onBackPressed: () -> Unit
) {
  val authState by syncManager.authState.collectAsState()

  Scaffold(
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = stringResource(R.string.quran_sync_title),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
          )
        },
        navigationIcon = {
          IconButton(onClick = onBackPressed) {
            Icon(
              imageVector = QuranIcons.ArrowBack,
              contentDescription = "",
              modifier = Modifier.autoMirror()
            )
          }
        }
      )
    }
  ) { paddingValues ->
    Column(
      modifier = Modifier
        .background(MaterialTheme.colorScheme.surface)
        .fillMaxSize()
        .padding(paddingValues)
        .windowInsetsPadding(
          WindowInsets.systemBars
            .union(WindowInsets.displayCutout)
            .only(WindowInsetsSides.Horizontal)
        )
        .navigationBarsPadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 24.dp, vertical = 20.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
      val state = authState
      when {
        state == AuthState.Restoring -> SignInLoadingRow()
        // The account screen replaces this once signed in.
        isSigningIn || state == AuthState.Loading || state is AuthState.Success ->
          SignInLoadingRow(label = stringResource(R.string.quran_sync_loading))
        else -> SignedOutContent(
          error = if (state is AuthState.Error) state.message.ifBlank { signInError.orEmpty() } else signInError,
          onSignIn = onSignIn
        )
      }
    }
  }
}

@Composable
private fun SignedOutContent(error: String?, onSignIn: () -> Unit) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(16.dp),
    modifier = Modifier.fillMaxWidth()
  ) {
    QuranIdEntry(onSignIn = onSignIn, modifier = Modifier.padding(top = 16.dp))
    QuranIdFootnote()
    if (error != null) {
      Text(
        text = error.ifBlank { stringResource(R.string.quran_sync_action_error) },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center
      )
    }
  }
}

@Composable
internal fun SignInLoadingRow(
  modifier: Modifier = Modifier,
  label: String = stringResource(UiCoreR.string.loading)
) {
  Row(
    modifier = modifier,
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp)
  ) {
    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
    Text(
      text = label,
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface
    )
  }
}
