package com.quran.labs.androidquran.util

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SyncRecording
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

  @Test fun `disk recording requires fresh consent and keeps stopped metadata until deletion`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    val prefs = context.getSharedPreferences(
      "com.quran.labs.androidquran.per_installation", Context.MODE_PRIVATE
    )
    val key = "sync_full_logging_until_ms"
    prefs.edit().putLong(key, 1_800_000_000_000L).apply()

    val settings = SettingsImpl(QuranSettings.getInstance(context), "madani")
    assertThat(settings.syncRecording).isNull()
    val recording = SyncRecording("recording", "owner", 1_800_000_000_000L)
    settings.syncRecording = recording
    assertThat(prefs.contains(key)).isFalse()

    QuranSettings.setInstance(null)
    val restored = SettingsImpl(QuranSettings.getInstance(context), "madani")
    assertThat(restored.syncRecording).isEqualTo(recording)
    restored.syncRecording = recording.copy(stopped = true)
    assertThat(settings.syncRecording).isEqualTo(recording.copy(stopped = true))
    restored.syncRecording = null
    assertThat(settings.syncRecording).isNull()
    assertThat(prefs.all.keys.filter { it.startsWith("sync_recording_") }).isEmpty()
  }
}
