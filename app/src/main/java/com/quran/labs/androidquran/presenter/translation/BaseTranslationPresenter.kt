package com.quran.labs.androidquran.presenter.translation

import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationVerseResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

open class BaseTranslationPresenter<T : Any> internal constructor(
  private val verseLoader: TranslationVerseLoader,
  private val translationListPresenter: TranslationListPresenter
) : Presenter<T> {
  private var bindScope: CoroutineScope? = null

  var translationScreen: T? = null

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
    bindScope?.cancel()
    val scope = MainScope()
    bindScope = scope
    translationScreen = what
    translationListPresenter.translations()
      .onEach(::onAvailableTranslationsChanged)
      .launchIn(scope)
  }

  override fun unbind(what: T) {
    if (translationScreen === what) {
      translationScreen = null
      bindScope?.cancel()
      bindScope = null
    }
  }
}
