package com.quran.mobile.feature.sync

import android.content.Context
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import com.quran.labs.androidquran.common.ui.core.BottomToastHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class SignInReminderTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val host by lazy { BottomToastHost(compose.activity) }
  private var eligible = true
  private val reminder by lazy {
    SignInReminder(compose.activity.getSharedPreferences("sync", Context.MODE_PRIVATE)) { eligible }
  }
  private val now = Instant.parse("2026-12-15T12:00:00Z")

  @Test fun `the reminder shows twice at most, a week apart`() {
    assertEquals(true, canShowSignInReminder(timesShown = 0, lastShown = Instant.fromEpochMilliseconds(0), now))
    assertEquals(false, canShowSignInReminder(timesShown = 1, lastShown = now - 7.days + 1.seconds, now))
    assertEquals(true, canShowSignInReminder(timesShown = 1, lastShown = now - 7.days, now))
    assertEquals(false, canShowSignInReminder(timesShown = 2, lastShown = now - 365.days, now))
  }

  @Test fun `swiping a plain confirmation leaves the next suggestion available`() {
    compose.setContent {}
    eligible = false
    compose.runOnUiThread { reminder.showAfterSavingNote(compose.activity, host) }
    assertPlainConfirmation()
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performTouchInput { swipeLeft() }
    compose.runOnIdle { assertFalse(host.isShowing) }

    eligible = true
    compose.runOnUiThread { reminder.showAfterCreatingCollection(compose.activity, host) }
    compose.onNodeWithText("Collection created").assertIsDisplayed()
    compose.onNodeWithText("Sign in").assertIsDisplayed()

    compose.runOnUiThread { reminder.showAfterSavingNote(compose.activity, host) }
    compose.onNodeWithText("Collection created").assertDoesNotExist()
    assertPlainConfirmation()
    compose.mainClock.advanceTimeBy(2_500)
    compose.runOnIdle { assertFalse(host.isShowing) }
  }

  @Test fun `a note replaces another toast and its suggestion counts for collections too`() {
    compose.setContent {}
    compose.runOnUiThread {
      host.show(View(compose.activity))
      reminder.showAfterCreatingCollection(compose.activity, host)
      reminder.showAfterSavingNote(compose.activity, host)
    }
    compose.onNodeWithText("Note saved").assertIsDisplayed()
    compose.onNodeWithText("Sign in to see it on Quran.com and all your devices.").assertIsDisplayed()
    compose.onNodeWithText("Sign in").assertIsDisplayed()
    compose.mainClock.advanceTimeBy(3_000)
    compose.onNodeWithText("Note saved").assertIsDisplayed()
    compose.mainClock.advanceTimeBy(3_500)
    compose.runOnIdle {
      assertFalse(host.isShowing)
      reminder.showAfterCreatingCollection(compose.activity, host)
    }
    compose.runOnIdle { assertFalse(host.isShowing) }
  }

  @Test fun `swiping a suggestion away stops them for good`() {
    compose.setContent {}
    compose.runOnUiThread { reminder.showAfterSavingNote(compose.activity, host) }
    compose.onNodeWithText("Sign in").assertIsDisplayed()
    compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss)).performTouchInput { swipeLeft() }
    compose.runOnIdle {
      assertFalse(host.isShowing)
      compose.activity.getSharedPreferences("sync", Context.MODE_PRIVATE)
        .edit().putLong("sign_in_reminder_last_shown", 0).commit()
      reminder.showAfterCreatingCollection(compose.activity, host)
    }
    compose.runOnIdle { assertFalse(host.isShowing) }
  }

  private fun assertPlainConfirmation() {
    compose.onNodeWithText("Note saved").assertIsDisplayed()
    compose.onNodeWithText("Sign in to see it on Quran.com and all your devices.").assertDoesNotExist()
    compose.onNodeWithText("Sign in").assertDoesNotExist()
  }
}
