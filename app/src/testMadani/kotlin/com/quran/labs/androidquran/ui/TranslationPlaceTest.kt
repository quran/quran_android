package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.preference.PreferenceManager
import android.view.ViewGroup
import androidx.core.content.edit
import androidx.core.view.descendants
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.fakes.FakeTranslationModel
import com.quran.labs.androidquran.fakes.FakeTranslationsDBAdapter
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.model.translation.TranslationVerseLoader
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.presenter.translation.TranslationPresenter
import com.quran.labs.androidquran.presenter.translationlist.TranslationListCallback
import com.quran.labs.androidquran.presenter.translationlist.TranslationListPresenter
import com.quran.labs.androidquran.ui.fragment.TabletFragment
import com.quran.labs.androidquran.ui.fragment.TranslationFragment
import com.quran.labs.androidquran.ui.helpers.QuranPageAdapter
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@Config(application = TestApplication::class, sdk = [33], qualifiers = "en-w411dp-h891dp-port")
@RunWith(RobolectricTestRunner::class)
class TranslationPlaceTest {
  private val preferences by lazy {
    PreferenceManager.getDefaultSharedPreferences(RuntimeEnvironment.getApplication())
  }
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val model = FakeTranslationModel()
  private var canLoadVerses = true
  private val tracker = LatestPageTracker(
    FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0))
  )

  @Before fun setup() {
    preferences.edit(commit = true) { clear() }
    setText("Text ".repeat(20))
  }

  @After fun tearDown() {
    preferences.edit(commit = true) { clear() }
    QuranSettings.setInstance(null)
  }

  @Test fun `rotating keeps the ayah`() {
    val state = read { it.page(LEFT_PAGE).scrollTo(AYAH) }
    landscape()
    read(state) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Test fun `rotating in the middle of a long ayah keeps the ayah`() {
    setText("Line\n".repeat(100))
    val state = read {
      it.page(LEFT_PAGE).scrollTo(AYAH, row = 1, top = -20)
      assertThat(it.page(LEFT_PAGE).childCount).isEqualTo(1)
    }
    landscape()
    read(state) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Test fun `rotating after going to an ayah doesn't show the long one before it instead`() {
    setText("Line\n".repeat(100))
    val state = read {
      it.page(LEFT_PAGE).scrollTo(AYAH)
      assertThat(it.page(LEFT_PAGE).getChildAt(0).bottom).isGreaterThan(0)
    }
    landscape()
    read(state) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Test fun `recreating the reader before the verses load keeps the ayah`() {
    val state = read { it.page(LEFT_PAGE).scrollTo(AYAH) }
    val unloaded = readWithoutVerses(state)
    read(unloaded) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Config(qualifiers = TABLET)
  @Test fun `switching between one and two pages keeps the ayah`() {
    val onePage = read { it.page(LEFT_PAGE).scrollTo(AYAH) }
    landscape()
    val twoPages = read(onePage) {
      assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH)
      assertThat(it.page(RIGHT_PAGE).ayah()).isEqualTo(1)
    }
    portrait()
    read(twoPages) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Config(qualifiers = TABLET)
  @Test fun `switching to two pages and back before the verses load keeps the ayah`() {
    val onePage = read { it.page(LEFT_PAGE).scrollTo(AYAH) }
    landscape()
    val unloaded = readWithoutVerses(onePage)
    portrait()
    read(unloaded) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Config(qualifiers = TABLET)
  @Test fun `recreating the reader keeps the ayah on both pages`() {
    landscape()
    val state = read {
      it.page(RIGHT_PAGE).scrollTo(AYAH + 1)
      it.page(LEFT_PAGE).scrollTo(AYAH)
    }
    read(state) {
      assertThat(it.page(RIGHT_PAGE).ayah()).isEqualTo(AYAH + 1)
      assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH)
    }
  }

  @Config(qualifiers = TABLET)
  @Test fun `rotating to and from a split screen keeps the ayah`() {
    preferences.edit(commit = true) { putBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, true) }
    val onePage = read { it.page(LEFT_PAGE).scrollTo(AYAH) }
    landscape()
    val split = read(onePage) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
    portrait()
    read(split) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(AYAH) }
  }

  @Config(qualifiers = TABLET)
  @Test fun `rotating to and from a split screen keeps the page`() {
    preferences.edit(commit = true) { putBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, true) }
    val onePage = read { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(1) }
    landscape()
    val split = read(onePage) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(1) }
    portrait()
    read(split) { assertThat(it.page(LEFT_PAGE).ayah()).isEqualTo(1) }
  }

  private fun readWithoutVerses(state: Bundle): Bundle {
    canLoadVerses = false
    return read(state) { assertThat(it.page(LEFT_PAGE).adapter!!.itemCount).isEqualTo(0) }
      .also { canLoadVerses = true }
  }

  /** Opens the reader, leaves it again, and returns what it saved. */
  private fun read(state: Bundle? = null, block: (PagerActivity) -> Unit): Bundle {
    val saved = Bundle()
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java)
      .putExtra("page", LEFT_PAGE)
      .putExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, true)
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.get()
      reader.supportFragmentManager.registerFragmentLifecycleCallbacks(useFakeTranslations, false)
      controller.create(state)
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start()
      if (state != null) controller.restoreInstanceState(state)
      controller.resume().visible()
      settle()
      block(reader)
      controller.pause().stop().saveInstanceState(saved)
    }
    return saved
  }

  private val useFakeTranslations = object : FragmentManager.FragmentLifecycleCallbacks() {
    override fun onFragmentCreated(manager: FragmentManager, fragment: Fragment, state: Bundle?) {
      val page = fragment.arguments?.getInt("pageNumber") ?: return
      val split = QuranSettings.getInstance(fragment.requireContext()).isQuranSplitWithTranslation
      if (fragment is TranslationFragment) {
        fragment.presenter = translationPresenter(page)
      } else if (fragment is TabletFragment) {
        val pages = if (split) intArrayOf(page) else intArrayOf(page, page + 1)
        fragment.translationPresenter = lazyOf(translationPresenter(*pages))
      }
    }
  }

  private fun translationPresenter(vararg pages: Int): TranslationPresenter {
    val installed = FakeTranslationsDBAdapter().apply { addTranslation(LocalTranslation(filename = TRANSLATION)) }
    val translations = object : TranslationListPresenter {
      override fun translations() = emptyFlow<List<LocalTranslation>>()
      override fun registerForTranslations(callback: TranslationListCallback) = Job()
    }
    val slowModel = object : TranslationModel by model {
      override suspend fun getTranslationFromDatabase(verses: VerseRange, db: String): List<QuranText> {
        if (!canLoadVerses) awaitCancellation()
        return model.getTranslationFromDatabase(verses, db)
      }
    }
    val loader = TranslationVerseLoader(slowModel, installed, TranslationUtil(quranInfo), quranInfo)
    val settings = QuranSettings.getInstance(RuntimeEnvironment.getApplication())
    return TranslationPresenter(loader, settings, translations, quranInfo, pages)
  }

  private fun setText(text: String) {
    listOf(RIGHT_PAGE, LEFT_PAGE).forEach { page ->
      val range = quranInfo.getVerseRangeForPage(page)
      model.setTranslationText(
        range, TRANSLATION, (1..range.endingAyah).map { QuranText(range.startSura, it, text) }
      )
    }
  }

  /** The list of translations for a page that's showing. */
  private fun PagerActivity.page(page: Int): RecyclerView {
    val pager = findViewById<ViewPager>(R.id.quran_pager)
    val current = (pager.adapter as QuranPageAdapter).getFragmentIfExists(pager.currentItem)
    val first = current.requireArguments().getInt("pageNumber")
    val lists = (current.requireView() as ViewGroup).descendants.filterIsInstance<RecyclerView>().toList()
    // the second page is on the left
    val pages = if (lists.size == 2) listOf(first + 1, first) else listOf(first)
    assertThat(pages).contains(page)
    return lists[pages.indexOf(page)]
  }

  /** The ayah where jumps and audio scroll to. */
  private fun RecyclerView.ayah(): Int {
    val row = getChildLayoutPosition(findChildViewUnder(width / 2f, TOP.toFloat())!!)
    return (row - HEADERS).coerceAtLeast(0) / ROWS + 1
  }

  private fun RecyclerView.scrollTo(ayah: Int, row: Int = 0, top: Int = TOP) {
    (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(HEADERS + (ayah - 1) * ROWS + row, top)
    settle()
    assertThat(ayah()).isEqualTo(ayah)
  }

  private fun landscape() = RuntimeEnvironment.setQualifiers(
    if (isTablet()) "+w1280dp-h800dp-land" else "+w891dp-h411dp-land"
  )

  private fun portrait() = RuntimeEnvironment.setQualifiers("+w800dp-h1280dp-port")

  private fun isTablet() =
    RuntimeEnvironment.getApplication().resources.configuration.smallestScreenWidthDp >= 800

  // verses load on another thread
  private fun settle(steps: Int = 15) = repeat(steps) {
    Thread.sleep(20)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
  }

  private companion object {
    const val TABLET = "en-sw800dp-w800dp-h1280dp-port"
    const val TRANSLATION = "test.db"

    // surahs 80 and 81, one on each page
    const val RIGHT_PAGE = 585
    const val LEFT_PAGE = 586
    const val AYAH = 10
    const val TOP = 64

    // the sura header and basmalah, then the number, text and spacer for each ayah
    const val HEADERS = 2
    const val ROWS = 3
  }
}
