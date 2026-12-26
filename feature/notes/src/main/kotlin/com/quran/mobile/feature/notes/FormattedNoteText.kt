@file:OptIn(ExperimentalRichTextApi::class)

package com.quran.mobile.feature.notes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.em
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.HeadingStyle
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.ui.material3.RichText

internal const val ISOLATE_START = '\u2068'
private const val ISOLATE_END = '\u2069'

private val whitespace = Regex("\\s+")

private val headingStyles = listOf(1.4f, 1.25f, 1.15f, 1.05f, 1f, 1f).map {
  TextStyle(fontSize = it.em, fontWeight = FontWeight.Bold)
}

internal fun noteHeadingStyle(level: Int) = headingStyles[level - 1]

private val headingTextStyles = (1..6).associate { HeadingStyle.fromLevel(it) to noteHeadingStyle(it) }

@Composable
internal fun FormattedNoteText(body: String, modifier: Modifier = Modifier) {
  RichText(
    state = remember(body) { readNote(body) },
    modifier = modifier.fillMaxWidth(),
    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    color = MaterialTheme.colorScheme.onSurface
  )
}

/** The note as one run of text, without its Markdown or line breaks. */
internal fun plainNoteText(body: String): String = buildString {
  for (line in readNote(body).toText().lineSequence()) {
    val text = line.replace(whitespace, " ").trim()
    if (text.isEmpty()) continue
    // The first line with letters sets the direction. Isolating the others keeps list numbers beside their items.
    val isolate = any(Char::isLetter)
    if (isNotEmpty()) append(' ')
    append(if (isolate) "$ISOLATE_START$text$ISOLATE_END" else text)
  }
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
