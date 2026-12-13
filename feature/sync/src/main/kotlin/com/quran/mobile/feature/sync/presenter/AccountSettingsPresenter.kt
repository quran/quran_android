package com.quran.mobile.feature.sync.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import com.quran.mobile.feature.sync.AuthSession
import com.quran.mobile.feature.sync.QuranSyncManager
import com.quran.mobile.feature.sync.state.AccountSettingsEvent
import com.quran.mobile.feature.sync.state.AccountSettingsState
import com.quran.mobile.feature.sync.state.accountProfile
import com.quran.mobile.feature.sync.withSessions
import com.quran.shared.auth.model.AuthState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull

internal class AccountSettingsPresenter(
  private val authState: StateFlow<AuthState>,
  private val hasPendingLogin: StateFlow<Boolean>,
  private val syncActivityPresenter: SyncActivityPresenter,
  private val triggerSync: () -> Unit
) {
  @Inject
  constructor(syncManager: QuranSyncManager) : this(
    syncManager.authState,
    syncManager.hasPendingLogin,
    SyncActivityPresenter(syncManager),
    syncManager::triggerSync
  )

  @Composable
  fun present(observing: Flow<Boolean>): AccountSettingsState {
    // sessions are counted by a collector, so a sign-out while frames are paused still counts
    val auth by remember { authState.withSessions() }
      .collectAsState(initial = remember { AuthSession(authState.value, 0) })
    val loginPending by hasPendingLogin.collectAsState()
    return when (auth.state) {
      AuthState.Restoring -> AccountSettingsState.Loading
      // stays put while the browser is open, so the list keeps its place if sign-in is cancelled
      AuthState.Loading -> AccountSettingsState.SigningIn
      AuthState.Idle, is AuthState.Error ->
        if (loginPending) AccountSettingsState.SigningIn else AccountSettingsState.SignedOut
      is AuthState.Success -> key(auth.session) { presentSignedIn(observing) }
    }
  }

  // The caller owns the session boundary, including disposal when the account changes.
  @Composable
  fun presentSignedIn(observing: Flow<Boolean>): AccountSettingsState.SignedIn {
    // a signed-in state without a user keeps the last known profile
    val profile by remember {
      authState
        .mapNotNull { (it as? AuthState.Success)?.userInfo }
        .map(::accountProfile)
    }.collectAsState(
      initial = remember { accountProfile((authState.value as? AuthState.Success)?.userInfo) }
    )
    val activity = syncActivityPresenter.present(observing)

    val eventSink: (AccountSettingsEvent) -> Unit = { event ->
      when (event) {
        AccountSettingsEvent.SyncNow -> triggerSync()
      }
    }
    return AccountSettingsState.SignedIn(profile, activity, eventSink)
  }
}
