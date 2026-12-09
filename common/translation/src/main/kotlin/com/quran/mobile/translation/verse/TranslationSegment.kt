package com.quran.mobile.translation.verse

sealed interface TranslationSegment {
  val range: IntRange

  data class Text(override val range: IntRange) : TranslationSegment

  data class Footnote(val number: Int, override val range: IntRange) : TranslationSegment
}

fun AyahTranslation.segments(): List<TranslationSegment> = translationSegments(text.length, footnotes)

fun translationSegments(length: Int, footnotes: List<IntRange>): List<TranslationSegment> {
  val segments = mutableListOf<TranslationSegment>()
  var start = 0
  footnotes.sortedBy { it.first }.forEachIndexed { index, footnote ->
    if (start < footnote.first) segments += TranslationSegment.Text(start until footnote.first)
    segments += TranslationSegment.Footnote(index + 1, footnote)
    start = maxOf(start, footnote.last + 1)
  }
  if (start < length) segments += TranslationSegment.Text(start until length)
  return segments
}
