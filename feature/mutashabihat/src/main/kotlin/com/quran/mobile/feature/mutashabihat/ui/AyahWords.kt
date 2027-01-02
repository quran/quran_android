package com.quran.mobile.feature.mutashabihat.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString

/** Applies [style] to [words], whose positions start at 1. Ranges outside the ayah are ignored. */
internal fun highlightWords(text: String, words: List<IntRange>, style: SpanStyle): AnnotatedString =
  buildAnnotatedString {
    append(text)
    words.forEach { range ->
      characterRange(text, range)?.let { addStyle(style, it.first, it.last + 1) }
    }
  }

internal fun wordsIn(text: String, words: IntRange): String? = characterRange(text, words)?.let(text::substring)

private fun characterRange(text: String, words: IntRange): IntRange? {
  val lengths = text.split(' ').map { it.length }
  if (words.isEmpty() || words.first < 1 || words.last > lengths.size) return null
  val start = lengths.take(words.first - 1).sumOf { it + 1 }
  val length = lengths.subList(words.first - 1, words.last).sumOf { it + 1 } - 1
  return start until start + length
}
