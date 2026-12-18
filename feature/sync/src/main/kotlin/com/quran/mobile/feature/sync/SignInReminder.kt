package com.quran.mobile.feature.sync

import androidx.activity.ComponentActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.common.ui.core.BottomToastHost
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

private const val MaxTimesShown = 2
private val MinTimeBetween = 7.days

internal fun canShowSignInReminder(timesShown: Int, lastShown: Instant, now: Instant): Boolean =
  timesShown == 0 || (timesShown < MaxTimesShown && now - lastShown >= MinTimeBetween)

/**
 * Suggests signing in after a signed-out user creates a collection: twice at most, a week apart,
 * and never again once they sign in, tap Sign in, or swipe it away.
 */
@SingleIn(AppScope::class)
@Inject
class SignInReminder(private val syncManager: QuranSyncManager) {
  private val preferences = syncManager.syncPreferences

  fun showAfterCreatingCollection(
    activity: ComponentActivity,
    toastHost: BottomToastHost = BottomToastHost(activity)
  ) {
    activity.lifecycleScope.launch {
      if (syncManager.isSignedIn() == false && canShow() &&
        !toastHost.isShowing && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
      ) {
        markShown()
        show(activity, toastHost)
      }
    }
  }

  private fun show(activity: ComponentActivity, toastHost: BottomToastHost) {
    val view = ComposeView(activity)
    view.setContent {
      QuranTheme {
        SignInReminderToast(
          onSignIn = {
            stop()
            toastHost.dismiss(view)
            activity.startActivity(QuranSyncActivity.signInIntent(activity))
          },
          onDismiss = {
            stop()
            toastHost.dismiss(view)
          },
          onTimeout = { toastHost.dismiss(view) }
        )
      }
    }
    toastHost.show(view)
  }

  private fun canShow(): Boolean = syncManager.isConfigured && !syncManager.hasSignedInBefore &&
    canShowSignInReminder(
      timesShown = preferences.getInt(KEY_TIMES_SHOWN, 0),
      lastShown = Instant.fromEpochMilliseconds(preferences.getLong(KEY_LAST_SHOWN, 0)),
      now = Clock.System.now()
    )

  private fun markShown() = preferences.edit {
    putInt(KEY_TIMES_SHOWN, preferences.getInt(KEY_TIMES_SHOWN, 0) + 1)
    putLong(KEY_LAST_SHOWN, Clock.System.now().toEpochMilliseconds())
  }

  private fun stop() = preferences.edit { putInt(KEY_TIMES_SHOWN, MaxTimesShown) }

  private companion object {
    const val KEY_TIMES_SHOWN = "sign_in_reminder_times_shown"
    const val KEY_LAST_SHOWN = "sign_in_reminder_last_shown"
  }
}
