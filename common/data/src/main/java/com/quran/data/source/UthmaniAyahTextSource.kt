package com.quran.data.source

import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah

/**
 * Text has no prefixed basmallah and must be drawn in the mushaf's own font.
 * Verses follow reading order. Returns an empty list if the Arabic database isn't installed.
 */
interface UthmaniAyahTextSource {
  suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText>
}
