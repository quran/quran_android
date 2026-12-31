package com.quran.mobile.feature.sync

import android.content.Context
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import com.quran.labs.androidquran.common.ui.core.BottomToastHost
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt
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
    compose.onNodeWithText(compose.activity.getString(R.string.quran_sync_reminder_subtitle)).assertIsDisplayed()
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

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "en-w840dp-h700dp")
  fun `on a wide screen a toast fades as it is swiped and recovers if let go`() {
    val (still, swiped, released) = colorsDuringSwipe()
    assertNotEquals(still, swiped)
    assertEquals(still, released)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "en-w400dp-h800dp")
  fun `on a phone a toast stays solid as it is swiped`() {
    val (still, swiped, released) = colorsDuringSwipe()
    assertEquals(still, swiped)
    assertEquals(still, released)
  }

  /** The toast's background before a swipe, partway through one, and after moving back and letting go. */
  private fun colorsDuringSwipe(): List<Int> {
    compose.setContent {}
    eligible = false
    compose.runOnUiThread { reminder.showAfterSavingNote(compose.activity, host) }
    val toast = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
    val still = toastColor()
    toast.performTouchInput {
      down(center)
      moveBy(Offset(width / 3f, 0f))
    }
    val swiped = toastColor()
    toast.performTouchInput {
      moveBy(Offset(-width / 3f, 0f))
      // hold still, or the speed alone would dismiss it
      repeat(5) { move(delayMillis = 100) }
      up()
    }
    return listOf(still, swiped, toastColor())
  }

  private fun toastColor(): Int {
    val corner = compose.onNodeWithText("Note saved").fetchSemanticsNode().boundsInWindow.topLeft
    return compose.runOnIdle {
      val window = compose.activity.window.decorView
      val bitmap = createBitmap(window.width, window.height)
      window.draw(Canvas(bitmap))
      bitmap[corner.x.roundToInt(), corner.y.roundToInt()]
    }
  }

  private fun assertPlainConfirmation() {
    compose.onNodeWithText("Note saved").assertIsDisplayed()
    compose.onNodeWithText(compose.activity.getString(R.string.quran_sync_reminder_subtitle)).assertDoesNotExist()
    compose.onNodeWithText("Sign in").assertDoesNotExist()
  }
}
