package com.quran.labs.androidquran.presenter.translation

import com.quran.data.dao.Settings
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.mobile.feature.translation.inline.InlineTranslationPresenter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.StateFlow

class InlineTranslationPresenterFactory @Inject constructor(
  private val settings: Settings,
  private val translationListPresenter: TranslationListPresenter,
  private val verseLoader: TranslationVerseLoader
) {
  fun create(verseRange: StateFlow<VerseRange?>) = InlineTranslationPresenter(
    verseRange = verseRange,
    translations = translationListPresenter.translations(),
    settings = settings,
    loadVerses = { range, filenames -> verseLoader.load(range, filenames, includeArabic = false) }
  )
}
