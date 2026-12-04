package com.quran.labs.androidquran.util

import android.app.NotificationManager
import android.content.Context
import android.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class FocusModeManagerTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val notificationManager =
    context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  private lateinit var quranSettings: QuranSettings
  private lateinit var focusModeManager: FocusModeManager

  @Before
  fun setUp() {
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(context)
    focusModeManager = FocusModeManager(context, quranSettings)
    shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_ALL)
  }

  @Test
  fun `does nothing when focus mode is off`() {
    focusModeManager.startReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  @Test
  fun `turns on dnd when the reader opens`() {
    enableFocusMode()

    focusModeManager.startReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALARMS)
    assertThat(quranSettings.wasDndSetByFocusMode()).isTrue()
  }

  @Test
  fun `leaves dnd alone when the user already turned it on`() {
    enableFocusMode()
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)

    focusModeManager.startReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_NONE)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  @Test
  fun `turns dnd off again when the reader closes`() {
    enableFocusMode()
    focusModeManager.startReadingSession()

    focusModeManager.stopReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  @Test
  fun `keeps a filter the user changes mid session`() {
    enableFocusMode()
    focusModeManager.startReadingSession()
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)

    focusModeManager.stopReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_NONE)
  }

  @Test
  @Config(sdk = [35])
  fun `clears our own rule when another rule changed the filter`() {
    enableFocusMode()
    focusModeManager.startReadingSession()
    notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY)

    focusModeManager.stopReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  @Test
  fun `retries on the next session when access is revoked mid session`() {
    enableFocusMode()
    focusModeManager.startReadingSession()
    shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)

    focusModeManager.stopReadingSession()
    assertThat(quranSettings.wasDndSetByFocusMode()).isTrue()

    shadowOf(notificationManager).setNotificationPolicyAccessGranted(true)
    focusModeManager.stopReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  @Test
  fun `does nothing without dnd access`() {
    enableFocusMode()
    shadowOf(notificationManager).setNotificationPolicyAccessGranted(false)

    focusModeManager.startReadingSession()

    assertThat(notificationManager.currentInterruptionFilter)
      .isEqualTo(NotificationManager.INTERRUPTION_FILTER_ALL)
    assertThat(quranSettings.wasDndSetByFocusMode()).isFalse()
  }

  private fun enableFocusMode() {
    PreferenceManager.getDefaultSharedPreferences(context)
      .edit()
      .putBoolean(Constants.PREF_FOCUS_MODE, true)
      .commit()
  }
}
