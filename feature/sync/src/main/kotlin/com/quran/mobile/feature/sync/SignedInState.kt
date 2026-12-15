package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState

/** Signed in, signed out, or null while the stored session is read or a login is underway. */
internal fun signedInState(auth: AuthState, configured: Boolean, hasPendingLogin: Boolean): Boolean? {
  if (!configured) return false
  return when (auth) {
    is AuthState.Success -> true
    AuthState.Restoring, AuthState.Loading -> null
    AuthState.Idle, is AuthState.Error -> if (hasPendingLogin) null else false
  }
}
