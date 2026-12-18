package com.quran.mobile.feature.sync

import android.content.SharedPreferences
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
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
 * Collections and notes share two sign-in suggestions, at least a week apart.
 * Signing in, tapping Sign in or swiping away a suggestion stops both.
 */
@SingleIn(AppScope::class)
class SignInReminder internal constructor(
  private val preferences: SharedPreferences,
  private val isEligible: suspend () -> Boolean
) {
  @Inject constructor(syncManager: QuranSyncManager) : this(
    syncManager.syncPreferences,
    { syncManager.isConfigured && syncManager.isSignedIn() == false && !syncManager.hasSignedInBefore }
  )

  fun showAfterCreatingCollection(
    activity: ComponentActivity,
    toastHost: BottomToastHost = BottomToastHost(activity)
  ) {
    activity.lifecycleScope.launch {
      if (canShow(activity) && !toastHost.isShowing) {
        show(activity, toastHost, R.string.quran_sync_reminder_collection_created, suggestSignIn = true)
      }
    }
  }

  /** Always confirm a new note, replacing any current toast even when no suggestion is due. */
  fun showAfterSavingNote(activity: ComponentActivity, toastHost: BottomToastHost) {
    activity.lifecycleScope.launch {
      val suggestSignIn = canShow(activity)
      activity.lifecycle.withStarted {
        show(activity, toastHost, R.string.quran_sync_reminder_note_saved, suggestSignIn)
      }
    }
  }

  private fun show(
    activity: ComponentActivity,
    toastHost: BottomToastHost,
    @StringRes title: Int,
    suggestSignIn: Boolean
  ) {
    if (suggestSignIn) markShown()
    val view = ComposeView(activity)
    val signIn = {
      stop()
      toastHost.dismiss(view)
      activity.startActivity(QuranSyncActivity.signInIntent(activity))
    }
    view.setContent {
      QuranTheme {
        SignInReminderToast(
          title = stringResource(title),
          onSignIn = signIn.takeIf { suggestSignIn },
          onDismiss = {
            if (suggestSignIn) stop()
            toastHost.dismiss(view)
          },
          onTimeout = { toastHost.dismiss(view) }
        )
      }
    }
    toastHost.show(view)
  }

  private suspend fun canShow(activity: ComponentActivity): Boolean =
    isEligible() && activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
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
