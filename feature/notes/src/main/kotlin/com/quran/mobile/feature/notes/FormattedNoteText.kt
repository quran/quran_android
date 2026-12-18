@file:OptIn(ExperimentalRichTextApi::class)

package com.quran.mobile.feature.notes

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDirection
import com.mohamedrejeb.richeditor.annotation.ExperimentalRichTextApi
import com.mohamedrejeb.richeditor.model.RichTextFeature
import com.mohamedrejeb.richeditor.model.RichTextState
import com.mohamedrejeb.richeditor.paragraph.type.OrderedListStyleType
import com.mohamedrejeb.richeditor.ui.material3.RichText

@Composable
internal fun FormattedNoteText(body: String, modifier: Modifier = Modifier) {
  val state = remember(body) { readNote(body) }
  RichText(
    state = state,
    modifier = modifier.fillMaxWidth(),
    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Content),
    color = MaterialTheme.colorScheme.onSurface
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
