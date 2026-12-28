package com.quran.mobile.feature.notes

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Insets
import android.graphics.Typeface
import android.text.InputType
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.SoftwareKeyboardController
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.doubleClick
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.NotesDao
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteBodyException
import com.quran.data.model.note.NoteRange
import com.quran.data.source.ArabicShareTextSource
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.displayTime
import com.quran.mobile.feature.notes.presenter.rememberNoteEditorPresenter
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import com.quran.mobile.feature.notes.state.NoteEditorResult
import com.quran.mobile.feature.notes.state.NoteEditorState
import com.quran.mobile.feature.notes.state.NoteEditorTarget
import com.quran.page.common.data.UthmaniTypefaceProvider
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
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
class NoteEditorScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val data = EditorData()
  private val preview = "${data.ayah} ٣٣ وَإِذْ قُلْنَا لِلْمَلَائِكَةِ ٣٤ وَقُلْنَا يَا آدَمُ ٣٥"
  private val existing = NoteEditorTarget.Existing(data.note.id)
  private val reading = existing.copy(startReading = true)
  private val field get() = compose.onNode(hasSetTextAction())
  private val save get() = compose.onNodeWithText("Save")
  private val delete get() = compose.onNodeWithContentDescription("Delete note")
  private var result: NoteEditorResult? = null
  private val keyboard = object : SoftwareKeyboardController {
    var requests = 0
    override fun show() { requests++ }
    override fun hide() = Unit
  }

  @Test fun `reading renders Markdown and Edit opens the original text at the end for an exact save`() {
    val body = "**Review** this\n- First\n- _Second_"
    data.note = data.note.copy(body = body)
    show(reading)
    compose.onNodeWithText("Surah Al-Baqarah, Ayahs 33–35").assertIsDisplayed()
    compose.onNodeWithText("Edited 2 hours ago").assertIsDisplayed()
    compose.onNodeWithText(preview).assertIsDisplayed()
    val up = compose.onNodeWithContentDescription(
      compose.activity.getString(AppCompatR.string.abc_action_bar_up_description)
    )
    up.assertIsDisplayed()
    field.assertDoesNotExist()
    save.assertDoesNotExist()
    val rendered = compose.onNodeWithText("Review this", substring = true)
      .assertIsDisplayed().textLayout().layoutInput.text
    assertThat(rendered.text).doesNotContain("*")
    assertThat(rendered.spanStyles.any { it.start == 0 && it.item.fontWeight == FontWeight.Bold }).isTrue()

    compose.onNodeWithText("Edit").performClick()
    up.assertDoesNotExist()
    compose.onNodeWithContentDescription("Close").assertIsDisplayed()
    save.assertIsNotEnabled()
    field.assertIsFocused().assertTextEquals(body).performTextInput(" **now**  ")
    save.assertIsEnabled().performClick()
    compose.runOnIdle {
      assertThat(data.updated).isEqualTo(data.note.id to "$body **now**  ")
      assertThat(result).isEqualTo(NoteEditorResult.Closed)
    }
  }

  @Test fun `a tap on the edited time shows the exact one`() {
    show(reading)
    compose.onNodeWithText("Edited 2 hours ago").performClick()
    val exact = displayTime(compose.activity, data.note.updatedAt, isExact = true)
    compose.onNodeWithText("Edited $exact").assertIsDisplayed().performClick()
    compose.onNodeWithText("Edited 2 hours ago").assertIsDisplayed()
  }

  @Test fun `reading follows the latest text ranges and date until Edit`() {
    show(reading)
    compose.onNodeWithText("First note").assertIsDisplayed()
    val updated = data.note.copy(
      body = "**New** version",
      ranges = listOf(NoteRange(data.range.start, data.range.start)),
      updatedAt = Clock.System.now() - 5.hours
    )
    compose.runOnIdle { data.note = updated }
    compose.onNodeWithText("New version").assertIsDisplayed()
    compose.onNodeWithText("Surah Al-Baqarah, Ayah 33").assertIsDisplayed()
    compose.onNodeWithText(data.ayah).assertIsDisplayed()
    compose.onNodeWithText("Edited 5 hours ago").assertIsDisplayed()
    compose.onNodeWithText("Edit").performClick()
    field.assertTextEquals(updated.body).performTextInput(" local")
    compose.runOnIdle { data.note = data.note.copy(body = "Later change") }
    field.assertTextEquals("${updated.body} local")
    save.assertIsEnabled()
  }

  @Test fun `the reader keeps list numbers and only Edit copies the note with its line breaks`() {
    val source = "# Title\nLine one\nLine two\n1. First\n2. Last"
    data.note = data.note.copy(body = source)
    show(reading)
    val body = compose.onNodeWithText("Title", substring = true)
    val layout = body.textLayout()
    val lines = (0 until layout.lineCount).map {
      layout.layoutInput.text.text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trimEnd()
    }
    assertThat(lines).containsExactly("Title", "Line one", "Line two", "1. First", "2. Last").inOrder()
    val clipboard = checkNotNull(compose.activity.getSystemService(ClipboardManager::class.java))
    compose.runOnIdle { clipboard.setPrimaryClip(ClipData.newPlainText("", "Unchanged")) }
    body.performMouseInput { doubleClick(layout.getBoundingBox(1).center) }
    body.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.C) } }
    compose.runOnIdle { assertThat(clipboard.primaryClip?.getItemAt(0)?.text.toString()).isEqualTo("Unchanged") }

    compose.onNodeWithText("Edit").performClick()
    field.performTextInputSelection(TextRange(0, source.length))
    field.performSemanticsAction(SemanticsActions.CopyText)
    compose.runOnIdle {
      assertThat(clipboard.primaryClip?.getItemAt(0)?.text.toString()).isEqualTo(source)
    }
  }

  @Test fun `the header scrolls away and the last line of a long note comes into view`() {
    data.note = data.note.copy(body = "Another line\n".repeat(80) + "**Last line**")
    show(reading)
    val body = compose.onNodeWithText("Last line", substring = true)
    val bottom = delete.assertIsDisplayed().getUnclippedBoundsInRoot().top
    assertThat(body.getUnclippedBoundsInRoot().bottom).isGreaterThan(bottom)
    val layout = body.textLayout()
    assertThat(layout.hasVisualOverflow).isFalse()
    val bodyHeight = layout.size.height.toFloat()
    compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
      check(scroll(0f, bodyHeight))
    }
    compose.onNodeWithText("Edit").assertIsNotDisplayed()
    assertThat(body.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isAtMost(bottom)
  }

  @Test fun `Back while reading closes immediately`() {
    show(reading)
    compose.onNodeWithText("Edit").assertIsDisplayed()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.runOnIdle { assertThat(result).isEqualTo(NoteEditorResult.Closed) }
  }

  @Test fun `Delete while reading asks first then deletes the note and closes`() {
    show(reading)
    val edit = compose.onNodeWithText("Edit")
    edit.assertIsDisplayed()
    field.assertDoesNotExist()
    delete.performClick()
    compose.onNodeWithText("Delete note?").assertIsDisplayed()
    compose.onNodeWithText("Cancel").performClick()
    edit.assertIsDisplayed().assertIsEnabled()
    field.assertDoesNotExist()
    compose.runOnIdle { assertThat(data.deleted).isNull() }
    delete.performClick()
    compose.onNodeWithText("Delete").performClick()
    compose.runOnIdle {
      assertThat(data.deleted).isEqualTo(data.note.id)
      assertThat(result).isEqualTo(NoteEditorResult.Closed)
    }
  }

  @Test fun `new note focuses the empty field without an Arabic database and enables Save at six characters`() {
    data.installed = false
    show()
    compose.onNodeWithText("Surah Al-Baqarah, Ayahs 33–35").assertIsDisplayed()
    compose.onNodeWithText(data.ayah, substring = true).assertDoesNotExist()
    compose.onNodeWithText("Write your note").assertIsDisplayed()
    delete.assertDoesNotExist()
    save.assertIsNotEnabled()
    field.assertIsFocused().performTextInput("Hello")
    compose.onNodeWithText("Write your note").assertDoesNotExist()
    compose.onNodeWithText("At least 6 characters").assertIsDisplayed()
    save.assertIsNotEnabled()
    field.performTextInput("!")
    compose.onNodeWithText("At least 6 characters").assertDoesNotExist()
    save.assertIsEnabled().performClick()
    compose.runOnIdle {
      assertThat(data.added).containsExactly("Hello!" to data.range)
      assertThat(result).isEqualTo(NoteEditorResult.NewNoteSaved)
    }
  }

  @Test fun `a new note numbers every selected ayah with Arabic-Indic digits in English UI`() {
    show()
    compose.onNodeWithText("Surah Al-Baqarah, Ayahs 33–35").assertIsDisplayed()
    val input = compose.onNodeWithText(preview).assertIsDisplayed().textLayout().layoutInput
    assertThat(input.fontFamilyResolver.resolve(input.style.fontFamily).value).isEqualTo(Typeface.SERIF)
    assertThat(input.style.letterSpacing).isEqualTo(0.sp)
    assertThat(input.style.platformStyle?.paragraphStyle?.includeFontPadding).isTrue()
  }

  @Test fun `typing Markdown keeps every symbol and saves the exact text`() {
    show()
    val body = "  **Read** _today_\n- first\n1. second\n\n2*3 and **unfinished  "
    body.forEach { field.performTextInput(it.toString()) }
    field.assertTextEquals(body)
    save.assertIsEnabled().performClick()
    compose.runOnIdle { assertThat(data.added).containsExactly(body to data.range) }
  }

  @Test fun `an oversized paste is rejected without truncating the draft`() {
    show()
    fun paste(value: String) {
      compose.runOnIdle {
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        checkNotNull(clipboard).setPrimaryClip(ClipData.newPlainText("", value))
      }
      field.performSemanticsAction(SemanticsActions.PasteText)
    }
    val full = "a".repeat(NoteEditorState.MAX_INPUT_LENGTH)
    paste(full)
    field.assertTextEquals(full).performTextInput("x")
    field.assertTextEquals(full).performTextReplacement("Original")
    paste("b".repeat(260_000))
    field.assertTextEquals("Original")
  }

  @Test fun `restoration keeps reading or the edited draft and only Edit opens the keyboard`() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      CompositionLocalProvider(LocalSoftwareKeyboardController provides keyboard) { Editor(reading) }
    }
    compose.onNodeWithText(data.note.body).assertIsDisplayed()
    restoration.emulateSavedInstanceStateRestore()
    field.assertDoesNotExist()
    compose.runOnIdle { assertThat(keyboard.requests).isEqualTo(0) }
    compose.onNodeWithText("Edit").performClick()
    field.assertIsFocused()
    compose.runOnIdle { assertThat(keyboard.requests).isEqualTo(1) }
    save.assertIsNotEnabled()
    field.performTextReplacement("_Fresh_ **draft**")
    field.performTextInputSelection(TextRange(1, 6))
    save.assertIsEnabled()
    restoration.emulateSavedInstanceStateRestore()
    field.assertIsNotFocused().assertTextEquals("_Fresh_ **draft**")
    compose.runOnIdle { assertThat(keyboard.requests).isEqualTo(1) }
    assertThat(field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]).isEqualTo(TextRange(1, 6))
    save.assertIsEnabled()
    field.performTextReplacement(data.note.body)
    save.assertIsNotEnabled()
    compose.onNodeWithContentDescription("Close").performClick()
    compose.runOnIdle { assertThat(result).isEqualTo(NoteEditorResult.Closed) }
  }

  @Test fun `back asks before discarding and keep editing returns to the draft`() {
    show()
    field.performTextInput("Draft")
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.onNodeWithText("Discard changes?").assertIsDisplayed()
    compose.onNodeWithText("Keep editing").performClick()
    field.assertTextEquals("Draft")
    compose.onNodeWithContentDescription("Close").performClick()
    compose.onNodeWithText("Discard").performClick()
    compose.runOnIdle {
      assertThat(result).isEqualTo(NoteEditorResult.Closed)
      assertThat(data.added).isEmpty()
    }
  }

  @Test fun `delete replaces the length hint and needs confirmation`() {
    show(existing)
    compose.onNodeWithText("Edited 2 hours ago").assertIsDisplayed()
    compose.onNodeWithText(preview).assertIsDisplayed()
    field.performTextReplacement("Short")
    compose.onNodeWithText("At least 6 characters").assertIsDisplayed()
    delete.assertDoesNotExist()
    field.performTextInput("!")
    delete.performClick()
    compose.onNodeWithText("Delete note?").assertIsDisplayed()
    compose.onNodeWithText("Cancel").performClick()
    compose.runOnIdle { assertThat(data.deleted).isNull() }
    delete.performClick()
    compose.onNodeWithText("Delete").performClick()
    compose.runOnIdle {
      assertThat(data.deleted).isEqualTo(data.note.id)
      assertThat(result).isEqualTo(NoteEditorResult.Closed)
    }
  }

  @Test fun `save errors leave the draft available for selection and copying`() {
    show(existing)
    field.performTextReplacement("Edited text")
    data.failure = NoteBodyException.TooLong(10_000)
    save.performClick()
    compose.onNodeWithText("10,000 characters", substring = true).assertIsDisplayed()
    compose.onNodeWithText("OK").performClick()
    data.failure = IllegalStateException()
    save.performClick()
    compose.onNodeWithText("Couldn’t save this note.", substring = true).assertIsDisplayed()
    compose.onNodeWithText("OK").performClick()
    data.failure = IllegalArgumentException()
    save.performClick()
    compose.onNodeWithText("select and copy", substring = true).assertIsDisplayed()
    compose.onNodeWithText("OK").performClick()
    field.assertTextEquals("Edited text").performTextInputSelection(TextRange(0, 6))
    field.performSemanticsAction(SemanticsActions.CopyText)
    compose.runOnIdle {
      val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
      assertThat(clipboard?.primaryClip?.getItemAt(0)?.text.toString()).isEqualTo("Edited")
      assertThat(result).isNull()
    }
  }

  @Test fun `short Arabic paragraphs reach the right edge in English UI`() {
    show()
    val width = field.fetchSemanticsNode().size.width
    val prompt = compose.onNodeWithText("Write your note", useUnmergedTree = true).textLayout()
    assertThat(prompt.getLineLeft(0)).isEqualTo(0f)
    assertThat(field.textLayout().getCursorRect(0).left).isEqualTo(0f)
    field.performTextInput("مثال\nText")
    val layout = field.textLayout()
    assertThat(layout.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Rtl)
    assertThat(layout.getLineRight(0)).isWithin(1f).of(width.toFloat())
    assertThat(layout.getLineLeft(1)).isEqualTo(0f)
  }

  @Test
  @Config(qualifiers = "ar-rEG")
  fun `short English paragraphs reach the left edge in Arabic UI`() {
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        Editor(NoteEditorTarget.New(data.range))
      }
    }
    val width = field.fetchSemanticsNode().size.width
    val prompt = compose.onNodeWithText("اكتب ملاحظتك", useUnmergedTree = true).textLayout()
    assertThat(prompt.getLineRight(0)).isWithin(1f).of(width.toFloat())
    assertThat(field.textLayout().getCursorRect(0).left).isWithin(1f).of(width.toFloat())
    field.performTextInput("Text\nمثال")
    val layout = field.textLayout()
    assertThat(layout.size.width).isEqualTo(width)
    assertThat(layout.getParagraphDirection(0)).isEqualTo(ResolvedTextDirection.Ltr)
    assertThat(layout.getLineLeft(0)).isEqualTo(0f)
    assertThat(layout.getLineRight(1)).isWithin(1f).of(width.toFloat())
  }

  private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
    val results = mutableListOf<TextLayoutResult>()
    performSemanticsAction(SemanticsActions.GetTextLayoutResult) { check(it(results)) }
    return results.single()
  }

  @Test fun `a new note waits for window focus before showing the keyboard once`() {
    val window = object : WindowInfo {
      override var isWindowFocused by mutableStateOf(false)
    }
    compose.setContent {
      CompositionLocalProvider(LocalWindowInfo provides window, LocalSoftwareKeyboardController provides keyboard) {
        Editor(NoteEditorTarget.New(data.range))
      }
    }
    field.assertIsNotFocused()
    compose.runOnIdle {
      assertThat(keyboard.requests).isEqualTo(0)
      window.isWindowFocused = true
    }
    field.assertIsFocused()
    compose.runOnIdle { window.isWindowFocused = false }
    compose.runOnIdle { window.isWindowFocused = true }
    compose.runOnIdle { assertThat(keyboard.requests).isEqualTo(1) }
  }

  @Test fun `the input connection requests sentence capitalization`() {
    val info = EditorInfo()
    compose.setContent {
      InterceptPlatformTextInput(interceptor = { request, _ ->
        request.createInputConnection(info)
        awaitCancellation()
      }) {
        Editor(NoteEditorTarget.New(data.range))
      }
    }
    field.assertIsFocused()
    compose.runOnIdle {
      assertThat(info.inputType).isNotEqualTo(InputType.TYPE_NULL)
      assertThat(info.inputType and InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).isNotEqualTo(0)
    }
  }

  @Test
  @Config(qualifiers = "en-w600dp-h360dp-land", fontScale = 2f)
  fun `the last line and Delete stay above the keyboard in a short window`() {
    compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
    show(existing)
    val lines = "Line of text\n".repeat(40)
    field.performTextReplacement(lines)
    val before = delete.assertIsDisplayed().getUnclippedBoundsInRoot()
    showKeyboard()
    field.performTextInput("Last line")
    assertThat(delete.assertIsDisplayed().getUnclippedBoundsInRoot().bottom).isAtMost(before.bottom - 180.dp)
    val bounds = field.assertIsDisplayed().getUnclippedBoundsInRoot()
    assertThat(bounds.bottom).isAtMost(delete.getUnclippedBoundsInRoot().top)
    field.performTouchInput { click(Offset(1f, height - 10f)) }
    val cursor = field.fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]
    assertThat(cursor).isEqualTo(TextRange(lines.length))
    save.performScrollTo().assertIsDisplayed().assertIsEnabled()
  }

  @Test
  @Config(qualifiers = "en-w600dp-h360dp-land", fontScale = 2f)
  fun `the new note prompt stays visible when the keyboard opens`() {
    compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
    show()
    val before = field.assertIsFocused().getUnclippedBoundsInRoot()
    showKeyboard()
    val prompt = compose.onNodeWithText("Write your note").assertIsDisplayed()
    assertThat(prompt.getUnclippedBoundsInRoot().bottom).isAtMost(before.bottom - 180.dp)
    field.performTextInput("Hi")
    compose.onNodeWithText("At least 6 characters").assertIsDisplayed()
    field.assertIsDisplayed().assertIsFocused()
  }

  private fun showKeyboard() {
    compose.runOnIdle {
      val imeHeight = with(compose.density) { 180.dp.roundToPx() }
      val insets = WindowInsets.Builder()
        .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
        .setVisible(WindowInsets.Type.ime(), true)
        .build()
      compose.activity.window.decorView.dispatchApplyWindowInsets(insets)
    }
  }

  private fun show(target: NoteEditorTarget = NoteEditorTarget.New(data.range)) {
    compose.setContent { Editor(target) }
  }

  @Composable
  private fun Editor(target: NoteEditorTarget) {
    QuranTheme {
      val presenter = rememberNoteEditorPresenter(target, data, data, rememberCoroutineScope())
      NoteEditor(presenter, PreviewQuranNaming, UthmaniTypefaceProvider { Typeface.SERIF }) { result = it }
    }
  }
}

internal class EditorData : NotesDao, ArabicShareTextSource, UthmaniAyahTextSource {
  val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  var note by mutableStateOf(Note("example", "First note", listOf(range), Clock.System.now() - 2.hours))
  val ayah = "قَالَ يَا آدَمُ أَنْبِئْهُمْ بِأَسْمَائِهِمْ"
  private val verses = listOf(
    QuranText(2, 33, ayah),
    QuranText(2, 34, "وَإِذْ قُلْنَا لِلْمَلَائِكَةِ"),
    QuranText(2, 35, "وَقُلْنَا يَا آدَمُ")
  )
  var installed = true
  var failure: Exception? = null
  val added = mutableListOf<Pair<String, NoteRange>>()
  var updated: Pair<String, String>? = null
  var deleted: String? = null
  var gate: CompletableDeferred<Unit>? = null

  override fun notesFlow() = snapshotFlow { listOf(note) }

  override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) {
    added += body to NoteRange(start, end)
    gate?.await()
  }

  override suspend fun updateNote(id: String, body: String) {
    failure?.let { throw it }
    updated = id to body
  }

  override suspend fun deleteNote(id: String): Boolean {
    deleted = id
    return true
  }

  override suspend fun hasArabicSearchDatabase() = installed
  override suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah) =
    verses.filter { SuraAyah(it.sura, it.ayah) in start..end }.map { it.copy(text = "share") }

  override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah) =
    if (installed) verses.filter { SuraAyah(it.sura, it.ayah) in start..end } else emptyList()
}
