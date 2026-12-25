package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal data class AuthSession(val state: AuthState, val session: Int) {
  val signedInSession get() = session.takeIf { state is AuthState.Success }
}

/**
 * Orders Android reading-session saves and logout. The SDK protects the mutation itself,
 * but a save can also suspend while looking up the session ID before that mutation.
 */
class ReadingSessionWrites(val accountGeneration: StateFlow<Int>) {
  private val mutex = Mutex()

  /** Check the visit's account after waiting for earlier writes or a reset to finish. */
  suspend fun <T> serialized(block: suspend (Int) -> T): T =
    mutex.withLock { block(accountGeneration.value) }
}

// Track sign-ins even between Activities. Keep the generation across process recreation so
// saved UI state can be matched to the same login without storing a user ID.
internal fun StateFlow<AuthState>.trackSignedInSession(
  scope: CoroutineScope,
  initialSession: Int,
  onSession: (AuthSession) -> Unit = {},
  saveSession: (Int) -> Unit
): StateFlow<Int?> = signedInSessions(initialSession, onSession)
  .onEach { session -> if (session != null && session != initialSession) saveSession(session) }
  .stateIn(scope, SharingStarted.Eagerly, null)

// The first resolved account owns work started during restoration. Count subsequent transitions
// in both directions so a guest visit cannot reappear after a sign-in followed by a logout.
internal fun StateFlow<AuthState>.trackAccountChanges(scope: CoroutineScope): StateFlow<Int> =
  signedInSessions(initialSession = 0)
    .drop(1)
    .runningFold(0) { generation, _ -> generation + 1 }
    .stateIn(scope, SharingStarted.Eagerly, 0)

// Notify before publishing to the UI, including when a restored session gets its user ID later.
private fun Flow<AuthState>.signedInSessions(
  initialSession: Int,
  onSession: (AuthSession) -> Unit = {}
): Flow<Int?> = filter { it != AuthState.Restoring }
  .withSessions(initialSession)
  .onEach(onSession)
  .map { it.signedInSession }
  .distinctUntilChanged()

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
