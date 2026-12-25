package com.quran.mobile.feature.notes.presenter

import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

private const val MAX_PREVIEW_CHARS = 1_024

internal suspend fun UthmaniAyahTextSource.readNoteVersePreview(ranges: List<NoteRange>): String? {
  val text = StringBuilder()
  var firstAyah: Int? = null
  var numbers: DecimalFormat? = null
  for ((start, end) in ranges) {
    for (verse in getUthmaniVerses(start, end)) {
      if (firstAyah == null) {
        firstAyah = verse.ayah
        text.append(verse.text.trim())
      } else {
        if (numbers == null) {
          // The mushaf font draws the ayah ornament around bare Arabic-Indic digits.
          numbers = DecimalFormat("0", DecimalFormatSymbols(Locale.ROOT).apply { zeroDigit = '٠' })
          text.append(' ').append(numbers.format(firstAyah))
        }
        text.append(' ').append(verse.text.trim()).append(' ').append(numbers.format(verse.ayah))
      }
      if (text.length >= MAX_PREVIEW_CHARS) return text.substring(0, MAX_PREVIEW_CHARS)
    }
  }
  return text.toString().ifEmpty { null }
}
