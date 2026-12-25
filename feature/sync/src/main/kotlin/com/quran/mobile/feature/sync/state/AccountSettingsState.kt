package com.quran.mobile.feature.sync.state

import androidx.compose.runtime.Immutable

@Immutable
internal sealed interface AccountSettingsState {
  data object Loading : AccountSettingsState
  data object SignedOut : AccountSettingsState
  data object SigningIn : AccountSettingsState

  data class SignedIn(
    val profile: AccountProfile,
    val activity: SyncActivityState,
    val eventSink: (AccountSettingsEvent) -> Unit = {}
  ) : AccountSettingsState
}

internal sealed interface AccountSettingsEvent {
  data object SyncNow : AccountSettingsEvent
}
