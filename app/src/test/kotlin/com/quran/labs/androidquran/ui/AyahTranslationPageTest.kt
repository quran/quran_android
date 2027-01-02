package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.startSuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.fakes.FakeTranslationModel
import com.quran.labs.androidquran.fakes.FakeTranslationsDBAdapter
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.presenter.translation.InlineTranslationPresenterFactory
import com.quran.labs.androidquran.presenter.translationlist.TranslationListCallback
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.ui.fragment.AyahTranslationFragment
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.labs.androidquran.view.SlidingUpPanelLayout
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import com.quran.mobile.translation.model.LocalTranslation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@Config(application = TestApplication::class, sdk = [33], qualifiers = "en-w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class AyahTranslationPageTest {
  @get:Rule val compose = createEmptyComposeRule()

  private val tracker = LatestPageTracker(
    FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0))
  )

  @Test fun `the page turns with the ayah in the translation panel`() = withReader { reader ->
    val lastOnPage = reader.lastAyahOn(PAGE)
    val firstOnNextPage = SuraAyah(lastOnPage.sura, lastOnPage.ayah + 1)

    reader.select(SuraAyah(lastOnPage.sura, lastOnPage.ayah - 1))
    press("Next")
    reader.assertShows(lastOnPage, PAGE)
    press("Next")
    reader.assertShows(firstOnNextPage, PAGE + 1)

    press("Previous")
    reader.assertShows(lastOnPage, PAGE)
  }

  @Config(qualifiers = "en-sw800dp-w1280dp-h800dp-land")
  @Test fun `two pages only turn when the ayah is on neither of them`() = withReader { reader ->
    reader.select(reader.lastAyahOn(PAGE - 1))
    val bothPages = reader.position
    press("Next")
    assertThat(reader.position).isEqualTo(bothPages)

    reader.select(reader.lastAyahOn(PAGE))
    press("Next")
    assertThat(reader.position).isEqualTo(reader.quranInfo.getPositionFromPage(PAGE + 1, true))
    press("Previous")
    assertThat(reader.position).isEqualTo(bothPages)
  }

  private fun withReader(test: (PagerActivity) -> Unit) {
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java).putExtra("page", PAGE)
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.get()
      reader.supportFragmentManager.registerFragmentLifecycleCallbacks(useFakeTranslations, false)
      controller.create()
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start().resume().visible()
      reader.findViewById<SlidingUpPanelLayout>(R.id.sliding_panel).showPane()
      settle()
      test(reader)
    }
  }

  private val useFakeTranslations = object : FragmentManager.FragmentLifecycleCallbacks() {
    override fun onFragmentCreated(manager: FragmentManager, fragment: Fragment, state: Bundle?) {
      if (fragment is AyahTranslationFragment) fragment.presenterFactory = presenterFactory()
    }
  }

  private fun presenterFactory(): InlineTranslationPresenterFactory {
    val quranInfo = QuranInfo(MadaniDataSource())
    val translation = LocalTranslation(filename = "test.db")
    val installed = FakeTranslationsDBAdapter().apply { addTranslation(translation) }
    val translations = object : TranslationListPresenter {
      override fun translations() = flowOf(listOf(translation))
      override fun registerForTranslations(callback: TranslationListCallback) = Job()
    }
    val loader = TranslationVerseLoader(FakeTranslationModel(), installed, TranslationUtil(quranInfo), quranInfo)
    return InlineTranslationPresenterFactory(FakeSettings(), translations, loader)
  }

  private fun PagerActivity.lastAyahOn(page: Int): SuraAyah {
    val range = quranInfo.getVerseRangeForPage(page)
    return SuraAyah(range.endingSura, range.endingAyah)
  }

  private fun PagerActivity.select(ayah: SuraAyah) {
    readingEventPresenter.onAyahSelection(AyahSelection.Ayah(ayah))
    settle()
  }

  private val PagerActivity.position: Int
    get() = findViewById<ViewPager>(R.id.quran_pager).currentItem

  private fun PagerActivity.assertShows(ayah: SuraAyah, page: Int) {
    assertThat(readingEventPresenter.currentAyahSelection().startSuraAyah()).isEqualTo(ayah)
    assertThat(quranInfo.getPageFromPosition(position, false)).isEqualTo(page)
  }

  private fun press(button: String) {
    compose.onNodeWithContentDescription(button).performClick()
    settle()
  }

  private fun settle() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))

  private companion object {
    // on the left when two pages are showing
    const val PAGE = 50
  }
}
