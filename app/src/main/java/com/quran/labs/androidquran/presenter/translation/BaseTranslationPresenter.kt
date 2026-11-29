package com.quran.labs.androidquran.presenter.translation

import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationVerseResult
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

open class BaseTranslationPresenter<T : Any> internal constructor(
  private val verseLoader: TranslationVerseLoader,
  translationListPresenter: TranslationListPresenter
) : Presenter<T> {
  private val scope = MainScope()

  var translationScreen: T? = null

  init {
    translationListPresenter.translations()
      .onEach(::onAvailableTranslationsChanged)
      .launchIn(scope)
  }

  protected suspend fun getVerses(
    getArabic: Boolean,
    translationsFileNames: List<String>,
    verseRange: VerseRange
  ): TranslationVerseResult = verseLoader.load(verseRange, translationsFileNames, getArabic)

  fun getTranslations(quranSettings: QuranSettings): List<String> {
    return ArrayList(quranSettings.activeTranslations)
  }

  open fun onAvailableTranslationsChanged(localTranslations: List<LocalTranslation>) {
  }

  override fun bind(what: T) {
    translationScreen = what
  }

  override fun unbind(what: T) {
    translationScreen = null
  }
}
