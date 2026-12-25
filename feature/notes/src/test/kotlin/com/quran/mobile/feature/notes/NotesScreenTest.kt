package com.quran.mobile.feature.notes

import android.graphics.Typeface
import androidx.activity.ComponentActivity
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.darkOnTertiaryContainer
import com.quran.labs.androidquran.common.ui.core.darkTertiaryContainer
import com.quran.labs.androidquran.common.ui.core.lightTertiaryContainer
import com.quran.mobile.feature.notes.presenter.NotesEvent
import com.quran.mobile.feature.notes.presenter.NotesState
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import androidx.appcompat.R as AppCompatR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotesScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val events = mutableListOf<NotesEvent>()
  private val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  private val note = Note("example", "**Review** this", listOf(range), Clock.System.now() - 2.hours)
  private val verse = "قَالَ يَا آدَمُ أَنْبِئْهُمْ بِأَسْمَائِهِمْ"
  private var notes by mutableStateOf<List<Note>?>(null)
  private var search by mutableStateOf(TextFieldState())

  @Test fun `each heading level is bold at its note size`() {
    val body = (1..6).joinToString("\n") { "#".repeat(it) + " Title$it" }
    compose.setContent { FormattedNoteText(body) }
    val text = layoutFor("Title1").layoutInput.text
    assertThat(text.text).doesNotContain("#")
    listOf(1.4.em, 1.25.em, 1.15.em, 1.05.em, 1.em, 1.em).forEachIndexed { index, size ->
      val start = text.text.indexOf("Title${index + 1}")
      val heading = text.spanStyles.single { it.start <= start && it.end > start && it.item.fontSize.isEm }
      assertThat(heading.item.fontSize).isEqualTo(size)
      assertThat(heading.item.fontWeight).isEqualTo(FontWeight.Bold)
    }
  }

  @Test fun `heading markers need a space and stop at six hashes`() {
    show(listOf(note.copy(body = "# Title\n#hashtag\n#1 first\n####### seven")))
    val text = layoutFor("Title").layoutInput.text
    assertThat(text.text).isEqualTo("Title #hashtag #1 first ####### seven")
    val heading = text.spanStyles.single { it.item.fontSize.isEm && it.start < it.end }
    assertThat(text.text.substring(heading.start, heading.end).trimEnd()).isEqualTo("Title")

    for (body in listOf("#", "# ")) {
      compose.runOnIdle { notes = listOf(note.copy(body = body)) }
      assertThat(layoutFor("#").layoutInput.text.text).isEqualTo(body)
    }
  }

  @Test fun `a preview starting at a heading or the paragraph after it highlights only the match`() {
    val body = "First\nSecond\nThird\n## Title here\nBody below"
    search = TextFieldState("title")
    show(listOf(note.copy(body = body)))
    val title = layoutFor("Title here").layoutInput.text
    assertThat(title.text).startsWith("…Title here")
    val heading = title.spanStyles.single { it.item.fontSize == 1.25.em && it.start < it.end }
    assertThat(title.text.substring(heading.start, heading.end).trimEnd()).isEqualTo("…Title here")
    val match = title.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(title.text.substring(match.start, match.end)).isEqualTo("Title")

    compose.runOnIdle { search = TextFieldState("below") }
    val after = layoutFor("Body below").layoutInput.text
    assertThat(after.text).isEqualTo("…Body below")
    assertThat(after.spanStyles.filter { it.item.fontSize.isEm }).isEmpty()
    val highlight = after.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(after.text.substring(highlight.start, highlight.end)).isEqualTo("below")
  }

  @Test fun `a search preview inside a clipped heading keeps emphasis and highlight`() {
    val body = "# " + "before ".repeat(90) + "remember _the_ **Signal** now" + " after".repeat(120)
    search = TextFieldState("signal")
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("Signal now")
    val text = layout.layoutInput.text
    assertThat(text.text).startsWith("…before remember the Signal now")
    assertThat(text.text).endsWith("…")
    val highlight = text.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("Signal")
    assertThat(highlight.end).isAtMost(layout.getLineEnd(2, visibleEnd = true))
    val italic = text.spanStyles.single { it.item.fontStyle == FontStyle.Italic }
    assertThat(text.text.substring(italic.start, italic.end)).isEqualTo("the")
    assertThat(text.spanStyles.any {
      it.start <= highlight.start && it.end >= highlight.end &&
        it.item.fontSize == 1.4.em && it.item.fontWeight == FontWeight.Bold
    }).isTrue()
  }

  @Test fun `a match after a heading long enough to wrap stays visible`() {
    search = TextFieldState("signal")
    show(emptyList())
    val bodies = listOf("# " + "before ".repeat(11) + "Signal now", "# Remember the Day of Judgment\nReflection\nSignal")
    for (body in bodies) {
      compose.runOnIdle { notes = listOf(note.copy(body = body)) }
      val layout = layoutFor("Signal")
      val highlight = layout.layoutInput.text.spanStyles.single { it.item.background != Color.Unspecified }
      assertThat(highlight.end).isAtMost(layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }
  }

  @Test fun `a far match moves the preview but the first match on a short third line leaves it intact`() {
    val body = "First\nSecond\nThird target\nFourth\nFifth\nLast target\nNext\nMore\nOverflow\nHidden"
    search = TextFieldState("last")
    show(listOf(note.copy(body = body)))
    val far = layoutFor("Last target").layoutInput.text
    assertThat(far.text).startsWith("…Last target")
    assertThat(far.text).endsWith("Overflow")
    assertThat(far.spanStyles.filter { it.item.background != Color.Unspecified }.map { it.start until it.end })
      .containsExactly(1..4)

    compose.runOnIdle { search = TextFieldState("target") }
    val early = layoutFor("Third target")
    assertThat(early.layoutInput.text.text).startsWith("First")
    assertThat(early.layoutInput.text.text.substring(early.getLineStart(2))).startsWith("Third target")
    assertThat(early.layoutInput.text.text).endsWith("Fourth")
  }

  @Test fun `a deep match keeps whole words and the remaining bold and italic spans`() {
    search = TextFieldState("signal")
    val body = "**" + "before ".repeat(90) + "remember _the_ Signal now**" + " after".repeat(120)
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("Signal now")
    val text = layout.layoutInput.text
    assertThat(text.text).startsWith("…before before remember the Signal now after")
    assertThat(text.text).endsWith("…")
    assertThat(text.length).isAtMost(514)
    val highlight = text.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("Signal")
    assertThat(highlight.end).isAtMost(layout.getLineEnd(2, visibleEnd = true))
    assertThat(text.spanStyles.any {
      it.item.fontWeight == FontWeight.Bold && it.start <= highlight.start && it.end >= highlight.end
    }).isTrue()
    val italic = text.spanStyles.single { it.item.fontStyle == FontStyle.Italic }
    assertThat(text.text.substring(italic.start, italic.end)).isEqualTo("the")
  }

  @Test fun `the estimate rounds each preceding paragraph up and a sura-only query restores the start`() {
    val line = "i".repeat(30)
    search = TextFieldState("signal")
    show(listOf(note.copy(body = "$line\nSecond\nSignal here")))
    assertThat(layoutFor("Signal here").layoutInput.text.text).startsWith(line)
    compose.runOnIdle { notes = listOf(note.copy(body = "${line}i\nSecond\nSignal here")) }
    assertThat(layoutFor("Signal here").layoutInput.text.text).isEqualTo("…Signal here")
    compose.runOnIdle { search = TextFieldState("Baqarah") }
    assertThat(layoutFor("Signal here").layoutInput.text.text).startsWith(line)
  }

  @Test fun `a preview starting at the seventh nested item keeps its number and level`() {
    search = TextFieldState("seventh")
    val body = "1. Root\n" + "   1. Child\n".repeat(6) + "   1. Seventh\n   1. Eighth\n2. End"
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("Seventh")
    val text = layout.layoutInput.text
    assertThat(text.text).startsWith("7. …Seventh")
    assertThat(text.text.substring(layout.getLineStart(1))).startsWith("8. Eighth")
    val indents = text.paragraphStyles.map { checkNotNull(it.item.textIndent).restLine.value }
    assertThat(indents[0]).isGreaterThan(indents[2])
    val highlight = text.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("Seventh")
  }

  @Test fun `a cut without spaces keeps the first character intact and highlights all the vowel marks`() {
    search = TextFieldState("صبر")
    show(listOf(note.copy(body = "بَ".repeat(65) + "وصَبْرٌ")))
    val text = layoutFor("صَبْرٌ").layoutInput.text
    assertThat(text.text).startsWith("…بَ")
    val highlight = text.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("صَبْرٌ")

    compose.runOnIdle { notes = listOf(note.copy(body = "🌙".repeat(65) + "وصَبْرٌ")) }
    assertThat(layoutFor("صَبْرٌ").layoutInput.text.text).startsWith("…🌙")
  }

  @Test fun `matches across Markdown are marked without changing its bold and clear with the query`() {
    search = TextFieldState("sabr and")
    show(listOf(note.copy(body = "Read **Ṣabr** and sabr and")))
    val text = layoutFor("Read Ṣabr").layoutInput.text
    assertThat(text.text).isEqualTo("Read Ṣabr and sabr and")
    val highlights = text.spanStyles.filter { it.item.background != Color.Unspecified }
    assertThat(highlights.map { it.start until it.end }).containsExactly(5..12, 14..21).inOrder()
    val bold = text.spanStyles.filter { it.item.fontWeight != null }
    assertThat(bold.map { it.start until it.end to it.item.fontWeight }).containsExactly(5..8 to FontWeight.Bold)
    assertThat(highlights.map { it.item.background }.distinct()).containsExactly(lightTertiaryContainer)

    compose.runOnIdle { search = TextFieldState() }
    val cleared = layoutFor("Read Ṣabr").layoutInput.text
    assertThat(cleared.spanStyles.filter { it.item.background != Color.Unspecified }).isEmpty()
  }

  @Test
  @Config(sdk = [33], qualifiers = "en-night")
  fun `selected list matches use displayed offsets after markers and earlier Markdown`() {
    search = TextFieldState("listen")
    show(listOf(note.copy(body = "- **Read**\n- Listen\n- Listen")), selectedIds = setOf(note.id))
    val layout = layoutFor("• Read")
    val text = layout.layoutInput.text
    val highlights = text.spanStyles.filter { it.item.background != Color.Unspecified }
    assertThat(highlights.map { it.start }).containsExactly(layout.getLineStart(1) + 2, layout.getLineStart(2) + 2)
      .inOrder()
    for (span in highlights) {
      assertThat(text.text.substring(span.start, span.end)).isEqualTo("Listen")
      assertThat(span.item.background).isEqualTo(darkTertiaryContainer)
      assertThat(span.item.color).isEqualTo(darkOnTertiaryContainer)
    }
  }

  @Test fun `switching to a sura-only match leaves both the body and the sura name plain`() {
    search = TextFieldState("review")
    show(listOf(note))
    fun backgrounds(text: String) = layoutFor(text).layoutInput.text.spanStyles
      .filter { it.item.background != Color.Unspecified }
    assertThat(backgrounds("Review this")).hasSize(1)
    compose.runOnIdle { search = TextFieldState("Baqarah") }
    assertThat(backgrounds("Review this")).isEmpty()
    assertThat(backgrounds("Surah Al-Baqarah")).isEmpty()
  }

  @Test fun `Clear shows the keyboard again and the Search action hides it`() {
    val state = NotesState(listOf(note), emptyMap(), search = TextFieldState("Review"), eventSink = events::add)
    var visible = false
    val keyboard = object : SoftwareKeyboardController {
      override fun show() { visible = true }
      override fun hide() { visible = false }
    }
    compose.setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
        QuranTheme {
          NotesScreen(state, PreviewQuranNaming) { Typeface.SERIF }
        }
      }
    }
    val label = compose.activity.getString(AppCompatR.string.abc_searchview_description_clear)
    compose.onNodeWithContentDescription(label).performClick()
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.ClearSearch) }
    val field = compose.onNode(hasSetTextAction()).assertIsFocused()
    compose.runOnIdle { assertThat(visible).isTrue() }
    field.performImeAction()
    compose.runOnIdle { assertThat(visible).isFalse() }
  }

  @Test fun `a long query is isolated and ellipsized in the empty results title`() {
    val query = "مراجعة ".repeat(80)
    val state = NotesState(
      notes = emptyList(),
      arabicText = emptyMap(),
      search = TextFieldState(query),
      query = query,
      noMatches = true,
      eventSink = events::add
    )
    compose.setContent {
      QuranTheme {
        NotesScreen(state, PreviewQuranNaming) { Typeface.SERIF }
      }
    }
    val title = layoutFor("No notes match")
    assertThat(title.layoutInput.text.text).isEqualTo("No notes match “\u2068$query\u2069”")
    assertThat(title.lineCount).isEqualTo(3)
    assertThat(title.isLineEllipsized(2)).isTrue()
  }

  @Test fun `a right-to-left query starts at the far edge of the field`() {
    val state = NotesState(listOf(note), emptyMap(), search = TextFieldState("الأعراف"), eventSink = events::add)
    compose.setContent {
      QuranTheme {
        NotesScreen(state, PreviewQuranNaming) { Typeface.SERIF }
      }
    }
    val field = compose.onNode(hasSetTextAction())
    val results = mutableListOf<TextLayoutResult>()
    field.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(results) }
    val width = field.fetchSemanticsNode().size.width - with(compose.density) { 56.dp.toPx() }
    assertThat(results.single().getLineRight(0)).isWithin(4f).of(width)
  }

  @Test fun `the search bar keeps touches from the notes scrolled behind it`() {
    show(List(20) { note.copy(id = "$it") })
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
    compose.onRoot().performTouchInput { swipe(Offset(right - 2.dp.toPx(), 28.dp.toPx()), Offset(40.dp.toPx(), 28.dp.toPx())) }
    compose.onRoot().performTouchInput { click(Offset(32.dp.toPx(), 28.dp.toPx())) }
    compose.onNode(hasSetTextAction()).assertIsFocused()
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test fun `the selection bar keeps touches from the notes scrolled behind it`() {
    show(List(20) { note.copy(id = "$it") }, selectedIds = setOf("5"))
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(5)
    compose.onNodeWithText("1 selected").performTouchInput { click() }
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test fun `deeply nested quotes and lists still show if the parser runs out of stack`() {
    show(emptyList())
    for (marker in listOf("> ", "- ")) {
      compose.runOnIdle { notes = listOf(note.copy(id = marker, body = marker.repeat(4800) + "hello")) }
      val shown = hasText("hello", substring = true) or hasText(marker.repeat(20), substring = true)
      compose.onNode(shown).assertIsDisplayed()
    }
  }

  @Test fun `the row merges its text for accessibility and the book is separately clickable`() {
    show(listOf(note))
    compose.onNodeWithText("Review this")
      .assertHasClickAction()
      .assertTextEquals("Surah Al-Baqarah, Ayahs 33–35", "Page 6, Juz' 1", verse, "Review this", "2 hours ago")
    compose.onNodeWithText("Review this", useUnmergedTree = true).performTouchInput { click() }
    compose.onNodeWithContentDescription("Go to ayah").assertHasClickAction().performClick()
    compose.runOnIdle {
      assertThat(events).containsExactly(NotesEvent.Tap(note.id), NotesEvent.OpenAyah(range.start)).inOrder()
    }
  }

  @Test fun `a start to end swipe and a short slow drag leave the note in place`() {
    show(listOf(note))
    val row = compose.onNodeWithText("Review this")
    row.performTouchInput { swipeRight() }
    row.performTouchInput {
      down(center)
      moveBy(Offset(-width * 0.3f, 0f))
      advanceEventTime(200)
      up()
    }
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test
  @Config(qualifiers = "ar-rEG")
  fun `an Arabic layout deletes only on a rightward swipe`() {
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        QuranTheme {
          NotesScreen(NotesState(listOf(note), emptyMap(), eventSink = events::add), PreviewQuranNaming) { Typeface.SERIF }
        }
      }
    }
    val row = compose.onNodeWithText("Review this")
    row.performTouchInput { swipeLeft() }
    compose.runOnIdle { assertThat(events).isEmpty() }
    row.performTouchInput { swipeRight() }
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.DeleteNote(note.id)) }
  }

  @OptIn(ExperimentalTestApi::class)
  @Test fun `the clickable row has a Delete accessibility action`() {
    show(listOf(note))
    compose.onNodeWithText("Review this").assertHasClickAction().performCustomAccessibilityActionWithLabel("Delete")
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.DeleteNote(note.id)) }
  }

  @Test fun `recomposing a dismissed row before removal sends only one delete`() {
    show(listOf(note))
    compose.onNodeWithText("Review this").performTouchInput { swipeLeft() }
    compose.runOnIdle { notes = listOf(note.copy(body = "An edit")) }
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.DeleteNote(note.id)) }
  }

  @Test fun `long verse text is ellipsized after two lines`() {
    show(listOf(note), "$verse ٣٣ ".repeat(10))
    val layout = layoutFor(verse)
    assertThat(layout.lineCount).isEqualTo(2)
    assertThat(layout.isLineEllipsized(1)).isTrue()
  }

  @Test fun `a long bold paragraph is formatted and ellipsized after three lines`() {
    show(listOf(note.copy(body = "**" + "Review this ".repeat(830) + "end**")))
    val layout = layoutFor("Review this")
    val text = layout.layoutInput.text
    assertThat(text.length).isLessThan(1000)
    assertThat(text.text).doesNotContain("*")
    assertThat(text.spanStyles.any { it.item.fontWeight == FontWeight.Bold }).isTrue()
    assertThat(layout.lineCount).isEqualTo(3)
    assertThat(layout.isLineEllipsized(2)).isTrue()
  }

  @Test fun `a preview honors emphasis closed beyond the visible lines`() {
    val body = "**first" + "\nnext".repeat(7) + "**"
    show(listOf(note.copy(body = body)))
    val text = layoutFor("first").layoutInput.text
    assertThat(text.text).startsWith("first")
    assertThat(text.spanStyles.any { it.start == 0 && it.item.fontWeight == FontWeight.Bold }).isTrue()
  }

  @Test fun `a preview keeps text after collapsed blank lines`() {
    show(listOf(note.copy(body = "First" + "\n".repeat(7) + "After")))
    val layout = layoutFor("First")
    assertThat(layout.layoutInput.text.text.substring(layout.getLineStart(2))).isEqualTo("After")
  }

  @Test fun `a preview keeps only one block of overflow when a single line contains many breaks`() {
    val body = "First<br>Second<br>Third<br>Fourth" + "<br>".repeat(2400) + "Last"
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("First")
    assertThat(layout.lineCount).isEqualTo(3)
    assertThat(layout.layoutInput.text.text).endsWith("Fourth")
  }

  @Test fun `a long preview keeps literal asterisks and an unclosed bold marker`() {
    val body = "2*3 and **unfinished " + "again ".repeat(1000)
    show(listOf(note.copy(body = "**First**\n$body")))
    val layout = layoutFor("unfinished")
    val second = layout.layoutInput.text.text.substring(layout.getLineStart(1))
    assertThat(second).isEqualTo(body.take(512) + "…")
  }

  @Test fun `nested Arabic items use decimal numbers and stay right to left`() {
    show(listOf(note.copy(body = "1. الأول\n   1. مثال\n   1. آخر")))
    val layout = layoutFor("مثال")
    val text = layout.layoutInput.text.text
    assertThat(text.substring(layout.getLineStart(1), layout.getLineEnd(1)).trimEnd()).isEqualTo("1. مثال")
    assertThat(text.substring(layout.getLineStart(2))).isEqualTo("2. آخر")
    assertThat(layout.getParagraphDirection(layout.getLineStart(1))).isEqualTo(ResolvedTextDirection.Rtl)
  }

  @Test fun `a Markdown list also stops at three lines`() {
    val body = "- **Read**\n- Listen\n- Repeat\n" + "- Review\n".repeat(1000)
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("Read")
    assertThat(layout.lineCount).isEqualTo(3)
    val text = layout.layoutInput.text.text
    assertThat(text.length).isLessThan(100)
    assertThat(text.substring(layout.getLineStart(0), layout.getLineEnd(0)).trimEnd()).isEqualTo("• Read")
    assertThat(text.substring(layout.getLineStart(2))).startsWith("• Repeat")
  }

  @Test fun `empty state waits for the load and replaces the last note`() {
    show(null)
    val title = compose.onNodeWithText("No notes yet")
    val hint = compose.onNodeWithText("Press and hold an ayah while reading, then tap Add note.")
    title.assertDoesNotExist()
    hint.assertDoesNotExist()
    compose.runOnIdle { notes = listOf(note) }
    compose.onNodeWithText("Review this").assertIsDisplayed()
    title.assertDoesNotExist()
    compose.runOnIdle { notes = emptyList() }
    compose.onNodeWithText("Review this").assertDoesNotExist()
    title.assertIsDisplayed()
    hint.assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "ar-rEG-w640dp-h320dp-land", fontScale = 2f)
  fun `large text in landscape keeps both actions and follows each paragraph direction`() {
    show(listOf(note.copy(body = "Review\nمراجعة")))
    compose.onNodeWithContentDescription("الانتقال إلى الآية").assertIsDisplayed().performClick()
    compose.onNodeWithText("Review", substring = true, useUnmergedTree = true).performScrollTo()
    val body = layoutFor("Review")
    assertThat(body.getLineLeft(0)).isEqualTo(0f)
    assertThat(body.getLineLeft(1)).isGreaterThan(0f)
    val arabic = layoutFor(verse)
    assertThat(arabic.lineCount).isEqualTo(1)
    assertThat(arabic.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Rtl)
    val input = arabic.layoutInput
    assertThat(input.fontFamilyResolver.resolve(input.style.fontFamily).value).isEqualTo(Typeface.SERIF)
    assertThat(input.style.platformStyle?.paragraphStyle?.includeFontPadding).isTrue()
  }

  private fun layoutFor(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(text, substring = true, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout -> check(getLayout(results)) }
    return results.single()
  }

  private fun show(initial: List<Note>?, verseText: String = verse, selectedIds: Set<String> = emptySet()) {
    notes = initial
    compose.setContent {
      QuranTheme {
        val state = NotesState(
          notes, mapOf(note.ranges to verseText),
          search = search,
          query = search.text.toString(),
          selectedIds = selectedIds,
          eventSink = events::add
        )
        NotesScreen(state, PreviewQuranNaming) { Typeface.SERIF }
      }
    }
  }
}
