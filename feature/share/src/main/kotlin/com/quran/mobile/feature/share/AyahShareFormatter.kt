package com.quran.mobile.feature.share

import com.quran.data.core.getAyahWithoutBasmallah
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.TranslationSegment
import com.quran.mobile.translation.verse.segments
import java.text.NumberFormat

internal data class AyahLink(val url: String, val previewTitle: String)

internal fun buildAyahLink(
  start: SuraAyah,
  end: SuraAyah,
  lastAyahInSura: Int,
  suraName: String,
  numbers: NumberFormat
): AyahLink {
  val endAyah = if (start.sura == end.sura) end.ayah else lastAyahInSura
  val ayah = "${start.sura}/${start.ayah}"
  val title = "$suraName: ${numbers.format(start.ayah)}"
  // one ayah opens in the app when it's installed; app links can't hold a range, so those use quran.com
  return if (endAyah == start.ayah) AyahLink("https://mobile.quran.app/$ayah", title)
  else AyahLink("https://quran.com/$ayah-$endAyah", "$title-${numbers.format(endAyah)}")
}

internal fun formatArabicVerses(
  verses: List<QuranText>,
  numbers: NumberFormat,
  suraName: (Int) -> String
): String = buildString {
  val first = verses.first()
  val last = verses.last()
  append("{ ")
  verses.forEachIndexed { index, verse ->
    if (index > 0) append(' ')
    append(getAyahWithoutBasmallah(verse.sura, verse.ayah, verse.text.trim()))
    if (verses.size > 1) append(" (${numbers.format(verse.ayah)})")
  }
  append(" }\n[${suraName(first.sura)}: ${numbers.format(first.ayah)}")
  if (verses.size > 1) {
    if (first.sura == last.sura) append('-') else append(" - ${suraName(last.sura)}: ")
    append(numbers.format(last.ayah))
  }
  append(']')
}

internal fun formatTranslatedAyah(ayah: QuranAyahInfo, reference: String): String = buildString {
  ayah.arabicText?.let { text ->
    append("{ ${getAyahWithoutBasmallah(ayah.sura, ayah.ayah, text.trim())} }\n[$reference]")
  }
  ayah.translations.forEach { translation ->
    append("\n\n${translation.translation.resolveTranslatorName()}:\n")
    for (segment in translation.segments()) {
      if (segment is TranslationSegment.Text) {
        append(translation.text, segment.range.first, segment.range.last + 1)
      }
    }
  }
  if (ayah.arabicText == null) append("\n-$reference")
}
