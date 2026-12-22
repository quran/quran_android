@file:OptIn(ExperimentalRichTextApi::class)

package com.quran.mobile.feature.notes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Bold
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Italic
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextHighlight
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.quran.common.search.NoteTextIndex
import com.quran.common.search.NoteTextQuery
import java.text.BreakIterator

private const val PREVIEW_LENGTH = 512
private const val CHARS_PER_LINE = 30

private val headingStyles = listOf(1.4f, 1.25f, 1.15f, 1.05f, 1f, 1f).map {
  TextStyle(fontSize = it.em, fontWeight = FontWeight.Bold)
}

internal fun noteHeadingStyle(level: Int) = headingStyles[level - 1]

private val headingTextStyles = (1..6).associate { HeadingStyle.fromLevel(it) to noteHeadingStyle(it) }

@Composable
internal fun FormattedNoteText(
  body: String,
  modifier: Modifier = Modifier,
  maxLines: Int = Int.MAX_VALUE,
  query: NoteTextQuery? = null
) {
  val note = remember(body) { readNote(body) }
  val fullIndex by remember(note) { lazy { NoteTextIndex(note.annotatedString.text) } }
  val start = remember(note, query, maxLines) {
    val match = query?.let { fullIndex.firstMatchStart(it) }
    if (match == null) 0 else note.previewStart(match, maxLines)
  }
  val state = remember(note, start, maxLines) {
    if (maxLines == Int.MAX_VALUE) note else note.preview(start, maxLines)
  }
  val colors = MaterialTheme.colorScheme
  state.highlights = if (query == null) {
    emptyList()
  } else {
    val text = state.annotatedString.text
    val index = remember(text) { if (state === note) fullIndex else NoteTextIndex(text) }
    remember(index, query, colors) {
      val style = SpanStyle(color = colors.onTertiaryContainer, background = colors.tertiaryContainer)
      index.matchRanges(query).map { RichTextHighlight(TextRange(it.first, it.last + 1), style) }
    }
  }
  RichText(
    state = state,
    modifier = modifier.fillMaxWidth(),
    maxLines = maxLines,
    overflow = TextOverflow.Ellipsis,
    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    color = colors.onSurface
  )
}

private fun noteState() = RichTextState().apply {
  config.features = setOf(
    RichTextFeature.Bold, RichTextFeature.Italic, RichTextFeature.Heading,
    RichTextFeature.UnorderedList, RichTextFeature.OrderedList
  )
  config.headingTextStyles = headingTextStyles
  // Latin markers on nested items would turn Arabic paragraphs left to right.
  config.orderedListStyleType = OrderedListStyleType.Decimal
  config.autoLinkEnabled = false
}

private fun readNote(body: String) = noteState().apply {
  val imported = try {
    setMarkdown(body)
    annotatedString.isNotBlank() || body.isBlank()
  } catch (_: StackOverflowError) {
    // Deeply nested quotes and lists can exhaust the parser's stack.
    false
  } catch (_: Exception) {
    false
  }
  if (!imported) setText(body)
}

private fun RichTextState.previewStart(match: Int, maxLines: Int): Int {
  val headings = annotatedString.spanStyles.filter { it.item.fontSize.isEm }
    .associate { it.start to it.item.fontSize.value }
  fun charsPerLine(offset: Int) = (CHARS_PER_LINE / (headings[offset] ?: 1f)).toInt()

  val before = annotatedString.paragraphStyles.takeWhile { it.end <= match }
  val start = before.lastOrNull()?.end ?: 0
  val lines = before.sumOf {
    val length = it.end - it.start - 1 // The editor includes a separator space.
    val width = charsPerLine(it.start)
    ((length + width - 1) / width).coerceAtLeast(1)
  }
  val width = charsPerLine(start)
  if (lines + (match - start) / width < maxLines) return 0
  if (match - start <= width) return start
  val cut = match - width
  val space = (cut until match).firstOrNull { annotatedString[it].isWhitespace() }
  return space?.plus(1) ?: annotatedString.text.safeCut(cut)
}

private fun RichTextState.preview(start: Int, maxLines: Int): RichTextState {
  val document = if (start == 0) toRichTextDocument() else toRichTextDocument(TextRange(start, annotatedString.length))
  val blocks = document.blocks
  val limit = maxLines + 1
  if (start == 0 && blocks.size <= limit && blocks.none { it.text.length > PREVIEW_LENGTH }) return this
  val clipped = blocks.take(limit).mapIndexed { i, block -> block.clipped(if (i == 0 && start > 0) "…" else "") }
  return noteState().setRichTextDocument(RichTextDocument(clipped))
}

private fun String.safeCut(offset: Int) =
  BreakIterator.getCharacterInstance().apply { setText(this@safeCut) }.preceding(offset + 1)

private fun RichTextBlock.clipped(prefix: String): RichTextBlock {
  if (prefix.isEmpty() && text.length <= PREVIEW_LENGTH) return this
  val end = if (text.length <= PREVIEW_LENGTH) text.length else text.safeCut(PREVIEW_LENGTH)
  val marks = spans.mapNotNull { mark ->
    if (mark.range.first >= end) return@mapNotNull null
    val range = (mark.range.first + prefix.length)..(minOf(mark.range.last, end - 1) + prefix.length)
    when (mark) {
      is Bold -> Bold(range)
      is Italic -> Italic(range)
      else -> null
    }
  }
  return copy(text = prefix + text.take(end) + if (end < text.length) "…" else "", spans = marks)
}
