package com.quran.mobile.feature.notes

import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.text.TextRange
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType.ListItem
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Bold
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Italic
import com.mohamedrejeb.richeditor.json.setJson
import com.mohamedrejeb.richeditor.json.toJson
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import org.intellij.markdown.MarkdownElementTypes
import org.intellij.markdown.ast.ASTNode
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.CancellationToken
import org.intellij.markdown.parser.MarkdownParser

/** Save the whole session with [Saver] so restoring a draft also restores its change baseline. */
@OptIn(ExperimentalRichTextApi::class)
internal class NoteEditorText private constructor(
  val state: RichTextState,
  private val baseline: String = state.export()
) {
  constructor(body: String) : this(editor().setRichTextDocument(readBody(body)))

  fun body(): String = state.export()

  fun hasChanges(): Boolean = body() != baseline

  companion object {
    val Saver = listSaver<NoteEditorText, Any>(
      save = { note ->
        val draft = note.state.draft()
        listOf(draft.toJson(), draft.selection.start, draft.selection.end, note.baseline)
      },
      restore = {
        val state = editor().setJson(it[0] as String)
        state.selection = TextRange(it[1] as Int, it[2] as Int)
        NoteEditorText(state, it[3] as String)
      }
    )

    private fun editor() = RichTextState().apply {
      config.features = setOf(
        RichTextFeature.Bold, RichTextFeature.Italic, RichTextFeature.UnorderedList, RichTextFeature.OrderedList
      )
      config.inlineTypingShortcutsEnabled = true
      config.listTypingShortcutsEnabled = true
      config.headingTypingShortcutsEnabled = false
      config.autoLinkEnabled = false
    }

    // The encoder only writes startNumber = 1 for a restart. Restoring adjacent items counts up instead.
    private fun RichTextState.draft(): RichTextState {
      val blocks = toRichTextDocument().blocks
      val restart = ListItem(ordered = true, startNumber = 1)
      val restarts = blocks.indices.filter { blocks[it].type == restart }
      if (restarts.isEmpty()) return this
      val text = toText()
      fun adjust(offset: Int): Int {
        val line = text.take(offset).count { it == '\n' }
        return offset + restarts.count { it <= line }
      }
      val separated = blocks.toMutableList()
      restarts.asReversed().forEach { separated.add(it, RichTextBlock("")) }
      val range = TextRange(adjust(selection.start), adjust(selection.end))
      return editor().setRichTextDocument(RichTextDocument(separated), range)
    }

    private val listPrefix = Regex("""^( *)(?:[-*]|([0-9]{1,9})\.) """)
    private val divider = Regex(""" *([*-])(?:[ \t]*\1){2,}+[ \t]*""")
    private val fence = Regex("""^ *(`{3,}|~{3,})[^`]*$""")

    private class Line(val text: String, val prefix: MatchResult?, val code: Boolean, val afterList: Boolean)

    private fun String.listMarker() = listPrefix.find(this)?.takeUnless { divider.matches(this) }

    private fun listLines(lines: List<String>, code: Set<Int>) = buildList<Line> {
      var orderedList = false
      lines.forEachIndexed { index, text ->
        val inList = lastOrNull()?.prefix != null
        val indented = text.startsWith(' ')
        val prefix = if (index in code || (indented && !inList)) null else text.listMarker()
        if (prefix == null || !indented) {
          val number = prefix?.groupValues?.get(2)?.toIntOrNull()
          if (orderedList && number == 1) add(Line("", null, code = false, afterList = false))
          orderedList = number != null
        }
        // Removing a blank before an indented marker would turn it into a child item.
        val betweenLists = inList && text.isEmpty() &&
          lines.subList(index + 1, lines.size).firstOrNull { it.isNotEmpty() }?.listMarker() != null
        add(Line(text, prefix, index in code, afterList = inList && prefix == null && !betweenLists))
      }
    }

    private fun codeLines(lines: List<String>): Set<Int> = buildSet {
      var open: String? = null
      lines.forEachIndexed { index, line ->
        val marker = fence.find(line)?.groupValues?.get(1)
        val current = open
        if (current == null) {
          open = marker ?: return@forEachIndexed
        } else if (marker != null && marker.startsWith(current) && line.trim() == marker) {
          open = null
        }
        add(index)
      }
    }

    private fun readBody(body: String): RichTextDocument {
      val lines = body.lines()
      val columns = mutableListOf<Int>()
      val parsed = listLines(lines, codeLines(lines))
      val blocks = parsed.mapIndexedNotNull { index, line ->
        val prefix = line.prefix
        if (prefix != null) {
          val (spaces, digits) = prefix.destructured
          columns.removeAll { it >= spaces.length }
          val item = ListItem(ordered = digits.isNotEmpty(), indent = columns.size, startNumber = digits.toIntOrNull())
          columns.add(spaces.length)
          readInline(line.text.drop(prefix.value.length)).copy(type = item)
        } else {
          columns.clear()
          if (line.afterList && line.text.isEmpty() && index < parsed.lastIndex) return@mapIndexedNotNull null
          if (line.code) RichTextBlock(line.text) else readInline(line.text)
        }
      }
      return RichTextDocument(blocks)
    }

    private val parser = MarkdownParser(
      GFMFlavourDescriptor(), assertionsEnabled = false, cancellationToken = CancellationToken.NonCancellable
    )

    // Keep ambiguous source literal if converting it to editor marks would lose characters.
    private fun readInline(text: String, delimiters: MutableList<Int>? = null): RichTextBlock {
      val block = parseInline(text, delimiters)
      if (block.spans.isEmpty()) return block
      // RichTextState merges adjacent or overlapping marks of the same kind.
      for (marks in block.spans.groupBy { it::class }.values) {
        if (marks.zipWithNext().any { (a, b) -> b.range.first <= a.range.last + 1 }) return RichTextBlock(text)
      }
      if (parseInline(block.text).text != block.text) return RichTextBlock(text)
      val markdown = block.render(block.spans)
      return if (markdown == text || parseInline(markdown) == block) block else RichTextBlock(text)
    }

    // Only consume emphasis markers. Other nodes stay literal, including link destinations.
    private fun parseInline(text: String, delimiters: MutableList<Int>? = null): RichTextBlock {
      if ('*' !in text && '_' !in text) return RichTextBlock(text)
      val content = StringBuilder()
      val spans = mutableListOf<RichTextSpanMark>()
      fun read(node: ASTNode) {
        val bold = node.type == MarkdownElementTypes.STRONG
        if (!bold && node.type != MarkdownElementTypes.EMPH) {
          content.append(text, node.startOffset, node.endOffset)
          return
        }
        val start = content.length
        val size = if (bold) 2 else 1
        delimiters?.addAll(node.startOffset until node.startOffset + size)
        delimiters?.addAll(node.endOffset - size until node.endOffset)
        node.children.subList(size, node.children.size - size).forEach(::read)
        val range = start until content.length
        if (!range.isEmpty()) spans += if (bold) Bold(range) else Italic(range)
      }
      parser.parseInline(MarkdownElementTypes.PARAGRAPH, text, 0, text.length).children.forEach(::read)
      return RichTextBlock(content.toString(), spans = spans)
    }

    private fun RichTextState.export(): String {
      val blocks = toRichTextDocument().blocks
      val code = codeLines(blocks.map { if (it.type is ListItem) "" else it.text })
      val levels = mutableListOf<Int?>()
      val lines = blocks.mapIndexed { index, block ->
        val item = block.type as? ListItem
        if (item == null) {
          levels.clear()
          if (index in code) block.text else block.inlineMarkdown()
        } else {
          val number = if (item.ordered) item.startNumber ?: (levels.getOrNull(item.indent) ?: 0) + 1 else null
          while (levels.size > item.indent) levels.removeAt(levels.lastIndex)
          // A child starts under the parent's text, after the digits and ". " or the bullet and space.
          val indent = levels.sumOf { (it?.toString()?.length ?: 0) + 2 }
          levels.add(number)
          " ".repeat(indent) + (number?.let { "$it. " } ?: "- ") + block.inlineMarkdown()
        }
      }
      return listLines(lines, code).joinToString("\n") { if (it.afterList) "\n${it.text}" else it.text }
    }

    private fun RichTextBlock.inlineMarkdown(): String {
      if (spans.isEmpty()) return text
      // Pasted emphasis shifts editor ranges when its delimiters disappear on load.
      val delimiters = mutableListOf<Int>()
      val plain = readInline(text, delimiters)
      fun offset(i: Int) = if (plain.spans.isEmpty()) i else i - delimiters.count { it < i }
      val marks = spans.mapNotNull { mark ->
        val start = mark.range.firstOrNull { !text[it].isWhitespace() } ?: return@mapNotNull null
        val end = mark.range.last { !text[it].isWhitespace() }
        fun style(range: IntRange) = if (mark is Bold) Bold(range) else Italic(range)
        style(start..end) to style(offset(start) until offset(end + 1))
      }.toMap()
      fun tryMarks(candidate: Collection<RichTextSpanMark>) = render(candidate).takeIf {
        val loaded = readInline(it)
        loaded.text == plain.text && loaded.spans.toSet() == (plain.spans + candidate.map(marks::getValue)).toSet()
      }
      tryMarks(marks.keys)?.let { return it }

      val kept = mutableListOf<RichTextSpanMark>()
      var result = text
      for (mark in marks.keys) {
        result = tryMarks(kept + mark) ?: continue
        kept += mark
      }
      return result
    }

    private fun RichTextBlock.render(marks: Collection<RichTextSpanMark>): String = buildString {
      append(text)
      val markers = marks.flatMap { mark ->
        val marker = if (mark is Bold) "**" else "*"
        listOf(mark.range.first to marker, mark.range.last + 1 to marker)
      }
      markers.sortedByDescending { it.first }.forEach { (index, marker) -> insert(index, marker) }
    }
  }
}
