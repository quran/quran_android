package com.quran.labs.androidquran.util

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.data.Constants
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
@Config(application = Application::class, sdk = [33])
class ActiveTranslationsTest {
  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
  }

  @Test
  fun observesLegacySelectionAndLaterWritesFromTheReader() = runTest {
    val quranSettings = QuranSettings.getInstance(ApplicationProvider.getApplicationContext<Application>())
    val settings = SettingsImpl(quranSettings, "madani")
    quranSettings.perInstallationPreferences().edit().putString(Constants.PREF_ACTIVE_TRANSLATION, "first.db").commit()
    settings.activeTranslationsFlow().test {
      assertThat(awaitItem()).containsExactly("first.db")
      settings.setActiveTranslations(setOf("first.db", "second.db"))
      val both = awaitItem()

      // The pager edits the set it reads before saving it.
      quranSettings.activeTranslations = quranSettings.activeTranslations.apply { remove("first.db") }
      assertThat(awaitItem()).containsExactly("second.db")
      assertThat(both).containsExactly("first.db", "second.db")
      cancelAndIgnoreRemainingEvents()
    }
  }
}
