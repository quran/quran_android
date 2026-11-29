package com.quran.labs.androidquran.util

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import timber.log.Timber

/** Turns on Do Not Disturb for the length of a reading session, when the user opted in. */
@SingleIn(AppScope::class)
class FocusModeManager @Inject constructor(
  @ApplicationContext private val context: Context,
  private val quranSettings: QuranSettings,
) {
  private val notificationManager: NotificationManager
    get() = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  fun isDndAccessGranted(): Boolean = notificationManager.isNotificationPolicyAccessGranted

  fun startReadingSession() {
    if (!quranSettings.isFocusModeEnabled || !isDndAccessGranted()) return
    if (quranSettings.wasDndSetByFocusMode()) return
    val manager = notificationManager
    // dnd the user turned on, or a schedule turned on, is not ours to change
    if (manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return
    try {
      manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALARMS)
      quranSettings.setDndSetByFocusMode(true)
    } catch (e: SecurityException) {
      Timber.w(e, "unable to enable focus mode")
    }
  }

  fun stopReadingSession() {
    if (!quranSettings.wasDndSetByFocusMode()) return
    // keep the flag when nothing can be done, so the next launch tries again
    if (!isDndAccessGranted()) return
    val manager = notificationManager
    // from android 15 this only drops our own zen rule. before that the filter is global,
    // so only clear it while it is still alarms - anything else is the user's choice.
    val filterIsOurs = Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM ||
      manager.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALARMS
    if (filterIsOurs) {
      try {
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
      } catch (e: SecurityException) {
        Timber.w(e, "unable to restore interruption filter")
        return
      }
    }
    quranSettings.setDndSetByFocusMode(false)
  }
}
