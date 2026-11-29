package com.quran.mobile.translation.verse

import com.quran.mobile.translation.model.LocalTranslation

/** Each ayah's texts follow the display order in [translations]. */
data class TranslationVerseResult(
  val translations: List<LocalTranslation>,
  val ayahInformation: List<QuranAyahInfo>
)
