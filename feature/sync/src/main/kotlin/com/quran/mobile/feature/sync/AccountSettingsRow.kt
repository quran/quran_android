package com.quran.mobile.feature.sync

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.quran.mobile.feature.sync.state.AccountSettingsEvent
import com.quran.mobile.feature.sync.state.AccountSettingsState

@Composable
internal fun AccountSettingsRow(
  state: AccountSettingsState,
  onOpenAccount: () -> Unit,
  onSignIn: () -> Unit,
  modifier: Modifier = Modifier
) {
  when (state) {
    AccountSettingsState.Loading -> SignInLoadingRow(modifier = modifier.padding(12.dp))
    AccountSettingsState.SignedOut, AccountSettingsState.SigningIn -> QuranIdEntryCard(
      onSignIn = onSignIn,
      signInEnabled = state == AccountSettingsState.SignedOut,
      modifier = modifier
    )
    is AccountSettingsState.SignedIn -> SyncAccountCard(
      profile = state.profile,
      summary = cardSyncStatusSummary(
        activity = state.activity,
        now = rememberNow(lastSynced = state.activity.lastSynced)
      ),
      onOpenAccount = onOpenAccount,
      onSyncNow = { state.eventSink(AccountSettingsEvent.SyncNow) },
      modifier = modifier
    )
  }
}
