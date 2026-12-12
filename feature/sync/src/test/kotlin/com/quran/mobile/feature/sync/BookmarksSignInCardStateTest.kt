package com.quran.mobile.feature.sync

import com.quran.shared.auth.model.AuthState
import org.junit.Assert.assertEquals
import org.junit.Test

class BookmarksSignInCardStateTest {
  @Test fun `the card only offers sign in once authentication settles`() {
    fun state(auth: AuthState) = bookmarksSignInCardState(auth, configured = true, dismissed = false)

    assertEquals(BookmarksSignInCardState.Loading, state(AuthState.Restoring))
    assertEquals(BookmarksSignInCardState.Hidden, state(AuthState.Success(null)))
    assertEquals(BookmarksSignInCardState.SignIn, state(AuthState.Idle))
    assertEquals(BookmarksSignInCardState.Loading, state(AuthState.Loading))
    assertEquals(BookmarksSignInCardState.SignIn, state(AuthState.Error(Exception(), "Login failed")))
  }

  @Test fun `dismissed and unconfigured cards stay hidden during and after restore`() {
    for (auth in listOf(AuthState.Restoring, AuthState.Idle)) {
      assertEquals(BookmarksSignInCardState.Hidden, bookmarksSignInCardState(auth, configured = true, dismissed = true))
      assertEquals(BookmarksSignInCardState.Hidden, bookmarksSignInCardState(auth, configured = false, dismissed = false))
    }
  }
}
