package com.quran.data.source

import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah

/** Arabic text for sharing with apps that use system fonts. */
interface ArabicShareTextSource {
  suspend fun hasArabicSearchDatabase(): Boolean

  suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah): List<QuranText>
}
