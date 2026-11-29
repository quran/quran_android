package com.quran.mobile.feature.translation.inline

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import com.quran.data.dao.Settings
import com.quran.data.model.VerseRange
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationVerseResult
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class InlineTranslationPresenter(
  private val verseRange: StateFlow<VerseRange?>,
  private val translations: Flow<List<LocalTranslation>>,
  private val settings: Settings,
  private val loadVerses: suspend (VerseRange, Set<String>) -> TranslationVerseResult
) {
  private val activeFilenames = settings.activeTranslationsFlow()

  fun states(): Flow<InlineTranslationState> = moleculeFlow(RecompositionMode.Immediate) { present() }

  @Composable
  fun present(): InlineTranslationState {
    val range = verseRange.collectAsState().value
    val catalog = translations.collectAsState(null).value
    val selected = activeFilenames.collectAsState(null).value
    val body = when {
      catalog == null -> InlineTranslationBody.Loading
      catalog.isEmpty() -> InlineTranslationBody.Empty
      range == null || selected == null -> InlineTranslationBody.Loading
      else -> {
        // keep the verses visible while changing translations for the same range.
        val loaded = remember(range) { mutableStateOf<InlineTranslationBody>(InlineTranslationBody.Loading) }
        LaunchedEffect(range, catalog, selected) {
          val result = loadVerses(range, selected)
          loaded.value = if (result.ayahInformation.isEmpty()) {
            InlineTranslationBody.Empty
          } else {
            InlineTranslationBody.Verses(range, result)
          }
        }
        loaded.value
      }
    }
    return InlineTranslationState(catalog.orEmpty(), selected.orEmpty(), body, settings::setActiveTranslations)
  }
}
