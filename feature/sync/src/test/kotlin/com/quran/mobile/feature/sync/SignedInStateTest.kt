package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class SignedInStateTest {
  @Test fun `sign-in is unsettled while the session is read or a login is underway`() {
    fun state(auth: AuthState, pending: Boolean = false) =
      signedInState(auth, configured = true, hasPendingLogin = pending)

    assertEquals(null, state(AuthState.Restoring))
    assertEquals(null, state(AuthState.Loading))
    assertEquals(null, state(AuthState.Idle, pending = true))
    assertEquals(null, state(AuthState.Error(Exception(), "Login failed"), pending = true))
    assertEquals(true, state(AuthState.Success(null)))
    assertEquals(true, state(AuthState.Success(null), pending = true))
    assertEquals(false, state(AuthState.Idle))
    assertEquals(false, state(AuthState.Error(Exception(), "Login failed")))
  }

  @Test fun `unconfigured builds are never signed in`() {
    assertEquals(false, signedInState(AuthState.Restoring, configured = false, hasPendingLogin = true))
  }
}
