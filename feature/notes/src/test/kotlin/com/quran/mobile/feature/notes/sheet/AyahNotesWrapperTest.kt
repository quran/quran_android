package com.quran.mobile.feature.notes.sheet

import android.content.Context
import android.graphics.Insets
import android.os.Looper
import android.view.KeyEvent
import android.view.View
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.page.common.data.QuranNaming
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.time.Duration
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AyahNotesWrapperTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val dao = FakeNotesDao()
  private val opened = mutableListOf<String>()
  private val added = mutableListOf<NoteRange>()
  private var dismissals = 0
  private val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  private val note = Note("example", "**Review** this", listOf(range), Clock.System.now() - 2.hours)

  @Test fun `tapping formatted text opens the note and the sheet follows edits and deletion`() {
    show(NoteRange(range.start, range.start), note)
    compose.onNodeWithText("Surah Al-Baqarah, Ayah 33").assertIsDisplayed()
    compose.onNodeWithText("Ayahs 33–35 · 2 hours ago").assertIsDisplayed()
    compose.onNodeWithText("Review this", useUnmergedTree = true).performTouchInput { click() }
    compose.runOnIdle {
      assertThat(opened).containsExactly(note.id)
      assertThat(dismissals).isEqualTo(0)
      dao.notes.value = listOf(note.copy(body = "*Edited* content", updatedAt = Clock.System.now()))
    }
    compose.onNodeWithText("Edited content").assertIsDisplayed()
    compose.onNodeWithText("Ayahs 33–35 · 1 minute ago").assertIsDisplayed()
    compose.runOnIdle { dao.notes.value = emptyList() }
    compose.onNodeWithText("New note").assertDoesNotExist()
    compose.runOnIdle { assertThat(dismissals).isEqualTo(1) }
  }

  @Test fun `a note containing only a Markdown reference stays visible`() {
    val body = "[Al-Baqarah]: 2:255"
    show(range, note.copy(body = body))
    compose.onNodeWithText(body).assertIsDisplayed()
  }

  @Test fun `Undo after a swipe restores the row at rest past the delete timeout`() {
    show(range, listOf(note, olderNotes().first()))
    val row = compose.onNodeWithText("Review this")
    val before = row.getUnclippedBoundsInRoot()
    row.performTouchInput { swipeLeft() }
    row.assertDoesNotExist()
    val remaining = compose.onNodeWithText("Earlier note 0").assertIsDisplayed()
    val message = compose.onNodeWithText("1 note deleted").assertIsDisplayed().getUnclippedBoundsInRoot()
    assertThat(message.top).isAtLeast(remaining.getUnclippedBoundsInRoot().bottom)
    assertThat(message.bottom).isAtMost(compose.onNodeWithText("New note").getUnclippedBoundsInRoot().top)
    compose.onNodeWithText("Undo").performClick()
    assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot()).isEqualTo(before)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
    row.assertIsDisplayed()
    compose.onNodeWithText("Undo").assertDoesNotExist()
    assertThat(dao.deletes).isEmpty()
  }

  @OptIn(ExperimentalTestApi::class)
  @Test fun `the sheet swaps the row and Undo in the same frame without moving the heading twice`() {
    show(range, note)
    val heading = compose.onNodeWithText("Notes")
    val withRow = heading.getUnclippedBoundsInRoot().top
    val rows = compose.onAllNodesWithText("Review this")
    val undo = compose.onNodeWithText("Undo")

    compose.mainClock.autoAdvance = false
    compose.onNodeWithText("Review this").performCustomAccessibilityActionWithLabel("Delete")
    compose.mainClock.advanceTimeUntil { rows.fetchSemanticsNodes().isEmpty() }
    val firstWithoutRow = heading.getUnclippedBoundsInRoot().top
    undo.assertIsDisplayed()
    compose.mainClock.autoAdvance = true
    assertThat(firstWithoutRow).isEqualTo(heading.getUnclippedBoundsInRoot().top)

    compose.mainClock.autoAdvance = false
    undo.performClick()
    compose.mainClock.advanceTimeUntil { rows.fetchSemanticsNodes().isNotEmpty() }
    assertThat(heading.getUnclippedBoundsInRoot().top).isEqualTo(withRow)
    undo.assertDoesNotExist()
    compose.mainClock.autoAdvance = true
  }

  @OptIn(ExperimentalTestApi::class)
  @Test fun `the row Delete action joins a swipe and one Undo restores both notes`() {
    show(range, listOf(note, olderNotes().first()))
    compose.onNodeWithText("Review this").performTouchInput { swipeLeft() }
    assertDeleteMessage("1 note deleted")
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
    compose.onNodeWithText("Earlier note 0").assertHasClickAction().performCustomAccessibilityActionWithLabel("Delete")
    assertDeleteMessage("2 notes deleted")
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
    compose.onNodeWithText("Undo").performClick()
    compose.onNodeWithText("Review this").assertIsDisplayed()
    compose.onNodeWithText("Earlier note 0").assertIsDisplayed()
    assertThat(dao.deletes).isEmpty()
  }

  private fun assertDeleteMessage(message: String) {
    compose.onNodeWithText(message).assertIsDisplayed()
    compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, message))
      .assertIsDisplayed()
      .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.LiveRegion))
  }

  @Test fun `the sheet waits for the DAO to drop the last match after the timeout`() {
    swipeLastNote()
    compose.onNodeWithText("Notes").assertIsDisplayed()
    compose.onNodeWithText("New note").assertIsDisplayed()
    assertThat(dao.deletes).isEmpty()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
    compose.onNodeWithText("Undo").assertDoesNotExist()
    compose.onNodeWithText("Review this").assertDoesNotExist()
    compose.onNodeWithText("New note").assertIsDisplayed()
    assertThat(dao.deletes).containsExactly(note.id)
    assertThat(dismissals).isEqualTo(0)

    compose.runOnIdle { dao.notes.value = emptyList() }
    compose.onNodeWithText("New note").assertDoesNotExist()
    assertThat(dismissals).isEqualTo(1)
  }

  @Test fun `a failed delete brings the note back with the error inside the sheet`() {
    dao.delete = { false }
    swipeLastNote()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
    compose.onNodeWithText("Review this").assertIsDisplayed()
    compose.onNodeWithText("Couldn’t delete this note. Please try again.").assertIsDisplayed()
    compose.onNodeWithText("Undo").assertDoesNotExist()
    assertThat(dismissals).isEqualTo(0)
  }

  @Test fun `dismissing the sheet commits the pending delete`() {
    swipeLastNote()
    pressBack()
    compose.onNodeWithText("New note").assertDoesNotExist()
    assertThat(dao.deletes).containsExactly(note.id)
  }

  @Test fun `stopping the reader commits the pending delete`() {
    swipeLastNote()
    compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    assertThat(dao.deletes).containsExactly(note.id)
  }

  @Test fun `removing the wrapper commits the pending delete`() {
    swipeLastNote()
    compose.runOnIdle { compose.activity.setContentView(View(compose.activity)) }
    assertThat(dao.deletes).containsExactly(note.id)
  }

  @Test fun `opening another note commits the pending delete before leaving the sheet`() {
    val other = olderNotes().first()
    show(range, listOf(note, other))
    compose.onNodeWithText("Review this").performTouchInput { swipeLeft() }
    compose.onNodeWithText("Undo").assertIsDisplayed()
    compose.onNodeWithText(other.body).performClick()
    compose.runOnIdle {
      assertThat(opened).containsExactly(other.id)
      assertThat(dao.deletes).containsExactly(note.id)
    }
  }

  @Test fun `adding a note commits the pending delete before leaving the sheet`() {
    swipeLastNote()
    compose.onNodeWithText("New note").performClick()
    compose.runOnIdle {
      assertThat(added).containsExactly(range)
      assertThat(dao.deletes).containsExactly(note.id)
    }
  }

  private fun swipeLastNote() {
    show(range, note)
    compose.onNodeWithText("Review this").performTouchInput { swipeLeft() }
    compose.onNodeWithText("Review this").assertDoesNotExist()
    compose.onNodeWithText("Undo").assertIsDisplayed()
  }

  @Test fun `a note added at the front is visible when a full sheet is at the top`() {
    val older = olderNotes()
    show(range, older)
    compose.onNodeWithText(older.first().body).assertIsDisplayed()
    compose.onNodeWithText(older.last().body).assertIsNotDisplayed()

    compose.runOnIdle { dao.notes.value = listOf(note) + older }

    compose.onNodeWithText("Notes").assertIsDisplayed()
    compose.onNodeWithText("Review this").assertIsDisplayed()
  }

  @Test fun `Undo reveals the first visible note after a swipe in a scrolled sheet`() {
    val older = olderNotes()
    show(range, older)
    val target = older[10]
    compose.onNode(hasScrollToKeyAction()).performScrollToKey(target.id)
    val row = compose.onNodeWithText(target.body)
    val top = row.getUnclippedBoundsInRoot().top
    row.performTouchInput { swipeLeft() }
    row.assertDoesNotExist()
    compose.onNodeWithText("Undo").performClick()
    assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
  }

  @Test fun `syncing a note while the heading is off screen keeps the first note in place`() {
    val reading = note.copy(body = "First line\n".repeat(60))
    show(range, reading)
    compose.onNode(hasScrollToKeyAction()).performScrollToKey(reading.id)
    compose.onNodeWithText("Notes").assertIsNotDisplayed()
    val row = compose.onNodeWithText("First line", substring = true)
    val top = row.assertIsDisplayed().getUnclippedBoundsInRoot().top

    compose.runOnIdle { dao.notes.value = listOf(note.copy(id = "new"), reading) }

    assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
  }

  @Test fun `Undo restores the last row at the bottom of the sheet`() {
    val last = note.copy(body = "A longer note\n".repeat(5) + "Last line")
    show(range, olderNotes() + last)
    compose.onNode(hasScrollToKeyAction()).performScrollToKey(last.id)
    val row = compose.onNodeWithText("Last line", substring = true)
    val bottom = row.assertIsDisplayed().getUnclippedBoundsInRoot().bottom
    row.performTouchInput { swipeLeft() }
    row.assertDoesNotExist()
    compose.onNodeWithText("Undo").performClick()
    assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isEqualTo(bottom)
  }

  @Test fun `deleting a partly scrolled long first note shows the next note from its start and Undo restores it`() {
    val longNote = note.copy(body = "Long note\n".repeat(60))
    val older = olderNotes()
    show(range, listOf(longNote) + older)
    val list = compose.onNode(hasScrollToKeyAction())
    list.performScrollToKey(longNote.id)
    val row = compose.onNodeWithText("Long note", substring = true)
    val top = row.getUnclippedBoundsInRoot().top
    list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
      check(scroll(0f, with(compose.density) { 240.dp.toPx() }))
    }
    assertThat(row.getUnclippedBoundsInRoot().top).isLessThan(top - 150.dp)

    row.performTouchInput { swipeLeft() }
    row.assertDoesNotExist()
    val next = compose.onNodeWithText(older.first().body)
    assertThat(next.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
    compose.onNodeWithText("Undo").performClick()
    assertThat(row.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
  }

  @Test fun `adding a note above the reader keeps the same note at the same position`() {
    val older = olderNotes()
    show(range, older)
    val list = compose.onNode(hasScrollToKeyAction())
    val reading = older[10]
    list.performScrollToKey(reading.id)
    val body = compose.onNodeWithText(reading.body, useUnmergedTree = true)
    val top = body.assertIsDisplayed().getUnclippedBoundsInRoot().top

    compose.runOnIdle { dao.notes.value = listOf(note) + older }

    assertThat(body.assertIsDisplayed().getUnclippedBoundsInRoot().top).isEqualTo(top)
    compose.onNodeWithText("Notes").assertIsNotDisplayed()
    compose.onNodeWithText("New note").assertIsDisplayed()
    list.performScrollToIndex(0)
    compose.onNodeWithText("Review this").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "en-w360dp-h240dp-land", fontScale = 2f)
  fun `a tall heading scrolls away to reveal the note in a short window`() {
    val across = NoteRange(SuraAyah(1, 7), range.end)
    show(across, note.copy(ranges = listOf(across)))
    val body = compose.onNodeWithText("Review this", useUnmergedTree = true)
    body.assertIsNotDisplayed()
    compose.onNodeWithText("New note").assertIsDisplayed()

    compose.onNode(hasScrollToKeyAction()).performScrollToKey(note.id)
    body.assertIsDisplayed()
    compose.onNodeWithText("New note").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "en-land")
  fun `the note stays inside side navigation and cutout insets`() {
    show(range, note)
    val body = compose.onNodeWithText("Review this", useUnmergedTree = true)
    val before = body.getUnclippedBoundsInRoot()
    compose.runOnIdle {
      val insets = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.navigationBars(), Insets.of(60, 0, 0, 0))
        .setInsets(WindowInsets.Type.displayCutout(), Insets.of(0, 0, 40, 0))
        .build()
      ShadowDialog.getLatestDialog().window!!.decorView.dispatchApplyWindowInsets(insets)
    }
    val after = body.getUnclippedBoundsInRoot()
    assertThat(after.left).isGreaterThan(before.left)
    assertThat(after.right).isLessThan(before.right)
  }

  @Test fun `new note stays visible under a long body and uses the original range`() {
    val body = "Line of text\n".repeat(60) + "Last line"
    show(range, note.copy(body = body))
    compose.onNodeWithText("Surah Al-Baqarah, Ayahs 33–35").assertIsDisplayed()
    assertThat(layoutFor("Last line").lineCount).isEqualTo(61)
    compose.onNodeWithText("New note").assertIsDisplayed().performClick()
    compose.runOnIdle {
      assertThat(added).containsExactly(range)
      assertThat(dismissals).isEqualTo(0)
    }
  }

  @Test fun `each paragraph follows its own direction and an exact match only shows the date`() {
    val body = "First paragraph\nالفقرة الثانية"
    show(range, note.copy(body = body))
    compose.onNodeWithText("2 hours ago").assertIsDisplayed()
    val layout = layoutFor("First paragraph")
    assertThat(layout.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Ltr)
    assertThat(layout.getParagraphDirection(layout.layoutInput.text.lastIndex)).isEqualTo(ResolvedTextDirection.Rtl)
    assertThat(layout.getLineLeft(0)).isLessThan(layout.getLineLeft(1))
  }

  @Test
  @Config(qualifiers = "ar-rEG")
  fun `Arabic UI uses local digits while English text aligns left`() {
    show(range, note)
    compose.onNodeWithText("Surah Al-Baqarah، الآيات ٣٣–٣٥").assertIsDisplayed()
    assertThat(layoutFor("Review this").getLineLeft(0)).isEqualTo(0f)
  }

  @Test fun `one back press dismisses an expanded sheet`() {
    show(range, note.copy(body = "Long note\n".repeat(40)))
    compose.onNodeWithText("New note").assertIsDisplayed()
    pressBack()
    compose.onNodeWithText("New note").assertDoesNotExist()
    compose.runOnIdle { assertThat(dismissals).isEqualTo(1) }
  }

  private fun pressBack() {
    compose.runOnIdle {
      val sheet = ShadowDialog.getLatestDialog()
      sheet.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK))
      sheet.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
    }
  }

  @Test fun `a note with several ranges names both ends across suras`() {
    val other = NoteRange(SuraAyah(1, 7), SuraAyah(2, 1))
    show(range, note.copy(ranges = listOf(other, range)))
    compose.onNodeWithText(
      "Surah Al-Fatihah, Ayah 7 – Surah Al-Baqarah, Ayah 1, Surah Al-Baqarah, Ayahs 33–35 · 2 hours ago"
    ).assertIsDisplayed()
  }

  private fun layoutFor(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(text, substring = true, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
        check(getLayout(results))
      }
    return results.single()
  }

  private fun olderNotes() = List(24) { index ->
    note.copy(id = "older-$index", body = "Earlier note $index", updatedAt = note.updatedAt - (index + 1).hours)
  }

  private fun show(selection: NoteRange, note: Note) = show(selection, listOf(note))

  private fun show(selection: NoteRange, notes: List<Note>) {
    dao.notes.value = notes
    val provider = object : QuranReadingActivityComponentProvider, QuranReadingActivityComponent, AyahNotesComponent {
      override fun provideQuranReadingActivityComponent() = this
      override fun inject(view: AyahNotesWrapper) {
        view.notesDao = dao
        view.appScope = AppCoroutineScope()
        view.quranNaming = FakeQuranNaming
      }
    }
    compose.runOnUiThread {
      compose.activity.setContentView(
        AyahNotesWrapper(
          compose.activity, provider, selection.start, selection.end,
          onOpenNote = opened::add,
          onAddNote = { start, end -> added += NoteRange(start, end) },
          onDismissed = { dismissals++ }
        )
      )
    }
  }

  private object FakeQuranNaming : QuranNaming {
    override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean): String {
      val name = listOf("Al-Fatihah", "Al-Baqarah")[sura - 1]
      return if (wantPrefix) "Surah $name" else name
    }

    override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = error("Unused")
    override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = error("Unused")
    override fun getSuraPageString(context: Context, page: Int) = error("Unused")
    override fun getPageSubtitle(context: Context, ayah: SuraAyah) = error("Unused")
  }
}
