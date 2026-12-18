package com.quran.mobile.feature.notes

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.google.common.truth.Truth.assertThat
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlockType.ListItem
import com.mohamedrejeb.richeditor.model.RichTextState
import org.junit.Test

@OptIn(ExperimentalRichTextApi::class)
class NoteEditorTextTest {
  private val samples = listOf(
    "", "الحمد لله رب العالمين", "Read سورة الفاتحة first", "one\n\n\n\ntwo",
    "- one\n- two", "1. one\n2. two", "https://quran.com/1", "[text](https://quran.com/1)",
    "> quote", "---", "#hifz", "a_b_c", "2 * 3", "  extra  spaces  ", "*italic* and **bold** today"
  )

  @Test fun `opening a note and moving the selection never counts as editing`() {
    for (body in samples) {
      val note = NoteEditorText(body)
      assertThat(note.hasChanges()).isFalse()
      note.state.selection = TextRange.Zero
      assertThat(note.hasChanges()).isFalse()
    }
  }

  @Test fun `editing a different paragraph keeps unsupported markup and destinations`() {
    val source = listOf(
      "# Heading", "~~removed~~", "`example`", "```", "   val n = 2 * 3", "__init__", "- keep this", "```",
      "[read here](https://quran.com/2/3?key=a_b&n=1)", "[https://a.com](https://b.com)",
      "<https://quran.com>", "[name][ref]", "[ref]: https://quran.com/1", "> quote", "---"
    ).joinToString("\n")
    val note = NoteEditorText("$source\nMore")
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("$source\nMore here")
  }

  @Test fun `typed blank lines spaces and a URL reopen as displayed`() {
    val note = NoteEditorText("First")
    val addition = "\n\n\n  بِسْمِ الله   \n\tsecond\nhttps://quran.com/2/3?a=b_c&d=e "
    note.state.type(addition)
    assertThat(note.hasChanges()).isTrue()
    assertThat(note.body()).isEqualTo("First$addition")
    assertThat(NoteEditorText(note.body()).state.toText()).isEqualTo("First$addition")
  }

  @Test fun `pasted Markdown saves verbatim and becomes formatting on reopen`() {
    for (body in listOf("To do:\n- revise", "1. first", "**key point**")) {
      val note = NoteEditorText("")
      note.state.addTextAfterSelection(body)
      assertThat(note.body()).isEqualTo(body)
      val reopened = NoteEditorText(note.body())
      assertThat(reopened.body()).isEqualTo(body)
      val block = reopened.state.toRichTextDocument().blocks.last()
      when (body) {
        "To do:\n- revise" -> assertThat(block.type).isEqualTo(ListItem(ordered = false))
        "1. first" -> assertThat(block.type).isEqualTo(ListItem(ordered = true))
        else -> assertThat(block.text).isEqualTo("key point")
      }
    }
  }

  @Test fun `backslashes survive loading pasting and editing`() {
    val source = """C:\dir \*x\* and `a\_b`"""
    val note = NoteEditorText(source)
    assertThat(note.state.toText()).isEqualTo(source)
    note.state.addTextAfterSelection("\n" + """\\a""")
    val expected = "$source\n" + """\\a"""
    assertThat(note.body()).isEqualTo(expected)
    val reopened = NoteEditorText(note.body())
    assertThat(reopened.state.toText()).isEqualTo(expected)
    reopened.state.addTextAfterSelection("!")
    assertThat(reopened.body()).isEqualTo("$expected!")
  }

  @Test fun `pasted markup does not displace existing bold text or change a URL`() {
    val note = NoteEditorText("Keep")
    note.state.addTextAfterSelection("  **pasted** and https://quran.com/a_b")
    note.state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 4))
    assertThat(note.body()).isEqualTo("**Keep**  **pasted** and https://quran.com/a_b")
  }

  @Test fun `unwritable emphasis in a link leaves the other marks intact`() {
    val note = NoteEditorText("**Keep** [text](url) **too**\nMore")
    note.state.addSpanStyle(SpanStyle(fontStyle = FontStyle.Italic), TextRange(6, 10))
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("**Keep** [text](url) **too**\nMore here")
  }

  @Test fun `crossing emphasis keeps the bold runs that can be reopened`() {
    val note = NoteEditorText("**Keep** one *two three*")
    note.state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(5, 12))
    val expected = "**Keep** **one two** three"
    assertThat(note.body()).isEqualTo(expected)
    val reopened = NoteEditorText(note.body())
    assertThat(reopened.state.toText()).isEqualTo("Keep one two three")
    assertThat(reopened.body()).isEqualTo(expected)
  }

  @Test fun `a literal star cannot silently move the start of a bold run`() {
    val note = NoteEditorText("**Keep** *abc")
    note.state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(5, 9))
    assertThat(note.body()).isEqualTo("**Keep** *abc")
  }

  @Test fun `pasted emphasis before a crossing selection shifts the reopened ranges`() {
    val note = NoteEditorText("one *two three*")
    note.state.selection = TextRange.Zero
    note.state.addTextAfterSelection("**Keep** ")
    note.state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(9, 16))
    assertThat(note.body()).isEqualTo("**Keep** **one two** three")
  }

  @Test fun `a pasted list ends before the next paragraph and keeps typed blank lines`() {
    for (blank in listOf("", "\n")) {
      val note = NoteEditorText("")
      note.state.addTextAfterSelection("To do:\n- revise")
      note.state.type("\n${blank}Then rest")
      val expected = "To do:\n- revise\n\n${blank}Then rest"
      assertThat(note.body()).isEqualTo(expected)
      val reopened = NoteEditorText(note.body())
      assertThat(reopened.state.toText()).isEqualTo("To do:\n• revise\n${blank}Then rest")
      assertThat(reopened.body()).isEqualTo(expected)
    }
  }

  @Test fun `pasted list boundaries respect dividers indentation and fenced code`() {
    val literal = "* * *\n- - -\n  - outside\n```\n1. code\n```"
    val note = NoteEditorText("")
    note.state.addTextAfterSelection("1. Parent\n   - Child\n$literal\nMore")
    val expected = "1. Parent\n   - Child\n\n$literal\nMore"
    assertThat(note.body()).isEqualTo(expected)
    assertThat(NoteEditorText(note.body()).body()).isEqualTo(expected)
  }

  @Test fun `a blank line keeps an indented marker outside the preceding list`() {
    val source = "- Parent\n\n  - outside\nMore"
    val note = NoteEditorText(source)
    assertThat(note.state.toText()).isEqualTo("• Parent\n\n  - outside\nMore")
    note.state.addTextAfterSelection("!")
    assertThat(note.body()).isEqualTo("$source!")
  }

  @Test fun `list separator is hidden and an additional typed blank line is retained`() {
    for (blank in listOf("", "\n")) {
      val note = NoteEditorText("")
      note.state.type("- revise\n\n${blank}Then rest")
      val expected = "- revise\n\n${blank}Then rest"
      assertThat(note.body()).isEqualTo(expected)
      val reopened = NoteEditorText(note.body())
      assertThat(reopened.state.toText()).isEqualTo("• revise\n${blank}Then rest")
      assertThat(reopened.hasChanges()).isFalse()
      assertThat(reopened.body()).isEqualTo(expected)
    }
  }

  @Test fun `a missing list separator is normalized without marking the note changed`() {
    val note = NoteEditorText("1. first\nThen rest")
    assertThat(note.hasChanges()).isFalse()
    assertThat(note.body()).isEqualTo("1. first\n\nThen rest")
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("1. first\n\nThen rest here")
  }

  @Test fun `a blank line between numbered lists preserves the restart after an edit`() {
    val source = "1. a\n2. b\n\n1. reset\n2. next\n\nMore"
    val note = NoteEditorText(source)
    note.state.addTextAfterSelection("!")
    assertThat(note.body()).isEqualTo("$source!")
    assertThat(NoteEditorText(note.body()).body()).isEqualTo("$source!")
  }

  @Test fun `a draft keeps list breaks and restarts`() {
    for (lists in listOf(
      "1. a\n2. b\n\n1. reset\n2. next", "- a\n1. b", "1. a\n2. b\n\nBetween\n1. reset\n2. next"
    )) {
      val note = NoteEditorText("$lists\n\nMore")
      val restored = restore(note)
      assertThat(restored.body()).isEqualTo("$lists\n\nMore")
      assertThat(restored.hasChanges()).isFalse()
      restored.state.addTextAfterSelection("!")
      assertThat(restored.body()).isEqualTo("$lists\n\nMore!")
    }
  }

  @Test fun `a numbered list restarted by typing keeps its numbers through the draft saver`() {
    val note = NoteEditorText("")
    note.state.type("1. a\nb\n\n1. reset\nnext")
    val expected = "1. a\n2. b\n\n1. reset\n2. next"
    note.state.selection = TextRange(18, 3)
    val restored = restore(note)
    assertThat(restored.body()).isEqualTo(expected)
    assertThat(restored.state.selection).isEqualTo(TextRange(19, 3))
    assertThat(restored.hasChanges()).isTrue()
    assertThat(note.body()).isEqualTo(expected)
    assertThat(NoteEditorText(note.body()).body()).isEqualTo(expected)
  }

  @Test fun `adjacent numbered runs starting over at one are separated on load and paste`() {
    val source = "1. a\n2. b\n1. reset\n2. next"
    val pasted = NoteEditorText("")
    pasted.state.addTextAfterSelection(source)
    for (note in listOf(pasted, NoteEditorText(source))) {
      note.state.addTextAfterSelection("!")
      assertThat(note.body()).isEqualTo("1. a\n2. b\n\n1. reset\n2. next!")
    }
  }

  @Test fun `child items start at the parent content column`() {
    val source = "1. Parent\n   - Child\n     - Grandchild\n2. Next\n\nAnother list\n10. Tenth\n    - Child"
    val note = NoteEditorText("$source\n\nMore")
    val blocks = note.state.toRichTextDocument().blocks
    assertThat(blocks[1].type).isEqualTo(ListItem(ordered = false, indent = 1))
    assertThat(blocks[2].type).isEqualTo(ListItem(ordered = false, indent = 2))
    assertThat(blocks[blocks.lastIndex - 1].type).isEqualTo(ListItem(ordered = false, indent = 1))
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("$source\n\nMore here")
  }

  @Test fun `dividers and indented markers without parents stay literal`() {
    val source = "* * *\n- - -\n*  **\n-  --\n  - outside\n   1. outside"
    val note = NoteEditorText("$source\nMore")
    assertThat(note.state.toText()).isEqualTo("$source\nMore")
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("$source\nMore here")
  }

  @Test fun `a divider near the body length limit stays literal`() {
    val divider = "- ".repeat(4900) + "-"
    val note = NoteEditorText("$divider\nMore")
    note.state.addTextAfterSelection(" here")
    assertThat(note.body()).isEqualTo("$divider\nMore here")
  }

  @Test fun `undoing a formatting change restores the normalized baseline`() {
    val note = NoteEditorText("_Original_")
    assertThat(note.body()).isEqualTo("*Original*")
    val restored = restore(note)
    assertThat(restored.hasChanges()).isFalse()
    restored.state.selection = TextRange(0, 8)
    val italic = SpanStyle(fontStyle = FontStyle.Italic)
    restored.state.toggleSpanStyle(italic)
    assertThat(restored.body()).isEqualTo("Original")
    assertThat(restored.hasChanges()).isTrue()
    restored.state.toggleSpanStyle(italic)
    assertThat(restored.hasChanges()).isFalse()
  }

  @Test fun `typing shortcuts and toolbar formatting survive a save`() {
    val note = NoteEditorText("Start")
    note.state.type("\n- **first**\n_second_\n\nMiddle\n1. واحد\nاثنان")
    note.state.addSpanStyle(SpanStyle(fontWeight = FontWeight.Bold), TextRange(0, 5))
    assertThat(note.body()).isEqualTo("**Start**\n- **first**\n- *second*\n\nMiddle\n1. واحد\n2. اثنان")
    val reopened = NoteEditorText(note.body())
    assertThat(reopened.state.toRichTextDocument()).isEqualTo(note.state.toRichTextDocument())
  }

  @Test fun `ten edits only add the typed characters`() {
    for (sample in samples + listOf(
      "https://quran.com/2/3?ref=a_b&foo=1 and https://quran.com/a_(b)",
      "[https://quran.com](https://quran.com)", "[label](https://quran.com/path_(one))",
      """C:\dir \*x\* and \\a""", """\**key**_x_- \*wow*\_\*.z:""", "First\n- item\n  - nested\n- next\n\n\nmore",
      "10. Tenth\n    - Child\n\nAfter", "****word**** and more"
    )) {
      var body = sample
      repeat(10) { index ->
        val note = NoteEditorText(body)
        note.state.addTextAfterSelection("!")
        body = note.body()
        assertThat(body).isEqualTo(sample + "!".repeat(index + 1))
      }
    }
  }

  @Test fun `draft restoration keeps the document selection and original change baseline`() {
    val note = NoteEditorText("Original")
    note.state.type("\n- واحد\nثاني\n\ntext  \t  more\n\n\n1. one\ntwo")
    note.state.addSpanStyle(SpanStyle(fontStyle = FontStyle.Italic), TextRange(0, 4))
    note.state.selection = TextRange(6, 2)
    val restored = restore(note)
    val document = restored.state.toRichTextDocument()
    assertThat(document).isEqualTo(note.state.toRichTextDocument())
    assertThat(document.blocks[1].type).isEqualTo(ListItem(ordered = false))
    assertThat(document.blocks.last().type).isEqualTo(ListItem(ordered = true))
    assertThat(restored.state.selection).isEqualTo(TextRange(6, 2))
    assertThat(restored.hasChanges()).isTrue()
    restored.state.clear()
    restored.state.addTextAfterSelection("Original")
    assertThat(restored.hasChanges()).isFalse()
  }

  @Test fun `restoring an unedited draft keeps the editor configuration`() {
    val restored = restore(NoteEditorText("  Arabic عربي  "))
    assertThat(restored.hasChanges()).isFalse()
    restored.state.type("\n**bold** # tag")
    assertThat(restored.state.toText()).isEqualTo("  Arabic عربي  \nbold # tag")
  }

  private fun RichTextState.type(text: String) {
    text.forEach { addTextAfterSelection(it.toString()) }
  }

  private fun restore(note: NoteEditorText): NoteEditorText {
    val scope = SaverScope { it is String || it is Int }
    val saved = with(NoteEditorText.Saver) { scope.save(note) }
    return NoteEditorText.Saver.restore(checkNotNull(saved))!!
  }
}
