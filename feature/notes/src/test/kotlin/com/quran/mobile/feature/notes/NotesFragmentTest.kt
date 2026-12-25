package com.quran.mobile.feature.notes

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Insets
import android.os.Bundle
import android.os.Looper
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.WindowInsets
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.mobile.di.QuranApplicationComponent
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.sheet.FakeNotesDao
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import kotlinx.coroutines.CompletableDeferred
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration
import androidx.appcompat.R as AppCompatR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en", application = NotesFragmentTest.TestApplication::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotesFragmentTest {
  @get:Rule val compose = createEmptyComposeRule()
  private val app get() = ApplicationProvider.getApplicationContext<TestApplication>()
  private val field get() = compose.onNode(hasSetTextAction())
  private val clear get() = compose.onNodeWithContentDescription(
    app.getString(AppCompatR.string.abc_searchview_description_clear)
  )

  @Before fun setUp() {
    val host = ActivityInfo().apply {
      name = HostActivity::class.java.name
      packageName = app.packageName
    }
    shadowOf(app.packageManager).addOrUpdateActivity(host)
  }

  @Test fun `search filters by text or sura and Clear keeps focus and shows all notes`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNodeWithText("Search your notes").assertIsDisplayed()
      clear.assertDoesNotExist()
      field.assertIsNotFocused().performClick()
      field.assertIsFocused().performTextInput("FIRST")
      compose.onNodeWithText(note.body).assertIsDisplayed()
      compose.onNodeWithText("Another note").assertDoesNotExist()
      field.performTextReplacement("البقرة")
      compose.onNodeWithText("Another note").assertIsDisplayed()
      field.performTextReplacement("مراجعة")
      compose.onNodeWithText("No notes match “\u2068مراجعة\u2069”").assertIsDisplayed()
      compose.onNodeWithText("Try a different word from a note you saved, or a surah name.").assertIsDisplayed()
      compose.onNodeWithText("No notes yet").assertDoesNotExist()
      clear.performClick()
      clear.assertDoesNotExist()
      field.assertIsFocused()
      compose.onNodeWithText("Search your notes").assertIsDisplayed()
      compose.onNodeWithText(note.body).assertIsDisplayed()
      compose.onNodeWithText("Another note").assertIsDisplayed()
    }
  }

  @Test fun `selection and returning from a note leave search unfocused and Back exits in order`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      field.performTextInput("First")
      val row = compose.onNodeWithText(note.body)
      row.performClick()
      scenario.moveToState(Lifecycle.State.CREATED)
      scenario.moveToState(Lifecycle.State.RESUMED)
      field.assertTextEquals("First").assertIsNotFocused()
      row.performTouchInput { longClick() }
      field.assertDoesNotExist()
      compose.onNodeWithText("1 selected").assertIsDisplayed()
      scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
      field.assertTextEquals("First").assertIsNotFocused()
      compose.onNodeWithText("Another note").assertDoesNotExist()
      clear.performClick()
      field.assertIsFocused().performTextInput("Another")
      row.assertDoesNotExist()
      scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
      compose.onNodeWithText("Search your notes").assertIsDisplayed()
      row.assertIsDisplayed()
      scenario.onActivity { assertThat(it.isFinishing).isFalse() }
    }
  }

  @Test fun `recreation keeps the filtered position but changing or clearing the query returns to the top`() {
    val examples = List(24) { app.data.note.copy(id = "$it", body = "Example $it") }
    app.dao.notes.value = listOf(app.data.note) + examples + app.data.note.copy(id = "end", body = "Last note")
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      val list = compose.onNode(hasScrollToIndexAction())
      field.performTextInput("Exam")
      val first = compose.onNodeWithText("Example 0")
      val top = first.assertIsDisplayed().getUnclippedBoundsInRoot().top
      list.performScrollToIndex(10)
      val row = compose.onNodeWithText("Example 10")
      val before = row.assertIsDisplayed().getUnclippedBoundsInRoot().top
      scenario.recreate()
      field.assertTextEquals("Exam").assertIsNotFocused()
      assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(before)
      field.performTextReplacement("Example")
      assertThat(first.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
      list.performScrollToIndex(examples.lastIndex)
      clear.performClick()
      assertThat(compose.onNodeWithText(app.data.note.body).getUnclippedBoundsInRoot().top).isEqualTo(top)
    }
  }

  @Test fun `Undo keeps the first and last filtered rows visible above the keyboard`() {
    val examples = List(24) { app.data.note.copy(id = "$it", body = "Example $it") }
    app.dao.notes.value = listOf(app.data.note) + examples
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      field.performTextInput("Example")
      val list = compose.onNode(hasScrollToIndexAction())
      val bottom = list.getUnclippedBoundsInRoot().bottom - 180.dp
      scenario.onActivity { activity ->
        val height = with(compose.density) { 180.dp.roundToPx() }
        activity.window.decorView.dispatchApplyWindowInsets(
          WindowInsets.Builder()
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsets.Type.ime(), true)
            .build()
        )
      }
      val undo = compose.onNodeWithText("Undo")
      val first = compose.onNodeWithText(examples.first().body)
      val top = first.getUnclippedBoundsInRoot().top
      first.performTouchInput { swipeLeft() }
      first.assertDoesNotExist()
      assertThat(undo.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isAtMost(bottom)
      undo.performClick()
      assertThat(first.getUnclippedBoundsInRoot().top).isEqualTo(top)
      list.performScrollToIndex(examples.lastIndex)
      val last = compose.onNodeWithText(examples.last().body)
      val end = last.assertIsDisplayed().getUnclippedBoundsInRoot().bottom
      assertThat(end).isAtMost(bottom)
      last.performTouchInput { swipeLeft() }
      last.assertDoesNotExist()
      undo.performClick()
      assertThat(last.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isEqualTo(end)
    }
  }

  @Test fun `the list displays Uthmani text but shares the system font text`() {
    app.data.installed = true
    ActivityScenario.launch(HostActivity::class.java).use {
      val preview = "${app.data.ayah} ٣٣ وَإِذْ قُلْنَا لِلْمَلَائِكَةِ ٣٤ وَقُلْنَا يَا آدَمُ ٣٥"
      compose.onNodeWithText(preview, useUnmergedTree = true).assertIsDisplayed()
      compose.onNodeWithText(app.data.note.body).performTouchInput { longClick() }
      compose.onNodeWithContentDescription("Share").performClick()
      assertThat(sharedText()).isEqualTo(
        "First note\n\n{ share (33) share (34) share (35) }\n[Surah Al-Baqarah: 33-35]"
      )
    }
  }

  @Test fun `Share before Delete opens the chooser with only the selection and ends selection`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNodeWithText(note.body).performTouchInput { longClick() }
      val share = compose.onNodeWithContentDescription("Share")
      val delete = compose.onNodeWithContentDescription("Delete")
      assertThat(share.getUnclippedBoundsInRoot().left).isLessThan(delete.getUnclippedBoundsInRoot().left)
      share.performClick()
      field.assertIsDisplayed()
      share.assertDoesNotExist()
      assertThat(sharedText()).isEqualTo("First note\n\nSurah Al-Baqarah, Ayahs 33–35")
    }
  }

  @Test fun `the home menu shares all notes in screen order only while it can`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      fun assertCanShareAll(expected: Boolean) {
        compose.waitForIdle()
        scenario.onActivity { assertThat(it.shareAll.isVisible).isEqualTo(expected) }
      }
      compose.onNodeWithText(note.body).assertIsDisplayed()
      assertCanShareAll(true)
      field.performTextInput("First")
      assertCanShareAll(false)
      clear.performClick()
      assertCanShareAll(true)
      scenario.onActivity { it.invalidateOptionsMenu() }
      assertCanShareAll(true)
      scenario.onActivity { it.menu.performIdentifierAction(R.id.notes_share_all, 0) }
      val range = "Surah Al-Baqarah, Ayahs 33–35"
      assertThat(sharedText()).isEqualTo("First note\n\n$range\n\n\n\nAnother note\n\n$range")
      app.dao.notes.value = emptyList()
      compose.onNodeWithText("No notes yet").assertIsDisplayed()
      field.assertDoesNotExist()
      assertCanShareAll(false)
    }
  }

  @Test fun `nothing loads until the tab first comes into view and then it stays loaded`() {
    app.startsInView = false
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      val row = compose.onNodeWithText(app.data.note.body)
      row.assertDoesNotExist()
      scenario.onActivity { it.scrollNotes(OUT_OF_VIEW) }
      row.assertDoesNotExist()
      assertThat(app.dao.notes.subscriptionCount.value).isEqualTo(0)
      scenario.onActivity { it.scrollNotes(OUT_OF_VIEW + 1) }
      row.assertExists()
      scenario.onActivity { it.scrollNotes(OUT_OF_VIEW) }
      row.assertExists()
      assertThat(app.dao.notes.subscriptionCount.value).isEqualTo(1)
    }
  }

  @Test fun `selecting the tab does not focus the search field`() {
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      field.assertIsDisplayed()
      scenario.onActivity { it.notes.requireView().requestFocus() }
      field.assertIsNotFocused()
      field.performClick()
      field.assertIsFocused()
    }
  }

  @Test fun `leaving the tab drops focus, keeps its state and leaves Back to the other tabs`() {
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      field.performTextInput("First")
      field.assertIsFocused()
      scenario.onActivity { it.notes.setMenuVisibility(false) }
      field.assertIsNotFocused().assertTextEquals("First")
      compose.onNodeWithText(app.data.note.body).performTouchInput { longClick() }
      compose.onNodeWithText("1 selected").assertIsDisplayed()
      scenario.onActivity {
        it.onBackPressedDispatcher.onBackPressed()
        assertThat(it.isFinishing).isTrue()
      }
    }
  }

  private fun sharedText(): String? {
    val application = shadowOf(app)
    compose.waitUntil(timeoutMillis = 5_000) { application.peekNextStartedActivity() != null }
    val chooser = application.nextStartedActivity
    assertThat(chooser.action).isEqualTo(Intent.ACTION_CHOOSER)
    val send = checkNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
    assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
    assertThat(send.type).isEqualTo("text/plain")
    return send.getStringExtra(Intent.EXTRA_TEXT)
  }

  @Test fun `long press selects without shifting the text and Back or close leaves selection`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      val first = compose.onNodeWithText(note.body)
      val second = compose.onNodeWithText("Another note")
      val body = compose.onNodeWithText(note.body, useUnmergedTree = true)
      val before = body.getUnclippedBoundsInRoot()
      body.performTouchInput { longClick() }
      first.assertIsSelected()
      second.assertIsNotSelected()
      compose.onNodeWithText("1 selected").assertIsDisplayed()
      compose.onNodeWithContentDescription("Delete").assertIsDisplayed()
      compose.onNodeWithContentDescription("Go to ayah").assertDoesNotExist()
      assertThat(body.getUnclippedBoundsInRoot()).isEqualTo(before)
      second.performClick().assertIsSelected()
      compose.onNodeWithText("2 selected").assertIsDisplayed()
      scenario.recreate()
      first.assertIsSelected()
      second.assertIsSelected()
      scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
      field.assertIsDisplayed()
      compose.onNodeWithContentDescription("Delete").assertDoesNotExist()
      first.performTouchInput { longClick() }
      compose.onNodeWithContentDescription("Close").performClick()
      field.assertIsDisplayed()
      scenario.onActivity { assertThat(it.isFinishing).isFalse() }
    }
  }

  @Test fun `selection disables swipe and the Delete action on all rows until closed`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use {
      val first = compose.onNodeWithText(note.body)
      val second = compose.onNodeWithText("Another note")
      first.performTouchInput { longClick() }
      for (row in listOf(first, second)) {
        row.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
          .performTouchInput { swipeLeft() }
      }
      first.assertIsSelected().assertIsDisplayed()
      second.assertIsNotSelected().assertIsDisplayed()
      compose.onNodeWithContentDescription("Close").performClick()
      second.performTouchInput { swipeLeft() }
      second.assertDoesNotExist()
      first.assertIsDisplayed()
      compose.onNodeWithText("Undo").performClick()
      second.assertIsDisplayed()
    }
    assertThat(app.dao.deletes).isEmpty()
  }

  @Test fun `Undo after a swipe restores the row at rest past the delete timeout`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use {
      val row = compose.onNodeWithText(note.body)
      val before = row.getUnclippedBoundsInRoot()
      row.performTouchInput { swipeLeft() }
      row.assertDoesNotExist()
      compose.onNodeWithText("Another note").assertIsDisplayed()
      compose.onNodeWithText("1 note deleted").assertIsDisplayed()
      compose.onNodeWithText("Undo").performClick()
      assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot()).isEqualTo(before)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
      row.assertIsDisplayed()
      compose.onNodeWithText("Undo").assertDoesNotExist()
      assertThat(app.dao.deletes).isEmpty()
    }
  }

  @Test fun `delete shows the combined count and Undo restores the rows`() {
    val note = app.data.note
    app.dao.notes.value = listOf(note, note.copy(id = "other", body = "Another note"))
    ActivityScenario.launch(HostActivity::class.java).use {
      val first = compose.onNodeWithText(note.body)
      val second = compose.onNodeWithText("Another note")
      val delete = compose.onNodeWithContentDescription("Delete")
      first.performTouchInput { longClick() }
      delete.performClick()
      first.assertDoesNotExist()
      compose.onNodeWithText("1 note deleted").assertIsDisplayed()
      second.performTouchInput { longClick() }
      delete.performClick()
      compose.onNodeWithText("No notes yet").assertIsDisplayed()
      compose.onNodeWithText("2 notes deleted").assertIsDisplayed()
      compose.onNodeWithText("Undo").performClick()
      first.assertIsDisplayed()
      second.assertIsDisplayed()
    }
    assertThat(app.dao.deletes).isEmpty()
  }

  @Test fun `Undo brings the first note of a long list back into view`() {
    app.dao.notes.value = List(20) { app.data.note.copy(id = "$it", body = "Example $it") }
    ActivityScenario.launch(HostActivity::class.java).use {
      val first = compose.onNodeWithText("Example 0")
      val top = first.getUnclippedBoundsInRoot().top
      first.performTouchInput { longClick() }
      compose.onNodeWithContentDescription("Delete").performClick()
      first.assertDoesNotExist()
      compose.onNodeWithText("Undo").performClick()
      // a row behind the top bar still counts as displayed
      assertThat(first.getUnclippedBoundsInRoot().top).isEqualTo(top)
    }
  }

  @Test fun `Undo reveals the first visible note after a swipe unless the reader scrolled away`() {
    app.dao.notes.value = List(24) { app.data.note.copy(id = "$it", body = "Example $it") }
    ActivityScenario.launch(HostActivity::class.java).use {
      val list = compose.onNode(hasScrollToIndexAction())
      list.performScrollToIndex(10)
      val row = compose.onNodeWithText("Example 10")
      val top = row.getUnclippedBoundsInRoot().top
      row.performTouchInput { swipeLeft() }
      row.assertDoesNotExist()
      compose.onNodeWithText("Undo").performClick()
      assertThat(row.getUnclippedBoundsInRoot().top).isEqualTo(top)

      row.performTouchInput { swipeLeft() }
      row.assertDoesNotExist()
      list.performScrollToKey("16")
      val reading = compose.onNodeWithText("Example 16")
      val readingTop = reading.assertIsDisplayed().getUnclippedBoundsInRoot().top
      compose.onNodeWithText("Undo").performClick()
      assertThat(reading.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(readingTop)
      list.performScrollToKey("10")
      row.assertIsDisplayed()
    }
  }

  @Test fun `Undo restores both selected notes at the first visible position`() {
    app.dao.notes.value = List(24) { app.data.note.copy(id = "$it", body = "Example $it") }
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
      val first = compose.onNodeWithText("Example 10")
      val second = compose.onNodeWithText("Example 11")
      val top = first.getUnclippedBoundsInRoot().top
      first.performTouchInput { longClick() }
      second.performClick()
      compose.onNodeWithContentDescription("Delete").performClick()
      compose.onNodeWithText("2 notes deleted").assertIsDisplayed()
      compose.onNodeWithText("Undo").performClick()
      assertThat(first.getUnclippedBoundsInRoot().top).isEqualTo(top)
      second.assertIsDisplayed()
    }
  }

  @Test fun `syncing one note keeps the offset partway into the first row`() {
    val notes = List(20) { app.data.note.copy(id = "$it", body = "Example $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch(HostActivity::class.java).use {
      val reading = compose.onNodeWithText(notes.first().body)
      val start = reading.getUnclippedBoundsInRoot().top
      compose.onNode(hasScrollToIndexAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
        check(scroll(0f, 40f))
      }
      val top = reading.assertIsDisplayed().getUnclippedBoundsInRoot().top
      assertThat(top).isLessThan(start)

      compose.runOnIdle { app.dao.notes.value = listOf(app.data.note) + notes }

      assertThat(reading.getUnclippedBoundsInRoot().top).isEqualTo(top)
    }
  }

  @Test fun `syncing four notes leaves the fourth row in place`() {
    val notes = List(20) { app.data.note.copy(id = "$it", body = "Example $it") }
    val incoming = List(4) { app.data.note.copy(id = "new-$it", body = "New note $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
      val reading = compose.onNodeWithText(notes[3].body)
      val top = reading.assertIsDisplayed().getUnclippedBoundsInRoot().top

      compose.runOnIdle { app.dao.notes.value = incoming + notes }

      assertThat(reading.getUnclippedBoundsInRoot().top).isEqualTo(top)
    }
  }

  @Test fun `Undo restores the last row at the bottom of the list`() {
    val notes = List(20) { app.data.note.copy(id = "$it", body = "Example $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNode(hasScrollToIndexAction()).performScrollToIndex(notes.lastIndex)
      val row = compose.onNodeWithText(notes.last().body)
      val bottom = row.assertIsDisplayed().getUnclippedBoundsInRoot().bottom
      row.performTouchInput { swipeLeft() }
      row.assertDoesNotExist()
      compose.onNodeWithText("Undo").performClick()
      assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isEqualTo(bottom)
    }
  }

  @Test fun `a note arriving at the top leaves someone reading further down where they were`() {
    val notes = List(20) { app.data.note.copy(id = "$it", body = "Example $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch(HostActivity::class.java).use {
      compose.onNode(hasScrollToIndexAction()).performScrollToIndex(10)
      val reading = compose.onNodeWithText("Example 10")
      val top = reading.getUnclippedBoundsInRoot().top
      compose.runOnIdle { app.dao.notes.value = listOf(app.data.note.copy(id = "new", body = "New note")) + notes }
      assertThat(reading.getUnclippedBoundsInRoot().top).isEqualTo(top)
    }
  }

  @Test fun `recreation commits once and keeps a slow delete hidden until it fails`() {
    val gate = CompletableDeferred<Boolean>()
    app.dao.delete = { gate.await() }
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      val row = compose.onNodeWithText(app.data.note.body)
      row.performTouchInput { longClick() }
      compose.onNodeWithContentDescription("Delete").performClick()
      compose.onNodeWithText("Undo").assertIsDisplayed()
      scenario.recreate()
      compose.onNodeWithText("No notes yet").assertIsDisplayed()
      compose.onNodeWithText("Undo").assertDoesNotExist()
      assertThat(app.dao.deletes).containsExactly(app.data.note.id)
      gate.complete(false)
      row.assertIsDisplayed()
      compose.onNodeWithText("Couldn’t delete this note. Please try again.").assertIsDisplayed()
    }
  }

  @Test fun `backgrounding the screen ends Undo even without a recreation`() {
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      compose.onNodeWithText(app.data.note.body).performTouchInput { longClick() }
      compose.onNodeWithContentDescription("Delete").performClick()
      compose.onNodeWithText("Undo").assertIsDisplayed()
      scenario.moveToState(Lifecycle.State.CREATED)
      assertThat(app.dao.deletes).containsExactly(app.data.note.id)
      scenario.moveToState(Lifecycle.State.RESUMED)
      compose.onNodeWithText("Undo").assertDoesNotExist()
      compose.onNodeWithText("No notes yet").assertIsDisplayed()
    }
  }

  @Test fun `recreating the list restores the reading position after loading`() {
    val notes = List(40) { app.data.note.copy(id = "note-$it", body = "Example $it") }
    app.dao.notes.value = notes
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      val target = notes[20]
      compose.onNode(hasScrollToKeyAction()).performScrollToKey(target.id)
      val row = compose.onNodeWithText(target.body)
      val before = row.assertIsDisplayed().getUnclippedBoundsInRoot().top
      scenario.recreate()
      assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(before)
    }
  }

  @Test fun `the list opens the first ayah or a note for reading by id and stays on the stack`() {
    ActivityScenario.launch(HostActivity::class.java).use { scenario ->
      compose.onNodeWithText(app.data.ayah, substring = true).assertDoesNotExist()
      compose.onNodeWithContentDescription("Go to ayah").performClick()
      assertThat(app.opened).isEqualTo(app.data.range.start)
      compose.onNodeWithText(app.data.note.body).performClick()
      scenario.onActivity { activity ->
        val editor = shadowOf(activity).nextStartedActivity
        assertThat(editor.component).isEqualTo(ComponentName(app, NoteEditorActivity::class.java))
        assertThat(editor.getStringExtra("noteId")).isEqualTo(app.data.note.id)
        assertThat(editor.getBooleanExtra("read", false)).isTrue()
        assertThat(activity.isFinishing).isFalse()
      }
    }
  }

  class HostActivity : AppCompatActivity() {
    lateinit var menu: Menu
    val shareAll: MenuItem get() = menu.findItem(R.id.notes_share_all)
    val notes get() = supportFragmentManager.fragments.filterIsInstance<NotesFragment>().single()

    override fun onCreate(savedInstanceState: Bundle?) {
      setTheme(AppCompatR.style.Theme_AppCompat_DayNight)
      enableEdgeToEdge()
      super.onCreate(savedInstanceState)
      if (!(application as TestApplication).startsInView) scrollNotes(OUT_OF_VIEW)
      if (savedInstanceState == null) {
        supportFragmentManager.beginTransaction().add(android.R.id.content, NotesFragment()).commitNow()
      }
    }

    override fun onStart() {
      super.onStart()
      notes.setMenuVisibility((application as TestApplication).startsInView)
    }

    // as the pager does, by scrolling the parent
    fun scrollNotes(x: Int) {
      findViewById<View>(android.R.id.content).scrollX = x
      // no frames are drawn here to report the scroll
      (supportFragmentManager.fragments.firstOrNull()?.view as? NotesTabLayout)?.onScrollChanged()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
      this.menu = menu
      menu.add(Menu.NONE, R.id.notes_share_all, Menu.NONE, R.string.notes_share_all).isVisible = false
      return true
    }
  }

  class TestApplication : Application(), QuranApplicationComponentProvider, QuranApplicationComponent, NotesComponent {
    internal val data = EditorData().apply { installed = false }
    internal val dao = FakeNotesDao().apply { notes.value = listOf(data.note) }
    private val scope = AppCoroutineScope()
    var opened: SuraAyah? = null
    var startsInView = true

    override fun provideQuranApplicationComponent() = this
    override fun inject(fragment: NotesFragment) {
      fragment.notesDao = dao
      fragment.arabicSource = data
      fragment.uthmaniSource = data
      fragment.quranNaming = PreviewQuranNaming
      fragment.typefaceProvider = PreviewUthmaniTypeface
      fragment.appScope = scope
      fragment.navigator = NotesNavigator { _, ayah -> opened = ayah }
    }
  }

  private companion object {
    // the width of the screen, so the page starts just past its edge
    const val OUT_OF_VIEW = -320
  }
}
