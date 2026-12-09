package com.quran.labs.androidquran.util

import android.app.Application
import android.content.SharedPreferences
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
@Config(application = Application::class, sdk = [33])
class SettingsPageTypeTest {
  private lateinit var preferences: SharedPreferences
  private lateinit var quranSettings: QuranSettings

  @Before
  fun setUp() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    preferences = PreferenceManager.getDefaultSharedPreferences(app)
    preferences.edit().clear().apply()
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(app)
  }

  @After
  fun tearDown() {
    preferences.edit().clear().apply()
    QuranSettings.setInstance(null)
  }

  @Test
  fun `page type flow emits the fallback on first use and after clearing the selection`() = runTest {
    val fallback = "madani_1441_lines"
    val settings = SettingsImpl(quranSettings, fallback)

    settings.pageTypeFlow().test {
      assertThat(awaitItem()).isEqualTo(fallback)
      assertThat(quranSettings.pageType).isEqualTo(fallback)

      quranSettings.pageType = "shemerly"
      assertThat(awaitItem()).isEqualTo("shemerly")

      preferences.edit().clear().apply()
      assertThat(awaitItem()).isEqualTo(fallback)
      assertThat(settings.pageType()).isEqualTo(fallback)
    }
  }
}
