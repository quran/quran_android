package com.quran.mobile.feature.notes

import android.app.Application
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.mobile.di.QuranApplicationComponent
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.sheet.FakeNotesDao
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en", application = NotesActivityTest.TestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotesActivityTest {
  @get:Rule val compose = createEmptyComposeRule()

  @Test fun `recreating the list restores the reading position after loading`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val notes = List(40) { app.data.note.copy(id = "note-$it", body = "Example $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch<NotesActivity>(NotesActivity.intent(app)).use { scenario ->
      val target = notes[20]
      compose.onNode(hasScrollToKeyAction()).performScrollToKey(target.id)
      val row = compose.onNodeWithText(target.body)
      val before = row.assertIsDisplayed().getUnclippedBoundsInRoot().top
      scenario.recreate()
      assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(before)
    }
  }

  @Test fun `private list opens the first ayah or the editor by id and stays on the stack`() {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val intent = NotesActivity.intent(app)
    val name = ComponentName(app, NotesActivity::class.java)
    assertThat(intent.component).isEqualTo(name)
    assertThat(app.packageManager.getActivityInfo(name, PackageManager.GET_META_DATA).exported).isFalse()

    ActivityScenario.launch<NotesActivity>(intent).use { scenario ->
      compose.onNodeWithText("Notes").assertIsDisplayed()
      compose.onNodeWithText(app.data.ayah).assertDoesNotExist()
      compose.onNodeWithContentDescription("Go to ayah").performClick()
      assertThat(app.opened).isEqualTo(app.data.range.start)
      compose.onNodeWithText(app.data.note.body).performClick()
      scenario.onActivity { activity ->
        val editor = shadowOf(activity).nextStartedActivity
        assertThat(editor.component).isEqualTo(ComponentName(app, NoteEditorActivity::class.java))
        assertThat(editor.getStringExtra("noteId")).isEqualTo(app.data.note.id)
        assertThat(activity.isFinishing).isFalse()
      }
    }
  }

  class TestApplication : Application(), QuranApplicationComponentProvider, QuranApplicationComponent, NotesComponent {
    internal val data = EditorData().apply { installed = false }
    internal val dao = FakeNotesDao().apply { notes.value = listOf(data.note) }
    var opened: SuraAyah? = null

    override fun provideQuranApplicationComponent() = this
    override fun inject(activity: NotesActivity) {
      activity.notesDao = dao
      activity.arabicSource = data
      activity.quranNaming = PreviewQuranNaming
      activity.navigator = NotesNavigator { _, ayah -> opened = ayah }
    }
  }
}
