package com.quran.data.source

import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah

/**
 * Text has no prefixed basmallah and must be drawn in the mushaf's own font.
 * Ranges follow reading order. Batch reads omit ayat unavailable in this mushaf.
 * Both reads check for the Arabic database and return empty results if it isn't installed.
 */
interface UthmaniAyahTextSource {
  suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText>

  suspend fun getUthmaniVerses(ayahs: Set<SuraAyah>): Map<SuraAyah, String>
}
