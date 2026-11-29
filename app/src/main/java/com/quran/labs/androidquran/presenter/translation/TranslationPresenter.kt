package com.quran.labs.androidquran.presenter.translation

import com.quran.data.core.QuranInfo
import com.quran.data.di.QuranPageScope
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@QuranPageScope
class TranslationPresenter @Inject internal constructor(
  verseLoader: TranslationVerseLoader,
  private val quranSettings: QuranSettings,
  translationListPresenter: TranslationListPresenter,
  private val quranInfo: QuranInfo,
  private val pages: IntArray
) :
  BaseTranslationPresenter<TranslationPresenter.TranslationScreen>(
    verseLoader, translationListPresenter
  ) {

  suspend fun refresh() {
    pages
      .map {
        withContext(Dispatchers.IO) {
          getVerses(
            quranSettings.wantArabicInTranslationView(),
            getTranslations(quranSettings), quranInfo.getVerseRangeForPage(it)
          )
        }
      }
      .onEach { result ->
        val screen = translationScreen
        if (screen != null && result.ayahInformation.isNotEmpty()) {
          screen.setVerses(
            getPage(result.ayahInformation), result.translations.toTypedArray(),
            result.ayahInformation
          )
          screen.updateScrollPosition()
        }
      }
  }

  private fun getPage(result: List<QuranAyahInfo>): Int {
    val firstPage = pages.firstOrNull()
    return if (pages.size == 1 && firstPage != null) {
      firstPage
    } else {
      quranInfo.getPageFromSuraAyah(result[0].sura, result[0].ayah)
    }
  }

  interface TranslationScreen {
    fun setVerses(
      page: Int,
      translations: Array<LocalTranslation>,
      verses: List<@JvmSuppressWildcards QuranAyahInfo>
    )

    fun updateScrollPosition()
  }
}
