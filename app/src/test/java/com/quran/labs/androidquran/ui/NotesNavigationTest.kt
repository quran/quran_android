package com.quran.labs.androidquran.ui

import android.content.ComponentName
import android.content.Intent
import androidx.core.content.FileProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.test.helpers.clearFileProviderCache
import com.quran.mobile.feature.notes.NoteEditorActivity
import com.quran.mobile.feature.notes.NotesFragment
import com.quran.mobile.feature.sync.QuranSyncActivity
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class NotesNavigationTest {
  @Before fun setUp() = clearFileProviderCache()

  @Test fun `sync opens the note editor with only the held note id`() {
    Robolectric.buildActivity(QuranSyncActivity::class.java).use { controller ->
      val activity = controller.create().get()
      activity.noteEditorNavigator.openNote(activity, "held-note")

      val editor = shadowOf(activity).nextStartedActivity
      assertThat(editor.component).isEqualTo(ComponentName(activity, NoteEditorActivity::class.java))
      assertThat(editor.extras?.keySet()).containsExactly("noteId")
      assertThat(editor.getStringExtra("noteId")).isEqualTo("held-note")
    }
  }

  @Test fun `FileProvider can share notes without exposing the rest of the cache`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val authority = "${app.packageName}.fileprovider"
    val directory = File(app.cacheDir, "note-shares").apply { mkdirs() }
    val file = File(directory, "notes.txt").apply { writeText("مراجعة") }
    val uri = FileProvider.getUriForFile(app, authority, file)
    assertThat(app.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }).isEqualTo("مراجعة")
    assertThrows(IllegalArgumentException::class.java) {
      FileProvider.getUriForFile(app, authority, File(app.cacheDir, "other.txt"))
    }
  }

  @Test fun `opens the highlighted ayah above Notes using the current reading mode`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    ActivityScenario.launch(QuranActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        val notes = activity.supportFragmentManager.fragments.filterIsInstance<NotesFragment>().single()
        val ayah = SuraAyah(2, 33)
        assertThat(notes.quranNaming.getPageSubtitle(activity, ayah)).isEqualTo("Page 6, Juz' 1")
        assertThat(notes.quranNaming.getPageSubtitle(activity, SuraAyah(5, 81))).isEqualTo("Page 121, Juz' 6")
        assertThat(notes.quranNaming.getPageSubtitle(activity, SuraAyah(5, 82))).isEqualTo("Page 121, Juz' 7")
        for (translation in listOf(true, false)) {
          app.quranSettings.wasShowingTranslation = translation
          notes.navigator.openAyah(activity, ayah)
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
    ActivityScenario.launch(QuranActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        val notes = activity.supportFragmentManager.fragments.filterIsInstance<NotesFragment>().single()
        val missing = SuraAyah(3, 201)
        assertThat(notes.quranNaming.getPageSubtitle(activity, missing)).isEqualTo("Page 1, Juz' 1")
        notes.navigator.openAyah(activity, missing)
        val reader = shadowOf(activity).nextStartedActivity
        assertThat(reader.getIntExtra("page", -1)).isEqualTo(1)
        assertThat(reader.hasExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH)).isFalse()
      }
    }
  }
}
