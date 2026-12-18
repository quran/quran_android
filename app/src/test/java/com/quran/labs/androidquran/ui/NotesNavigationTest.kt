package com.quran.labs.androidquran.ui

import android.content.ComponentName
import android.content.Intent
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.mobile.feature.notes.NotesActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class NotesNavigationTest {
  @Test fun `opens the highlighted ayah above Notes using the current reading mode`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    ActivityScenario.launch<NotesActivity>(NotesActivity.intent(app)).use { scenario ->
      scenario.onActivity { activity ->
        val ayah = SuraAyah(2, 33)
        assertThat(activity.quranNaming.getPageSubtitle(activity, ayah)).isEqualTo("Page 6, Juz' 1")
        assertThat(activity.quranNaming.getPageSubtitle(activity, SuraAyah(5, 81))).isEqualTo("Page 121, Juz' 6")
        assertThat(activity.quranNaming.getPageSubtitle(activity, SuraAyah(5, 82))).isEqualTo("Page 121, Juz' 7")
        for (translation in listOf(true, false)) {
          app.quranSettings.wasShowingTranslation = translation
          activity.navigator.openAyah(activity, ayah)
          val reader = shadowOf(activity).nextStartedActivity
          assertThat(reader.component).isEqualTo(ComponentName(activity, PagerActivity::class.java))
          assertThat(reader.getIntExtra("page", -1)).isEqualTo(6)
          assertThat(reader.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, -1)).isEqualTo(2)
          assertThat(reader.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, -1)).isEqualTo(33)
          assertThat(reader.getBooleanExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, !translation)).isEqualTo(translation)
          assertThat(reader.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isEqualTo(0)
          assertThat(activity.isFinishing).isFalse()
        }
      }
    }
  }

  @Test fun `an ayah missing from this counting falls back to page one without highlighting another ayah`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    ActivityScenario.launch<NotesActivity>(NotesActivity.intent(app)).use { scenario ->
      scenario.onActivity { activity ->
        val missing = SuraAyah(3, 201)
        assertThat(activity.quranNaming.getPageSubtitle(activity, missing)).isEqualTo("Page 1, Juz' 1")
        activity.navigator.openAyah(activity, missing)
        val reader = shadowOf(activity).nextStartedActivity
        assertThat(reader.getIntExtra("page", -1)).isEqualTo(1)
        assertThat(reader.hasExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH)).isFalse()
      }
    }
  }
}
