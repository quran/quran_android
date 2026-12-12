package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn

internal data class AuthSession(val state: AuthState, val session: Int)

// Track sign-ins even between Activities. Keep the generation across process recreation so
// saved UI state can be matched to the same login without storing a user ID.
internal fun StateFlow<AuthState>.trackSignedInSession(
  scope: CoroutineScope,
  initialSession: Int,
  saveSession: (Int) -> Unit
): StateFlow<Int?> = withSessions(initialSession)
  .map { auth -> auth.session.takeIf { auth.state is AuthState.Success } }
  .distinctUntilChanged()
  .onEach { session -> if (session != null && session != initialSession) saveSession(session) }
  .stateIn(scope, SharingStarted.Eagerly, null)

// Restoring a stored login and receiving its profile later both belong to the same session.
// A fresh sign-in (even for the same account) or a direct account switch starts a new one.
internal fun Flow<AuthState>.withSessions(initialSession: Int = 0): Flow<AuthSession> = flow {
  var session = initialSession
  var wasSignedIn: Boolean? = null
  var userId: String? = null
  collect { state ->
    val isSignedIn = state is AuthState.Success
    val id = (state as? AuthState.Success)?.userInfo?.id
    if ((isSignedIn && wasSignedIn == false) || (id != null && userId != null && id != userId)) {
      session++
    }
    if (state != AuthState.Restoring) wasSignedIn = isSignedIn
    if (!isSignedIn || id != null) userId = id
    emit(AuthSession(state, session))
  }
}
