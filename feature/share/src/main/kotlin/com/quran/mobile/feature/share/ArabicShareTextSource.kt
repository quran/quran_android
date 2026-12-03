package com.quran.mobile.feature.share

import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah

interface ArabicShareTextSource {
  suspend fun hasArabicSearchDatabase(): Boolean

  suspend fun readVerses(start: SuraAyah, end: SuraAyah): List<QuranText>
}
