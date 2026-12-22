package com.quran.data.source

import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah

interface ArabicShareTextSource {
  suspend fun hasArabicSearchDatabase(): Boolean

  suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah): List<QuranText>

  /** Full text for the requested ayat, omitting any unavailable in this mushaf. */
  suspend fun getSharedVerses(ayahs: Set<SuraAyah>): Map<SuraAyah, String>
}
