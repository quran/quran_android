package com.quran.labs.androidquran.util

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SyncRecordingSettingsTest {
  @Before
  @After
  fun resetSettings() {
    QuranSettings.setInstance(null)
  }

  @Test fun `existing recording deadlines survive settings recreation and clear on stop`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val prefs = context.getSharedPreferences(
      "com.quran.labs.androidquran.per_installation", Context.MODE_PRIVATE
    )
    val key = "sync_full_logging_until_ms"
    prefs.edit().putLong(key, 1_800_000_000_000L).apply()

    val settings = SettingsImpl(QuranSettings.getInstance(context), "madani")
    assertThat(settings.syncRecordingUntilMillis).isEqualTo(1_800_000_000_000L)
    settings.syncRecordingUntilMillis = 1_800_000_900_000L

    QuranSettings.setInstance(null)
    val restored = SettingsImpl(QuranSettings.getInstance(context), "madani")
    assertThat(restored.syncRecordingUntilMillis).isEqualTo(1_800_000_900_000L)
    restored.syncRecordingUntilMillis = 0L
    assertThat(prefs.contains(key)).isFalse()
    assertThat(restored.syncRecordingUntilMillis).isEqualTo(0L)
  }
}
