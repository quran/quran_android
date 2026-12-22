@file:OptIn(ExperimentalRichTextApi::class)

package com.quran.mobile.feature.notes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.document.RichTextBlock
import com.mohamedrejeb.richeditor.document.RichTextBlockType.ListItem
import com.mohamedrejeb.richeditor.document.RichTextDocument
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Bold
import com.mohamedrejeb.richeditor.document.RichTextSpanMark.Italic
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextHighlight
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.ui.material3.RichText
import com.quran.common.search.NoteTextIndex
import com.quran.common.search.NoteTextQuery

private const val PREVIEW_LENGTH = 512

@Composable
internal fun FormattedNoteText(
  body: String,
  modifier: Modifier = Modifier,
  maxLines: Int = Int.MAX_VALUE,
  query: NoteTextQuery? = null
) {
  val state = remember(body, maxLines) {
    if (maxLines == Int.MAX_VALUE) readNote(body) else preview(body, maxLines)
  }
  val colors = MaterialTheme.colorScheme
  state.highlights = if (query == null) {
    emptyList()
  } else {
    val text = state.annotatedString.text
    val index = remember(text) { NoteTextIndex(text) }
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

private fun readNote(body: String) = RichTextState().apply {
  config.features = setOf(
    RichTextFeature.Bold, RichTextFeature.Italic, RichTextFeature.UnorderedList, RichTextFeature.OrderedList
  )
  // Latin markers on nested items would turn Arabic paragraphs left to right.
  config.orderedListStyleType = OrderedListStyleType.Decimal
  config.autoLinkEnabled = false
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

private fun preview(body: String, maxLines: Int): RichTextState {
  val state = readNote(body)
  val blocks = state.toRichTextDocument().blocks
  val limit = maxLines + 1
  if (blocks.size <= limit && blocks.none { it.text.length > PREVIEW_LENGTH }) return state
  return state.setRichTextDocument(RichTextDocument(blocks.take(limit).map { it.clipped() }))
}

private fun RichTextBlock.clipped(): RichTextBlock {
  if (text.length <= PREVIEW_LENGTH) return this
  val end = if (text[PREVIEW_LENGTH - 1].isHighSurrogate()) PREVIEW_LENGTH - 1 else PREVIEW_LENGTH
  val marks = spans.mapNotNull { mark ->
    if (mark.range.first >= end) return@mapNotNull null
    val range = mark.range.first..minOf(mark.range.last, end - 1)
    when (mark) {
      is Bold -> Bold(range)
      is Italic -> Italic(range)
      else -> null
    }
  }
  return copy(text = text.take(end) + "…", spans = marks)
}

internal fun plainNoteText(body: String): String {
  val state = readNote(body)
  val text = state.toText()
  if ('\n' !in text) return text

  // toText includes list markers but omits indentation.
  val blocks = state.toRichTextDocument().blocks
  return text.splitToSequence('\n').mapIndexed { index, line ->
    val item = blocks.getOrNull(index)?.type as? ListItem
    "   ".repeat(item?.indent ?: 0) + line
  }.joinToString("\n")
}
