package com.quran.page.common.data

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.quran.data.core.getAyahWithoutBasmallah
import com.quran.data.model.QuranText
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.util.Locale

/** Share Ayah Text for a non-empty range of [verses] in reading order. */
fun QuranNaming.formatArabicVerses(context: Context, verses: List<QuranText>): String {
  val locale = AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()
  return formatArabicVerses(verses, NumberFormat.getNumberInstance(locale)) { getSuraName(context, it) }
}

internal fun formatArabicVerses(
  verses: List<QuranText>,
  numbers: NumberFormat,
  suraName: (Int) -> String
): String = buildString {
  val first = verses.first()
  val last = verses.last()
  append("{ ")
  append(joinArabicVerses(verses, numbers))
  append(" }\n[${suraName(first.sura)}: ${numbers.format(first.ayah)}")
  if (verses.size > 1) {
    if (first.sura == last.sura) append('-') else append(" - ${suraName(last.sura)}: ")
    append(numbers.format(last.ayah))
  }
  append(']')
}

/** Joins [verses] in the given order, numbering multiple ayat with Arabic-Indic digits by default. */
fun joinArabicVerses(
  verses: List<QuranText>,
  numbers: NumberFormat = DecimalFormat("0", DecimalFormatSymbols(Locale.ROOT).apply { zeroDigit = '٠' })
): String = buildString {
  verses.forEachIndexed { index, verse ->
    if (index > 0) append(' ')
    append(getAyahWithoutBasmallah(verse.sura, verse.ayah, verse.text.trim()))
    if (verses.size > 1) append(" (${numbers.format(verse.ayah)})")
  }
}
