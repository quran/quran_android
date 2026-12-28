package com.quran.mobile.feature.notes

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
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performCustomAccessibilityActionWithLabel
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.Lifecycle
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.darkOnTertiaryContainer
import com.quran.labs.androidquran.common.ui.core.darkTertiaryContainer
import com.quran.labs.androidquran.common.ui.core.displayTime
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
import kotlin.time.Instant
import androidx.appcompat.R as AppCompatR

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotesScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val events = mutableListOf<NotesEvent>()
  private var isCurrentTab by mutableStateOf(true)
  private val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  private val note = Note("example", "**Review** this", listOf(range), Clock.System.now() - 2.hours)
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
    var body by mutableStateOf("# Title\n#hashtag\n#1 first\n####### seven")
    compose.setContent { FormattedNoteText(body) }
    val text = layoutFor("Title").layoutInput.text
    assertThat(text.text).isEqualTo("Title #hashtag #1 first ####### seven")
    val heading = text.spanStyles.single { it.item.fontSize.isEm && it.start < it.end }
    assertThat(text.text.substring(heading.start, heading.end).trimEnd()).isEqualTo("Title")

    for (markers in listOf("#", "# ")) {
      compose.runOnIdle { body = markers }
      assertThat(layoutFor("#").layoutInput.text.text).isEqualTo(markers)
    }
  }

  @Test fun `a far match moves the preview and a near or sura-only match keeps its start`() {
    val body = "# Before\n" + "before ".repeat(90) + "remember _the_ **Signal** now" + " after".repeat(120)
    search = TextFieldState("signal")
    show(listOf(note.copy(body = body)))
    val layout = layoutFor("Signal now")
    val text = layout.layoutInput.text
    assertThat(text.text).startsWith("…remember the Signal now after")
    val highlight = text.spanStyles.single()
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("Signal")
    assertThat(highlight.end).isAtMost(layout.getLineEnd(1, visibleEnd = true))

    for (query in listOf("before", "Baqarah")) {
      compose.runOnIdle { search = TextFieldState(query) }
      assertThat(layoutFor("before before").layoutInput.text.text).startsWith("Before \u2068before")
    }
  }

  @Test
  @Config(qualifiers = "en-w360dp-h640dp")
  fun `a match that is already in view leaves the note's beginning in place`() {
    search = TextFieldState("tafsir")
    val body = "I want to come back to these ayahs next week and read about signal words in tafsir."
    show(listOf(note.copy(body = body)))
    assertThat(layoutFor("in tafsir.").layoutInput.text.text).isEqualTo(body)
    compose.runOnIdle { notes = listOf(note.copy(body = "Remember: $body")) }
    assertThat(layoutFor("in tafsir.").layoutInput.text.text).isEqualTo("…words in tafsir.")
  }

  @Test fun `list items are isolated with their numbers so mixed directions don't separate them`() {
    show(listOf(note.copy(body = "# Al-Ikhlas\n1. قل هو الله أحد\n2. الله الصمد")))
    assertThat(layoutFor("Al-Ikhlas").layoutInput.text.text)
      .isEqualTo("Al-Ikhlas \u20681. قل هو الله أحد\u2069 \u20682. الله الصمد\u2069")
  }

  @Test fun `the first line with letters sets the direction of the preview`() {
    show(listOf(note.copy(body = "2:255\nالله لا إله إلا هو\nThe greatest ayah")))
    val layout = layoutFor("2:255")
    assertThat(layout.layoutInput.text.text).isEqualTo("2:255 الله لا إله إلا هو \u2068The greatest ayah\u2069")
    assertThat(layout.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Rtl)
  }

  @Test fun `a preview starting at an isolated line takes that line's direction`() {
    search = TextFieldState("الصمد")
    show(listOf(note.copy(body = "Reflection ".repeat(40) + "wholeheartedness\nالصمد هو السيد")))
    val layout = layoutFor("الصمد هو")
    assertThat(layout.layoutInput.text.text).startsWith("…الصمد")
    assertThat(layout.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Rtl)
  }

  @Test
  @Config(qualifiers = "en-w360dp-h640dp", fontScale = 1.5f)
  fun `a match stays in view with large text and wide letters`() {
    search = TextFieldState("patience")
    show(emptyList())
    val english = "Remember to review the meaning of this verse and practice patience every day"
    for (body in listOf(english, "这是关于耐心的笔记，我想在下周的课程之前再次阅读这些经文 patience 然后讨论")) {
      compose.runOnIdle { notes = listOf(note.copy(body = body)) }
      val layout = layoutFor("patience ")
      val highlight = layout.layoutInput.text.spanStyles.single()
      assertThat(highlight.end).isAtMost(layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
    }
  }

  @Test
  @Config(qualifiers = "en-w360dp-h640dp", fontScale = 1.3f)
  fun `the title shows its ayah numbers with larger text`() {
    show(listOf(note.copy(ranges = listOf(NoteRange(SuraAyah(2, 255), SuraAyah(2, 257))))))
    assertThat(layoutFor("Surah Al-Baqarah, 255–257").isLineEllipsized(0)).isFalse()
  }

  @Test fun `a preview is plain text without Markdown or line breaks`() {
    show(listOf(note.copy(body = "## Title\n**Bold**, _italic_ and 2*3\n\n\n- Read\n- Listen<br>again")))
    val text = layoutFor("Title").layoutInput.text
    assertThat(text.text).isEqualTo("Title Bold, italic and 2*3 • Read • Listen again".isolated(6, 27, 34, 43))
    assertThat(text.spanStyles).isEmpty()
    assertThat(text.paragraphStyles).isEmpty()
  }

  @Test fun `every row is the same height`() {
    val bodies = listOf("Short", "# Heading", "- One\n- Two\n- Three\n- Four", "Review this ".repeat(800), "أراجع هذه الآيات ".repeat(40), "قَالَ يَا آدَمُ أَنْبِئْهُمْ", "اردو میں ایک نوٹ", "🌙 হিন্দী हिन्दी")
    val several = List(5) { NoteRange(SuraAyah(2, it + 1), SuraAyah(3, it + 1)) }
    show(emptyList())
    val heights = bodies.map { body ->
      compose.runOnIdle { notes = listOf(note.copy(id = body, body = body, ranges = if (body == "Short") several else note.ranges)) }
      compose.onNodeWithText("2 hours ago").fetchSemanticsNode().size.height
    }
    assertThat(heights.distinct()).hasSize(1)
  }

  @Test fun `a cut without spaces keeps the first character intact and highlights all the vowel marks`() {
    search = TextFieldState("صبر")
    show(listOf(note.copy(body = "بَ".repeat(200) + "صَبْرٌ")))
    val text = layoutFor("صَبْرٌ").layoutInput.text
    assertThat(text.text).startsWith("…بَ")
    val highlight = text.spanStyles.single { it.item.background != Color.Unspecified }
    assertThat(text.text.substring(highlight.start, highlight.end)).isEqualTo("صَبْرٌ")

    compose.runOnIdle { notes = listOf(note.copy(body = "🌙".repeat(200) + "صَبْرٌ")) }
    assertThat(layoutFor("صَبْرٌ").layoutInput.text.text).startsWith("…🌙")
  }

  @Test fun `matches across Markdown are marked and clear with the query`() {
    search = TextFieldState("sabr and")
    show(listOf(note.copy(body = "Read **Ṣabr** and sabr and")))
    val text = layoutFor("Read Ṣabr").layoutInput.text
    assertThat(text.text).isEqualTo("Read Ṣabr and sabr and")
    assertThat(text.spanStyles.map { it.start until it.end }).containsExactly(5..12, 14..21).inOrder()
    assertThat(text.spanStyles.map { it.item.background }.distinct()).containsExactly(lightTertiaryContainer)

    compose.runOnIdle { search = TextFieldState() }
    assertThat(layoutFor("Read Ṣabr").layoutInput.text.spanStyles).isEmpty()
  }

  @Test
  @Config(sdk = [33], qualifiers = "en-night")
  fun `selected list matches use displayed offsets after markers and earlier Markdown`() {
    search = TextFieldState("listen")
    show(listOf(note.copy(body = "- **Read**\n- Listen\n- Listen")), selectedIds = setOf(note.id))
    val text = layoutFor("• Read").layoutInput.text
    assertThat(text.text).isEqualTo("• Read • Listen • Listen".isolated(7, 16))
    assertThat(text.spanStyles.map { text.text.substring(it.start, it.end) }).containsExactly("Listen", "Listen")
    for (span in text.spanStyles) {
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
    val state = NotesState(listOf(note), search = TextFieldState("Review"), eventSink = events::add)
    var visible = false
    val keyboard = object : SoftwareKeyboardController {
      override fun show() { visible = true }
      override fun hide() { visible = false }
    }
    compose.setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) {
        QuranTheme {
          NotesScreen(state, PreviewQuranNaming)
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
      search = TextFieldState(query),
      query = query,
      noMatches = true,
      eventSink = events::add
    )
    compose.setContent {
      QuranTheme {
        NotesScreen(state, PreviewQuranNaming)
      }
    }
    val title = layoutFor("No notes match")
    assertThat(title.layoutInput.text.text).isEqualTo("No notes match “\u2068$query\u2069”")
    assertThat(title.lineCount).isEqualTo(3)
    assertThat(title.isLineEllipsized(2)).isTrue()
  }

  @Test fun `a right-to-left query starts at the far edge of the field`() {
    val state = NotesState(listOf(note), search = TextFieldState("الأعراف"), eventSink = events::add)
    compose.setContent {
      QuranTheme {
        NotesScreen(state, PreviewQuranNaming)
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
      .assertTextEquals("Surah Al-Baqarah, 33–35", "Review this", "2 hours ago")
      .assertContentDescriptionEquals("Surah Al-Baqarah, Ayahs 33–35")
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
          NotesScreen(NotesState(listOf(note), eventSink = events::add), PreviewQuranNaming)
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

  @Test fun `a tap on a time makes every time exact until the tab is left`() {
    val older = note.copy(id = "older", updatedAt = note.updatedAt - 1.hours)
    show(listOf(note, older))
    val exact = listOf(note, older).map { displayTime(compose.activity, it.updatedAt, isExact = true) }

    time("2 hours ago").performTouchInput { click() }
    exact.forEach { time(it).assertIsDisplayed() }
    time(exact[0]).performTouchInput { click() }
    time("3 hours ago").assertIsDisplayed().performTouchInput { click() }
    compose.runOnIdle { isCurrentTab = false }
    time("3 hours ago").assertIsDisplayed()

    compose.runOnIdle { isCurrentTab = true }
    time("3 hours ago").performTouchInput { click() }
    time(exact[1]).assertIsDisplayed()
    compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    time("3 hours ago").assertIsDisplayed()
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @OptIn(ExperimentalTestApi::class)
  @Test fun `the clickable row can switch the times for screen readers`() {
    show(listOf(note))
    val row = compose.onNodeWithText("Review this")
    row.performCustomAccessibilityActionWithLabel("Show exact times")
    row.assertTextEquals("Surah Al-Baqarah, 33–35", "Review this", displayTime(compose.activity, note.updatedAt, true))
    row.performCustomAccessibilityActionWithLabel("Show relative times")
    row.assertTextEquals("Surah Al-Baqarah, 33–35", "Review this", "2 hours ago")
  }

  @Test fun `a long press on a time selects the note, and so does a tap while selecting`() {
    var selected by mutableStateOf(emptySet<String>())
    compose.setContent {
      QuranTheme {
        NotesScreen(NotesState(listOf(note), selectedIds = selected, eventSink = events::add), PreviewQuranNaming)
      }
    }
    time("2 hours ago").performTouchInput { longClick() }
    compose.runOnIdle { selected = setOf("another") }
    time("2 hours ago").performTouchInput { click() }
    time("2 hours ago").assertIsDisplayed()
    compose.runOnIdle {
      assertThat(events).containsExactly(NotesEvent.LongPress(note.id), NotesEvent.Tap(note.id)).inOrder()
    }
  }

  @Test fun `a tap on the text right above a time opens the note`() {
    show(listOf(note.copy(body = "Review this ".repeat(20))))
    val time = time("2 hours ago").fetchSemanticsNode().boundsInRoot
    compose.onRoot().performTouchInput { click(Offset(time.left + 10.dp.toPx(), time.top - 9.dp.toPx())) }
    time("2 hours ago").assertIsDisplayed()
    compose.onRoot().performTouchInput { click(Offset(time.left + 10.dp.toPx(), time.bottom + 6.dp.toPx())) }
    time("2 hours ago").assertDoesNotExist()
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.Tap(note.id)) }
  }

  @Test
  @Config(qualifiers = "en-w360dp-h640dp", fontScale = 2f)
  fun `an exact time is not cut off with large text`() {
    val old = note.copy(updatedAt = Instant.parse("2024-12-25T22:05:00Z"))
    show(listOf(old))
    val relative = time(displayTime(compose.activity, old.updatedAt, isExact = false))
    val oneLine = relative.fetchSemanticsNode().size.height
    relative.performTouchInput { click() }
    val exact = time(displayTime(compose.activity, old.updatedAt, isExact = true))
    assertThat(exact.fetchSemanticsNode().size.height).isAtLeast(oneLine * 3 / 2)
  }

  private fun time(text: String) = compose.onNodeWithText(text, useUnmergedTree = true)

  @Test fun `recomposing a dismissed row before removal sends only one delete`() {
    show(listOf(note))
    compose.onNodeWithText("Review this").performTouchInput { swipeLeft() }
    compose.runOnIdle { notes = listOf(note.copy(body = "An edit")) }
    compose.runOnIdle { assertThat(events).containsExactly(NotesEvent.DeleteNote(note.id)) }
  }

  @Test fun `a long note and a long title are ellipsized`() {
    val ranges = List(5) { NoteRange(SuraAyah(2, it + 1), SuraAyah(3, it + 1)) }
    show(listOf(note.copy(body = "Review this ".repeat(830), ranges = ranges)))
    val body = layoutFor("Review this")
    assertThat(body.layoutInput.text.length).isLessThan(1000)
    assertThat(body.lineCount).isEqualTo(2)
    assertThat(body.isLineEllipsized(1)).isTrue()
    val title = layoutFor("Surah Al-Baqarah")
    assertThat(title.lineCount).isEqualTo(1)
    assertThat(title.isLineEllipsized(0)).isTrue()
  }

  @Test fun `nested Arabic items use decimal numbers and stay right to left`() {
    compose.setContent { FormattedNoteText("1. الأول\n   1. مثال\n   1. آخر") }
    val layout = layoutFor("مثال")
    val text = layout.layoutInput.text.text
    assertThat(text.substring(layout.getLineStart(1), layout.getLineEnd(1)).trimEnd()).isEqualTo("1. مثال")
    assertThat(text.substring(layout.getLineStart(2))).isEqualTo("2. آخر")
    assertThat(layout.getParagraphDirection(layout.getLineStart(1))).isEqualTo(ResolvedTextDirection.Rtl)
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
  fun `large text in landscape keeps both actions and follows the direction of the note`() {
    show(listOf(note, note.copy(id = "arabic", body = "مراجعة")))
    compose.onAllNodesWithContentDescription("الانتقال إلى الآية").onFirst().assertIsDisplayed().performClick()
    compose.onNodeWithText("Review this").assertHasClickAction()
    assertThat(layoutFor("Review this").getLineLeft(0)).isEqualTo(0f)
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(1)
    assertThat(layoutFor("مراجعة").getLineLeft(0)).isGreaterThan(100f)
  }

  /** Marks the lines after the first, given where each starts, as the preview does. */
  private fun String.isolated(vararg starts: Int) = starts.foldIndexed(take(starts[0])) { index, text, start ->
    val line = substring(start, starts.getOrElse(index + 1) { length }).trimEnd()
    (if (index == 0) text else "$text ") + "\u2068$line\u2069"
  }

  private fun layoutFor(text: String): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    compose.onNodeWithText(text, substring = true, useUnmergedTree = true)
      .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout -> check(getLayout(results)) }
    return results.single()
  }

  private fun show(initial: List<Note>?, selectedIds: Set<String> = emptySet()) {
    notes = initial
    compose.setContent {
      QuranTheme {
        val state = NotesState(
          notes,
          search = search,
          query = search.text.toString(),
          selectedIds = selectedIds,
          eventSink = events::add
        )
        NotesScreen(state, PreviewQuranNaming, isCurrentTab)
      }
    }
  }
}
