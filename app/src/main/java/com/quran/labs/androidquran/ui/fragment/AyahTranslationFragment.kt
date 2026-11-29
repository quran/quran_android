package com.quran.labs.androidquran.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.quran.data.core.QuranInfo
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.presenter.translation.InlineTranslationPresenterFactory
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.helpers.SlidingPagerAdapter
import com.quran.labs.androidquran.ui.util.TranslationsSpinnerAdapter
import com.quran.labs.androidquran.view.InlineTranslationView
import com.quran.labs.androidquran.view.QuranSpinner
import com.quran.mobile.di.AyahActionFragmentProvider
import com.quran.mobile.feature.translation.inline.InlineTranslationBody
import com.quran.mobile.feature.translation.inline.InlineTranslationState
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs

class AyahTranslationFragment : AyahActionFragment() {
  @Inject lateinit var quranInfo: QuranInfo
  @Inject lateinit var presenterFactory: InlineTranslationPresenterFactory

  private val verseRange = MutableStateFlow<VerseRange?>(null)

  object Provider : AyahActionFragmentProvider {
    override val order = SlidingPagerAdapter.TRANSLATION_PAGE
    override val iconResId = com.quran.labs.androidquran.common.toolbar.R.drawable.ic_translation
    override fun newAyahActionFragment() = AyahTranslationFragment()
  }

  override fun onAttach(context: Context) {
    super.onAttach(context)
    (activity as? PagerActivity)?.pagerActivityComponent?.inject(this)
  }

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
    return inflater.inflate(R.layout.translation_panel, container, false)
  }

  override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
    super.onViewCreated(view, savedInstanceState)
    val presenter = presenterFactory.create(verseRange)
    val translationView = view.findViewById<InlineTranslationView>(R.id.translation_view)
    val translator = view.findViewById<QuranSpinner>(R.id.translator)
    val progress = view.findViewById<View>(R.id.progress)
    val emptyState = view.findViewById<View>(R.id.empty_state)
    val controls = view.findViewById<View>(R.id.controls)
    controls.findViewById<View>(R.id.next_ayah).setOnClickListener { readingEventPresenter.selectNextAyah() }
    controls.findViewById<View>(R.id.previous_ayah).setOnClickListener { readingEventPresenter.selectPreviousAyah() }
    view.findViewById<View>(R.id.get_translations_button).setOnClickListener {
      (activity as? PagerActivity)?.startTranslationManager()
    }
    ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
      val bottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
      controls.updatePadding(bottom = bottom)
      translationView.updatePadding(bottom = bottom)
      insets
    }

    var previous: InlineTranslationState? = null
    var displayedRange: VerseRange? = null
    viewLifecycleOwner.lifecycleScope.launch {
      viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        presenter.states().collect { state ->
          val old = previous
          if (old == null || state.translations != old.translations || state.activeFilenames != old.activeFilenames) {
            translator.showTranslations(state)
          }
          val body = state.body
          translator.isVisible = state.translations.isNotEmpty()
          controls.isVisible = state.translations.isNotEmpty()
          progress.isVisible = body == InlineTranslationBody.Loading
          emptyState.isVisible = body == InlineTranslationBody.Empty
          translationView.isVisible = body is InlineTranslationBody.Verses
          if (body is InlineTranslationBody.Verses && body != old?.body) {
            translationView.setAyahs(body.result.translations.toTypedArray(), body.result.ayahInformation)
            if (body.range != displayedRange) {
              translationView.resetScroll()
            }
            displayedRange = body.range
          }
          previous = state
        }
      }
    }
  }

  private fun QuranSpinner.showTranslations(state: InlineTranslationState) {
    if (state.translations.isEmpty()) return
    val titles = state.translations.map { it.resolveTranslatorName() }.toTypedArray()
    // The legacy picker edits its set in place before reporting a selection.
    val selected = state.activeFilenames.toMutableSet()
    val current = adapter as? TranslationsSpinnerAdapter
    if (current == null) {
      val onSelected = state.onTranslationsSelected
      adapter = TranslationsSpinnerAdapter(
        context, R.layout.translation_ab_spinner_item, titles, state.translations, selected
      ) { onSelected(it.toSet()) }
    } else {
      current.updateItems(titles, state.translations, selected)
    }
  }

  override fun refreshView() {
    val start = start ?: return
    val end = end ?: return
    verseRange.value = VerseRange(start.sura, start.ayah, end.sura, end.ayah, 1 + abs(quranInfo.diff(start, end)))
  }
}
