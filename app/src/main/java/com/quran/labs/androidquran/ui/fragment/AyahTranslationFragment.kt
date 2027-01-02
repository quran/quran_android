package com.quran.labs.androidquran.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.doOnLayout
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quran.data.core.QuranInfo
import com.quran.data.model.VerseRange
import com.quran.data.model.selection.endSuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.presenter.translation.InlineTranslationPresenterFactory
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.helpers.SlidingPagerAdapter
import com.quran.labs.androidquran.view.InlineTranslationView
import com.quran.mobile.di.AyahActionFragmentProvider
import com.quran.mobile.feature.translation.inline.InlineTranslationContent
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.abs

class AyahTranslationFragment : AyahActionFragment() {
  @Inject lateinit var quranInfo: QuranInfo
  @Inject lateinit var presenterFactory: InlineTranslationPresenterFactory

  private val verseRange = MutableStateFlow<VerseRange?>(null)

  object Provider : AyahActionFragmentProvider {
    override val order = SlidingPagerAdapter.TRANSLATION_PAGE
    override val iconResId = R.drawable.ic_translation
    override fun newAyahActionFragment() = AyahTranslationFragment()
  }

  override fun onAttach(context: Context) {
    super.onAttach(context)
    (activity as? PagerActivity)?.pagerActivityComponent?.inject(this)
  }

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
    val states = presenterFactory.create(verseRange).states()
    var lastScroll: Pair<VerseRange, Int>? = null
    return ComposeView(requireContext()).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
      setContent {
        val state = states.collectAsStateWithLifecycle(initialValue = null).value ?: return@setContent
        QuranTheme {
          InlineTranslationContent(
            state = state,
            onNextAyah = {
              readingEventPresenter.selectNextAyah(fallback = end)
              showPageOfSelectedAyah()
            },
            onPreviousAyah = {
              readingEventPresenter.selectPreviousAyah(fallback = end)
              showPageOfSelectedAyah()
            },
            onManageTranslations = { (activity as? PagerActivity)?.startTranslationManager() }
          ) { verses ->
            key(verses.range) {
              AndroidView(
                factory = { context ->
                  InlineTranslationView(context).apply {
                    val saved = lastScroll
                    lastScroll = null
                    if (saved?.first == verses.range) {
                      doOnLayout { scrollTo(0, saved.second) }
                    }
                  }
                },
                // keeps scrolled text from drawing over the header
                modifier = Modifier.fillMaxSize().clipToBounds(),
                onRelease = { lastScroll = verses.range to it.scrollY },
                update = {
                  it.setAyahs(
                    verses.result.translations,
                    verses.result.verses,
                    verses.translationTextSize,
                    verses.ayahTextSize
                  )
                }
              )
            }
          }
        }
      }
    }
  }

  private fun showPageOfSelectedAyah() {
    val ayah = readingEventPresenter.currentAyahSelection().endSuraAyah() ?: return
    (activity as? PagerActivity)?.ensurePage(ayah.sura, ayah.ayah)
  }

  override fun refreshView() {
    val start = start
    val end = end
    if (start != null && end != null) {
      verseRange.value =
        VerseRange(start.sura, start.ayah, end.sura, end.ayah, 1 + abs(quranInfo.diff(start, end)))
    }
  }
}
