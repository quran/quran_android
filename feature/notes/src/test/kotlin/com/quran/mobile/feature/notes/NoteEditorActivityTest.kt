package com.quran.mobile.feature.notes

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Insets
import android.view.WindowInsets
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.labs.androidquran.common.ui.core.darkSurface
import com.quran.labs.androidquran.common.ui.core.lightSurface
import com.quran.mobile.di.QuranApplicationComponent
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en", application = NoteEditorActivityTest.TestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NoteEditorActivityTest {
  @get:Rule val compose = createEmptyComposeRule()
  private val app get() = ApplicationProvider.getApplicationContext<TestApplication>()

  @Test
  @Config(sdk = [33, 35], qualifiers = "en-notnight")
  fun `editor surface and system bar icons follow the app on a light system`() {
    checkAppThemes()
  }

  @Test
  @Config(sdk = [33, 35], qualifiers = "en-night")
  fun `editor surface and system bar icons follow the app on a dark system`() {
    checkAppThemes()
  }

  private fun checkAppThemes() {
    val original = AppCompatDelegate.getDefaultNightMode()
      .takeUnless { it == AppCompatDelegate.MODE_NIGHT_UNSPECIFIED } ?: AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
    try {
      checkAppTheme(dark = false)
      checkAppTheme(dark = true)
    } finally {
      AppCompatDelegate.setDefaultNightMode(original)
    }
  }

  private fun checkAppTheme(dark: Boolean) {
    AppCompatDelegate.setDefaultNightMode(
      if (dark) AppCompatDelegate.MODE_NIGHT_YES else AppCompatDelegate.MODE_NIGHT_NO
    )
    val intent = NoteEditorActivity.editNoteIntent(app, app.data.note.id)
    ActivityScenario.launch<NoteEditorActivity>(intent).use { scenario ->
      val field = compose.onNode(hasSetTextAction()).captureToImage().asAndroidBitmap()
      val background = if (dark) darkSurface else lightSurface
      assertThat(field.getPixel(field.width / 2, field.height / 2)).isEqualTo(background.toArgb())

      val close = compose.onNodeWithContentDescription("Close")
      val delete = compose.onNodeWithContentDescription("Delete note")
      val top = close.fetchSemanticsNode().boundsInRoot.top
      val bottom = delete.fetchSemanticsNode().boundsInRoot.bottom
      scenario.onActivity { activity ->
        val bars = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        assertThat(bars.isAppearanceLightStatusBars).isEqualTo(!dark)
        assertThat(bars.isAppearanceLightNavigationBars).isEqualTo(!dark)
        val insets = WindowInsets.Builder()
          .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 30, 0, 0))
          .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 40))
          .build()
        activity.window.decorView.dispatchApplyWindowInsets(insets)
      }
      assertThat(close.fetchSemanticsNode().boundsInRoot.top).isEqualTo(top + 30f)
      assertThat(delete.fetchSemanticsNode().boundsInRoot.bottom).isEqualTo(bottom - 40f)
    }
  }

  @Test fun `rotation keeps the screen so the keyboard stays open`() {
    val name = ComponentName(app, NoteEditorActivity::class.java)
    val handled = app.packageManager.getActivityInfo(name, PackageManager.GET_META_DATA).configChanges
    val rotation = ActivityInfo.CONFIG_ORIENTATION or ActivityInfo.CONFIG_SCREEN_SIZE
    assertThat(handled and rotation).isEqualTo(rotation)
  }

  @Test fun `direct Edit opens an existing note without taking focus`() {
    ActivityScenario.launch<NoteEditorActivity>(NoteEditorActivity.editNoteIntent(app, app.data.note.id)).use {
      compose.onNode(hasSetTextAction()).assertIsNotFocused()
    }
  }

  @Test fun `rotation keeps reading and then the unsaved edit in the same activity`() {
    val intent = NoteEditorActivity.readNoteIntent(app, app.data.note.id)
    Robolectric.buildActivity(NoteEditorActivity::class.java, intent).setup().use { controller ->
      val activity = controller.get()
      val portrait = Configuration(activity.resources.configuration)
      val landscape = Configuration(portrait).apply { orientation = Configuration.ORIENTATION_LANDSCAPE }
      val field = compose.onNode(hasSetTextAction())
      compose.onNodeWithText("Edit").assertIsDisplayed()
      controller.configurationChange(landscape).windowFocusChanged(true)
      field.assertDoesNotExist()
      compose.onNodeWithText("Edit").performClick()
      field.assertIsFocused().performTextInput(" changed")
      controller.configurationChange(portrait)
      assertThat(controller.get()).isSameInstanceAs(activity)
      field.assertTextEquals("First note changed")
      compose.onNodeWithText("Save").assertIsEnabled()
    }
  }

  @Test fun `recreation keeps reading until Edit then keeps the unfocused draft`() {
    val intent = NoteEditorActivity.readNoteIntent(app, app.data.note.id)
    ActivityScenario.launch<NoteEditorActivity>(intent).use { scenario ->
      val field = compose.onNode(hasSetTextAction())
      val edit = compose.onNodeWithText("Edit")
      edit.assertIsDisplayed()
      field.assertDoesNotExist()
      scenario.recreate()
      field.assertDoesNotExist()
      edit.performClick()
      field.assertIsFocused().performTextInput(" changed")
      scenario.recreate()
      field.assertIsNotFocused().assertTextEquals("First note changed")
      compose.onNodeWithText("Save").assertIsEnabled()
      scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
      compose.onNodeWithText("Discard changes?").assertIsDisplayed()
    }
  }

  @Test fun `recreation keeps the place in a long note`() {
    app.data.note = app.data.note.copy(body = List(200) { "Line $it" }.joinToString("\n"))
    ActivityScenario.launch<NoteEditorActivity>(NoteEditorActivity.readNoteIntent(app, app.data.note.id)).use { scenario ->
      val body = compose.onNodeWithText("Line 0", substring = true)
      val top = body.getUnclippedBoundsInRoot().top
      compose.onNode(hasScrollAction()).performTouchInput { swipeUp() }
      val scrolled = body.getUnclippedBoundsInRoot().top
      assertThat(scrolled).isLessThan(top)
      scenario.recreate()
      assertThat(body.getUnclippedBoundsInRoot().top).isEqualTo(scrolled)
    }
  }

  @Test fun `a new note takes focus once, not again after recreation`() {
    val intent = NoteEditorActivity.newNoteIntent(app, app.data.range.start, app.data.range.end)
    ActivityScenario.launch<NoteEditorActivity>(intent).use { scenario ->
      val field = compose.onNode(hasSetTextAction())
      field.assertIsFocused()
      scenario.recreate()
      field.assertIsNotFocused()
    }
  }

  @Test
  @Config(sdk = [32], qualifiers = "en")
  fun `the Arabic app locale reaches the editor before Android 13`() {
    val original = AppCompatDelegate.getApplicationLocales()
    try {
      AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar-EG"))
      val intent = NoteEditorActivity.editNoteIntent(app, app.data.note.id)
      ActivityScenario.launch<NoteEditorActivity>(intent).use {
        compose.onNodeWithText("سورة البقرة، الآيات ٣٣–٣٥").assertIsDisplayed()
      }
    } finally {
      AppCompatDelegate.setApplicationLocales(original)
    }
  }

  @Test fun `recreation keeps the original save in flight and returns success once`() {
    val data = app.data
    val gate = CompletableDeferred<Unit>()
    data.gate = gate
    val intent = NoteEditorActivity.newNoteIntent(app, data.range.start, data.range.end)
    ActivityScenario.launch<NoteEditorActivity>(intent).use { scenario ->
      compose.onNode(hasSetTextAction()).performTextInput("New draft")
      compose.onNodeWithText("Save").performClick()
      compose.onNodeWithText("Save").assertIsNotEnabled()
      scenario.recreate()
      compose.onNodeWithText("Save").assertIsNotEnabled()
      compose.onNodeWithContentDescription("Close").assertIsNotEnabled()
      lateinit var activity: NoteEditorActivity
      scenario.onActivity { activity = it }
      gate.complete(Unit)
      compose.waitUntil { activity.isFinishing }
      assertThat(shadowOf(activity).resultCode).isEqualTo(Activity.RESULT_OK)
      assertThat(data.added).containsExactly("New draft" to data.range)
    }
  }

  @Test fun `existing note opens by id and closing it does not return new note success`() {
    val intent = NoteEditorActivity.editNoteIntent(app, app.data.note.id)
    ActivityScenario.launch<NoteEditorActivity>(intent).use { scenario ->
      compose.onNode(hasSetTextAction()).assertTextEquals(app.data.note.body)
      compose.onNodeWithContentDescription("Delete note").assertIsDisplayed()
      lateinit var activity: NoteEditorActivity
      scenario.onActivity { activity = it }
      compose.onNodeWithContentDescription("Close").performClick()
      compose.waitUntil { activity.isFinishing }
      assertThat(shadowOf(activity).resultCode).isEqualTo(Activity.RESULT_CANCELED)
    }
  }

  class TestApplication : Application(), QuranApplicationComponentProvider, QuranApplicationComponent,
    NoteEditorComponent {
    internal val data = EditorData()
    private val scope = AppCoroutineScope()

    override fun provideQuranApplicationComponent() = this
    override fun inject(activity: NoteEditorActivity) {
      activity.notesDao = data
      activity.uthmaniSource = data
      activity.quranNaming = PreviewQuranNaming
      activity.typefaceProvider = PreviewUthmaniTypeface
      activity.appScope = scope
    }
  }
}
