package com.quran.labs.androidquran.ui.helpers

import android.text.SpannableString
import android.text.SpannableStringBuilder
import com.quran.mobile.translation.verse.TranslationSegment
import com.quran.mobile.translation.verse.translationSegments

object TranslationFootnoteHelper {

  fun footnoteCognizantText(
    footnotes: List<IntRange>,
    spannableStringBuilder: SpannableStringBuilder,
    expandedFootnotes: List<Int>,
    collapsedFootnoteSpannableStyler: ((Int) -> SpannableString),
    expandedFootnoteSpannableStyler: ((SpannableStringBuilder, Int, Int) -> SpannableStringBuilder)
  ): CharSequence {
    return translationSegments(spannableStringBuilder.length, footnotes)
      .filterIsInstance<TranslationSegment.Footnote>()
      .asReversed()
      .fold(spannableStringBuilder) { builder, footnote ->
        val range = footnote.range
        if (footnote.number in expandedFootnotes) {
          expandedFootnoteSpannableStyler(builder, range.first, range.last + 1)
        } else {
          builder.replace(range.first, range.last + 1, collapsedFootnoteSpannableStyler(footnote.number))
        }
      }
  }
}
