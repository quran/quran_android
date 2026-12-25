package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import com.quran.shared.auth.model.UserInfo
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthSessionTest {
  private val auth = MutableStateFlow<AuthState>(AuthState.Restoring)
  private val user = UserInfo(id = "1")

  @Test fun `a visit during restoration belongs to the restored account until it changes`() = runTest {
    val generation = auth.trackAccountChanges(backgroundScope)
    runCurrent()
    val visit = generation.value
    auth.value = AuthState.Success(null)
    runCurrent()
    assertEquals(visit, generation.value)
    auth.value = AuthState.Success(user)
    runCurrent()
    assertEquals(visit, generation.value)

    auth.value = AuthState.Success(UserInfo(id = "2"))
    runCurrent()
    val switched = generation.value
    assertNotEquals(visit, switched)
    auth.value = AuthState.Idle
    runCurrent()
    assertNotEquals(switched, generation.value)
    assertNotEquals(visit, generation.value)
  }

  @Test fun `restoring as a guest keeps a visit but signing in then out invalidates it`() = runTest {
    val generation = auth.trackAccountChanges(backgroundScope)
    runCurrent()
    val guest = generation.value
    auth.value = AuthState.Idle
    runCurrent()
    assertEquals(guest, generation.value)
    auth.value = AuthState.Success(user)
    runCurrent()
    val signedIn = generation.value
    assertNotEquals(guest, signedIn)
    auth.value = AuthState.Idle
    runCurrent()
    assertNotEquals(guest, generation.value)
    assertNotEquals(signedIn, generation.value)
  }

  @Test fun `restoring a login and loading its profile keep the saved Review session`() = runTest {
    val sessions = auth.trackSignedInSession(backgroundScope, 7) { error("Unexpected session change") }
    runCurrent()
    assertNull(sessions.value)
    auth.value = AuthState.Success(null)
    runCurrent()
    val reviewSession = sessions.value
    assertEquals(7, reviewSession)

    auth.value = AuthState.Success(user)
    runCurrent()
    assertEquals(reviewSession, sessions.value)
    auth.value = AuthState.Success(user.copy(name = "Updated"))
    runCurrent()
    assertEquals(reviewSession, sessions.value)
  }

  @Test fun `same-account sign-in between Activities invalidates Review and survives process restoration`() = runTest {
    var saved = 4
    auth.value = AuthState.Success(user)
    val sessions = auth.trackSignedInSession(backgroundScope, saved) { saved = it }
    runCurrent()
    val reviewSession = sessions.value

    // No Activity collects sessions during logout or the next login.
    auth.value = AuthState.Idle
    runCurrent()
    assertNull(sessions.value)
    auth.value = AuthState.Success(user)
    runCurrent()
    assertNotEquals(reviewSession, sessions.value)
    assertEquals(sessions.value, saved)

    val restored = MutableStateFlow<AuthState>(AuthState.Restoring)
    val afterRestart = restored.trackSignedInSession(backgroundScope, saved) { error("Unexpected session change") }
    runCurrent()
    restored.value = AuthState.Success(user)
    runCurrent()
    assertEquals(sessions.value, afterRestart.value)
  }

  @Test fun `a direct switch starts a new session even after a missing profile`() = runTest {
    auth.value = AuthState.Success(user)
    val sessions = auth.trackSignedInSession(backgroundScope, 3) {}
    runCurrent()
    auth.value = AuthState.Success(null)
    runCurrent()
    assertEquals(3, sessions.value)
    auth.value = AuthState.Success(UserInfo(id = "2"))
    runCurrent()
    assertEquals(4, sessions.value)
  }
}
