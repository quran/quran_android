package com.quran.labs.androidquran.ui

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.preference.PreferenceManager
import android.view.ViewGroup
import androidx.core.view.descendants
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.labs.androidquran.base.TestApplication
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
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.labs.test.FakeSettings
import com.quran.mobile.common.download.DownloadInfo
import com.quran.mobile.feature.pagetheme.PageThemeConstants.PAGE_APPEARANCE_DARK
import com.quran.mobile.feature.pagetheme.PageThemeConstants.PAGE_APPEARANCE_LIGHT
import com.quran.mobile.feature.pagetheme.PageThemeConstants.PAGE_THEME_SEPIA
import com.quran.mobile.feature.sync.ReadingSessionWrites
import com.quran.mobile.translation.model.LocalTranslation
import kotlinx.coroutines.Job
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.time.Duration

@Config(application = TestApplication::class, sdk = [33], qualifiers = "en-w411dp-h891dp")
@RunWith(RobolectricTestRunner::class)
class PagerTranslationTest {
  private lateinit var preferences: SharedPreferences
  private lateinit var settings: QuranSettings
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val range = quranInfo.getVerseRangeForPage(PAGE)
  private val model = FakeTranslationModel()
  private val tracker = LatestPageTracker(
    FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0))
  )

  @Before fun setup() {
    val context = RuntimeEnvironment.getApplication()
    preferences = PreferenceManager.getDefaultSharedPreferences(context)
    preferences.edit().clear().commit()
    QuranSettings.setInstance(null)
    settings = QuranSettings.getInstance(context)
  }

  @After fun tearDown() {
    preferences.edit().clear().commit()
    QuranSettings.setInstance(null)
  }

  @Test fun `changing page colors keeps the reader's place`() {
    settings.pageAppearance = PAGE_APPEARANCE_LIGHT
    withTranslation { controller ->
      val reader = controller.get()
      val page = reader.translationFragment().requireView()
      val list = reader.translationLists().single().layoutManager as LinearLayoutManager
      list.scrollToPosition(LAST_ROW)
      settle()
      val place = list.findFirstCompletelyVisibleItemPosition()
      assertThat(place).isGreaterThan(0)

      val changes = listOf<() -> Unit>(
        { settings.pageTheme = PAGE_THEME_SEPIA },
        { settings.pageAppearance = PAGE_APPEARANCE_DARK },
        { settings.nightModeBackgroundBrightness = 20 }
      )
      for (change in changes) {
        change()
        settle()
        assertThat(list.findFirstCompletelyVisibleItemPosition()).isEqualTo(place)
        assertThat((page.background as ColorDrawable).color).isEqualTo(settings.pageThemeBackgroundColor)
      }
    }
  }

  @Test fun `returning to a translation reloads it`() = withTranslation { controller ->
    controller.pause()
    model.setArabicText(range, (1..VERSES).map { QuranText(3, it, "Arabic") })
    controller.resume()
    controller.get().awaitRows(ROWS + VERSES)
  }

  @Test fun `Arabic text appears once it is downloaded`() = assertDownloadAddsArabic()

  @Config(qualifiers = "en-sw800dp-w1280dp-h800dp-land")
  @Test fun `Arabic text appears once it is downloaded with two pages`() = assertDownloadAddsArabic()

  private fun assertDownloadAddsArabic() = withTranslation { controller ->
    val reader = controller.get()
    model.setArabicText(range, (1..VERSES).map { QuranText(3, it, "Arabic") })
    reader.downloadInfoStreams.emitEvent(DownloadInfo.DownloadBatchSuccess("key", 0, null))
    reader.awaitRows(ROWS + VERSES)
  }

  private fun withTranslation(block: (ActivityController<PagerActivity>) -> Unit) {
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java)
      .putExtra("page", PAGE)
      .putExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, true)
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.create().get()
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start().resume().visible()
      val presenter = translationPresenter()
      when (val fragment = reader.translationFragment()) {
        is TranslationFragment -> {
          fragment.presenter.unbind(fragment)
          fragment.presenter = presenter
          presenter.bind(fragment)
          fragment.refresh()
        }
        is TabletFragment -> {
          fragment.translationPresenter.value.unbind(fragment)
          fragment.translationPresenter = lazyOf(presenter)
          presenter.bind(fragment)
          fragment.refresh()
        }
      }
      reader.awaitRows(ROWS)
      block(controller)
    }
  }

  private fun PagerActivity.translationFragment() = supportFragmentManager.fragments.single {
    // two pages are numbered by the first of them
    it.arguments?.getInt("pageNumber") == if (it is TabletFragment) PAGE - 1 else PAGE
  }

  private fun PagerActivity.translationLists() =
    (translationFragment().requireView() as ViewGroup).descendants.filterIsInstance<RecyclerView>().toList()

  private fun translationPresenter(): TranslationPresenter {
    val translation = LocalTranslation(filename = "test.db")
    model.setTranslationText(
      range, translation.filename, (1..VERSES).map { QuranText(3, it, "Long text ".repeat(100)) }
    )
    val installed = FakeTranslationsDBAdapter().apply { addTranslation(translation) }
    val translations = object : TranslationListPresenter {
      override fun translations() = emptyFlow<List<LocalTranslation>>()
      override fun registerForTranslations(callback: TranslationListCallback) = Job()
    }
    val loader = TranslationVerseLoader(model, installed, TranslationUtil(quranInfo), quranInfo)
    return TranslationPresenter(loader, settings, translations, quranInfo, intArrayOf(PAGE))
  }

  // verses load on another thread
  private fun PagerActivity.awaitRows(expected: Int) {
    val rows = { translationLists().sumOf { it.adapter!!.itemCount } }
    repeat(150) {
      if (rows() != expected) settle(steps = 1)
    }
    assertThat(rows()).isEqualTo(expected)
    settle()
  }

  private fun settle(steps: Int = 10) = repeat(steps) {
    Thread.sleep(20)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
  }

  private companion object {
    const val PAGE = 50
    const val VERSES = 9
    // number, text and spacer for each verse, after the sura header and basmalah
    const val ROWS = 3 * VERSES + 2
    const val LAST_ROW = 20
  }
}
