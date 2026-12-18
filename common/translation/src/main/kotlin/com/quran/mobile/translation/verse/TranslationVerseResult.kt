package com.quran.mobile.translation.verse

import com.quran.mobile.translation.model.LocalTranslation

/** [translations] are the translations being shown, in display order. */
data class TranslationVerseResult(
  val translations: List<LocalTranslation>,
  val verses: List<QuranAyahInfo>
)
