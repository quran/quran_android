package com.quran.mobile.feature.translation.inline

import com.quran.data.model.VerseRange
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationVerseResult

data class InlineTranslationState(
  val translations: List<LocalTranslation>,
  val activeFilenames: Set<String>,
  val body: InlineTranslationBody,
  val onTranslationsSelected: (Set<String>) -> Unit
)

sealed interface InlineTranslationBody {
  data object Loading : InlineTranslationBody
  data object Empty : InlineTranslationBody
  data class Verses(
    val range: VerseRange,
    val result: TranslationVerseResult,
    val translationTextSize: Int,
    val ayahTextSize: Int
  ) : InlineTranslationBody {
    val showTranslatorNames: Boolean
      get() = result.translations.size > 1
  }
}
