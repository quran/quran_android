package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarksSignInCardStateTest {
  @Test fun `the card offers sign in once the stored session is read, and stays up while signing in`() {
    fun state(auth: AuthState) = bookmarksSignInCardState(auth, configured = true, dismissed = false)

    assertEquals(BookmarksSignInCardState.Loading, state(AuthState.Restoring))
    assertEquals(BookmarksSignInCardState.Hidden, state(AuthState.Success(null)))
    assertEquals(BookmarksSignInCardState.SignIn, state(AuthState.Idle))
    assertEquals(BookmarksSignInCardState.SigningIn, state(AuthState.Loading))
    assertEquals(BookmarksSignInCardState.SignIn, state(AuthState.Error(Exception(), "Login failed")))
  }

  @Test fun `a sign-in waiting behind a sign-out holds the card`() {
    assertEquals(
      BookmarksSignInCardState.SigningIn,
      bookmarksSignInCardState(AuthState.Idle, configured = true, dismissed = false, hasPendingLogin = true)
    )
  }

  @Test fun `dismissed and unconfigured cards stay hidden during and after restore`() {
    for (auth in listOf(AuthState.Restoring, AuthState.Idle)) {
      assertEquals(BookmarksSignInCardState.Hidden, bookmarksSignInCardState(auth, configured = true, dismissed = true))
      assertEquals(BookmarksSignInCardState.Hidden, bookmarksSignInCardState(auth, configured = false, dismissed = false))
    }
  }
}
