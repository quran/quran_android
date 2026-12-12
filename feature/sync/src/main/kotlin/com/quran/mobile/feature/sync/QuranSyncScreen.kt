package com.quran.mobile.feature.sync

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.modifier.autoMirror
import com.quran.shared.auth.model.AuthState
import com.quran.shared.auth.model.AuthenticationCancelledException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.quran.mobile.common.ui.core.R as UiCoreR

@Composable
internal fun QuranSyncScreen(
  syncManager: QuranSyncManager,
  onBackPressed: () -> Unit
) {
  val authState by syncManager.authState.collectAsState()
  val scope = rememberCoroutineScope()
  var isActionRunning by remember { mutableStateOf(false) }
  var actionError by remember { mutableStateOf<String?>(null) }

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
        .padding(horizontal = 24.dp, vertical = 20.dp),
      verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
      when (val state = authState) {
        AuthState.Restoring -> SignInLoadingRow()
        // The account screen replaces this once signed in.
        AuthState.Loading, is AuthState.Success -> SignInLoadingRow(label = stringResource(R.string.quran_sync_loading))
        AuthState.Idle, is AuthState.Error -> SignedOutContent(
          isLoading = isActionRunning,
          actionError = if (state is AuthState.Error) state.message.ifBlank { actionError.orEmpty() } else actionError,
          onLogin = {
            if (!isActionRunning) {
              isActionRunning = true
              actionError = null
              scope.launch {
                try {
                  syncManager.login()
                } catch (_: AuthenticationCancelledException) {
                  // Closing the browser returns authState to Idle.
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  actionError = e.message.orEmpty()
                } finally {
                  isActionRunning = false
                }
              }
            }
          }
        )
      }
    }
  }
}

@Composable
private fun SignedOutContent(
  isLoading: Boolean,
  actionError: String?,
  onLogin: () -> Unit
) {
  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = Modifier.fillMaxWidth()
  ) {
    Box(
      modifier = Modifier
        .size(64.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primaryContainer),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = QuranIcons.Sync,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(30.dp)
      )
    }
    Text(
      text = stringResource(R.string.quran_sync_headline),
      style = MaterialTheme.typography.headlineSmall,
      fontWeight = FontWeight.Bold,
      color = MaterialTheme.colorScheme.onSurface,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 20.dp)
    )
    Text(
      text = stringResource(R.string.quran_sync_subtitle),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.padding(top = 8.dp)
    )
    Column(
      verticalArrangement = Arrangement.spacedBy(14.dp),
      modifier = Modifier
        .fillMaxWidth()
        .padding(top = 24.dp, bottom = 28.dp)
    ) {
      SyncBenefitRow(stringResource(R.string.quran_sync_benefit_bookmarks))
      SyncBenefitRow(stringResource(R.string.quran_sync_benefit_collections))
      SyncBenefitRow(stringResource(R.string.quran_sync_benefit_notes))
    }
    Button(
      onClick = onLogin,
      enabled = !isLoading,
      modifier = Modifier.fillMaxWidth()
    ) {
      ButtonContent(
        isLoading = isLoading,
        text = stringResource(R.string.quran_sync_sign_in)
      )
    }
    Text(
      text = stringResource(R.string.quran_sync_continue_caption),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(top = 10.dp)
    )
    ErrorText(actionError)
  }
}

@Composable
private fun SyncBenefitRow(text: String) {
  Row(verticalAlignment = Alignment.CenterVertically) {
    Box(
      modifier = Modifier
        .size(20.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.primary),
      contentAlignment = Alignment.Center
    ) {
      Icon(
        imageVector = QuranIcons.Check,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onPrimary,
        modifier = Modifier.size(11.dp)
      )
    }
    Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.padding(start = 12.dp)
    )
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

@Composable
private fun ButtonContent(isLoading: Boolean, text: String) {
  if (isLoading) {
    CircularProgressIndicator(
      modifier = Modifier.size(18.dp),
      strokeWidth = 2.dp
    )
  } else {
    Text(text = text)
  }
}

@Composable
private fun ErrorText(message: String?) {
  if (message != null) {
    Text(
      text = message.ifBlank { stringResource(R.string.quran_sync_action_error) },
      color = MaterialTheme.colorScheme.error,
      style = MaterialTheme.typography.bodyMedium
    )
  }
}
