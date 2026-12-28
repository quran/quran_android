package com.quran.mobile.feature.notes

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.quran.common.search.NoteTextIndex
import com.quran.common.search.NoteTextQuery
import com.quran.data.model.note.Note
import com.quran.page.common.data.QuranNaming
import java.text.BreakIterator
import kotlin.math.roundToInt

private const val PREVIEW_LINES = 2
private const val PREVIEW_LENGTH = 512
private const val CHARS_BEFORE_MATCH = 15

/**
 * A note in a list, always the same height however long the note is.
 * The row needs a [timesActionLabel] action of its own, since [onTimeClick] is only for touch.
 */
@Composable
internal fun NoteSummary(
  note: Note,
  quranNaming: QuranNaming,
  modifier: Modifier = Modifier,
  query: NoteTextQuery? = null,
  isTimeExact: Boolean = false,
  onTimeClick: (() -> Unit)? = null,
  onTimeLongClick: (() -> Unit)? = null
) {
  val context = LocalContext.current
  val fullTitle = quranNaming.noteRangesName(context, note.ranges)
  val typography = MaterialTheme.typography
  val colors = MaterialTheme.colorScheme
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      text = quranNaming.noteRangesName(context, note.ranges, short = true),
      modifier = Modifier
        .heightInLines(1, typography.titleMedium)
        .semantics { contentDescription = fullTitle },
      style = typography.titleMedium,
      fontWeight = FontWeight.SemiBold,
      color = colors.onSurface,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
    NotePreview(note.body, query)
    val time = noteTime(note.updatedAt, isTimeExact)
    val timeClick = if (onTimeClick == null) {
      Modifier
    } else {
      Modifier
        .clearAndSetSemantics { text = AnnotatedString(time) }
        .focusProperties { canFocus = false }
        .combinedClickable(
          interactionSource = null,
          indication = null,
          onLongClick = onTimeLongClick,
          onClick = onTimeClick
        )
    }
    SmallTouchTarget {
      Text(
        text = time,
        // an exact time can need a second line with large text
        modifier = timeClick
          .dottedLine(colors.onSurfaceVariant)
          .then(if (isTimeExact) Modifier else Modifier.heightInLines(1, typography.bodySmall)),
        style = typography.bodySmall,
        color = colors.onSurfaceVariant,
        maxLines = if (isTimeExact) 2 else 1
      )
    }
  }
}

/** Letters taller than the line, common in Arabic, would otherwise make some rows taller than others. */
private fun Modifier.heightInLines(lines: Int, style: TextStyle) = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val lineHeight = style.fontSize.toPx() * (style.lineHeight.value / style.fontSize.value)
  layout(placeable.width, (lineHeight * lines).roundToInt()) { placeable.place(0, 0) }
}

@Composable
private fun NotePreview(body: String, query: NoteTextQuery?) {
  val text = remember(body) { plainNoteText(body) }
  val index by remember(text) { lazy { NoteTextIndex(text) } }
  val match = remember(text, query) { query?.let { index.firstMatchRange(it) } }
  val style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Content)
  if (query == null || match == null) {
    NotePreviewText(AnnotatedString(text.take(PREVIEW_LENGTH)), style)
    return
  }
  val colors = MaterialTheme.colorScheme
  val measurer = rememberTextMeasurer()
  BoxWithConstraints {
    val width = constraints.maxWidth
    val preview = remember(text, query, colors, measurer, width) {
      val beginning = text.take(PREVIEW_LENGTH)
      val lines = measurer.measure(
        beginning, style, TextOverflow.Ellipsis, maxLines = PREVIEW_LINES, constraints = Constraints(maxWidth = width)
      )
      val isVisible = match.last < lines.getLineEnd(lines.lineCount - 1, visibleEnd = true)
      val start = if (isVisible) 0 else text.previewStart(match.first)
      val shown = if (start == 0) beginning else "…" + text.drop(start).take(PREVIEW_LENGTH)
      shown.highlight(query, SpanStyle(color = colors.onTertiaryContainer, background = colors.tertiaryContainer))
    }
    NotePreviewText(preview, style)
  }
}

@Composable
private fun NotePreviewText(text: AnnotatedString, style: TextStyle) {
  Text(
    text = text,
    modifier = Modifier.fillMaxWidth().heightInLines(PREVIEW_LINES, style),
    style = style,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    maxLines = PREVIEW_LINES,
    overflow = TextOverflow.Ellipsis
  )
}

/** Starts close to [match], which keeps it in view with wide letters, large text and narrow screens. */
private fun String.previewStart(match: Int): Int {
  if (match <= CHARS_BEFORE_MATCH) return 0
  val cut = match - CHARS_BEFORE_MATCH
  val space = (cut until match).firstOrNull { this[it].isWhitespace() }
  val start = space?.plus(1)
    ?: BreakIterator.getCharacterInstance().apply { setText(this@previewStart) }.preceding(cut + 1)
  // An isolated line can't set the direction of the preview it starts.
  return if (this[start] == ISOLATE_START) start + 1 else start
}

private fun String.highlight(query: NoteTextQuery, style: SpanStyle) = buildAnnotatedString {
  append(this@highlight)
  for (range in NoteTextIndex(this@highlight).matchRanges(query)) addStyle(style, range.first, range.last + 1)
}
