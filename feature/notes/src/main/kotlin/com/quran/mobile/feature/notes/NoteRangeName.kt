package com.quran.mobile.feature.notes

import android.content.Context
import com.quran.data.core.QuranConstants
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteRange
import com.quran.page.common.data.QuranNaming
import java.text.NumberFormat

internal fun QuranNaming.noteRangeName(context: Context, range: NoteRange): String =
  noteRangesName(context, listOf(range))

/** Omit the sura only when the heading already names it for the entire set of ranges. */
internal fun QuranNaming.noteRangesName(
  context: Context,
  ranges: List<NoteRange>,
  headingSura: Int? = null
): String {
  val numbers = NumberFormat.getIntegerInstance(context.resources.configuration.locales[0])
  val short = ranges.all { it.start.sura == headingSura && it.end.sura == headingSura }

  fun name(start: SuraAyah, end: SuraAyah): String {
    val first = numbers.format(start.ayah)
    val ayahs = if (start == end) {
      context.getString(R.string.notes_ayah, first)
    } else {
      context.getString(R.string.notes_ayahs, first, numbers.format(end.ayah))
    }
    if (short) return ayahs
    val sura = if (start.sura in QuranConstants.FIRST_SURA..QuranConstants.LAST_SURA) {
      getSuraName(context, start.sura)
    } else {
      numbers.format(start.sura)
    }
    return context.getString(R.string.notes_sura_ayahs, sura, ayahs)
  }

  return ranges.joinToString(context.getString(R.string.notes_range_separator)) { (start, end) ->
    if (start.sura == end.sura) {
      name(start, end)
    } else {
      context.getString(R.string.notes_cross_sura, name(start, start), name(end, end))
    }
  }
}
