package com.quran.labs.androidquran.ui.fragment

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.helpers.SlidingPagerAdapter
import com.quran.mobile.di.AyahActionFragmentProvider
import com.quran.mobile.feature.mutashabihat.R
import com.quran.mobile.feature.mutashabihat.presenter.MutashabihatPresenter
import com.quran.mobile.feature.mutashabihat.presenter.MutashabihatState
import com.quran.mobile.feature.mutashabihat.ui.MutashabihatContent
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.MutableStateFlow

/** Shows the ayat that share a phrase with the selected ayah. */
class AyahMutashabihatFragment : AyahActionFragment() {
  @Inject lateinit var quranInfo: QuranInfo
  @Inject lateinit var quranNaming: QuranNaming
  @Inject lateinit var presenter: MutashabihatPresenter
  @Inject lateinit var typefaceProvider: UthmaniTypefaceProvider

  private val selectedAyah = MutableStateFlow<SuraAyah?>(null)

  object Provider : AyahActionFragmentProvider {
    override val order = SlidingPagerAdapter.MUTASHABIHAT_PAGE
    override val iconResId = R.drawable.ic_mutashabihat
    override fun newAyahActionFragment() = AyahMutashabihatFragment()
  }

  override fun onAttach(context: Context) {
    super.onAttach(context)
    (activity as? PagerActivity)?.pagerActivityComponent?.inject(this)
  }

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
    val states = presenter.states(selectedAyah)
    return ComposeView(requireContext()).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
      setContent {
        val state = states.collectAsStateWithLifecycle(initialValue = MutashabihatState.Loading).value
        QuranTheme {
          MutashabihatContent(
            state = state,
            uthmaniTypeface = typefaceProvider.typeface(),
            ayahName = { quranNaming.getSuraAyahString(context, it.sura, it.ayah) },
            onAyahClick = ::openAyah
          )
        }
      }
    }
  }

  override fun refreshView() {
    selectedAyah.value = start
  }

  private fun openAyah(ayah: SuraAyah) {
    val page = quranInfo.getPageFromSuraAyah(ayah.sura, ayah.ayah)
    (activity as? PagerActivity)?.jumpToAndHighlight(page, ayah.sura, ayah.ayah)
  }
}
