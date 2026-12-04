package com.quran.labs.androidquran.ui.helpers

import android.app.Activity
import android.hardware.display.DisplayManager
import android.view.Display
import android.widget.FrameLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentActivity
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeCoordinatesModel
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.fakes.FakeQuranFileUtils
import com.quran.labs.androidquran.fakes.FakeQuranPageLoader
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.presenter.quran.QuranPagePresenter
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerPresenter
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.di.QuranReadingPageComponent
import com.quran.mobile.di.QuranReadingPageComponentProvider
import com.quran.reading.common.ReadingEventPresenter
import com.quran.recitation.events.RecitationEventPresenter
import com.quran.recitation.presenter.RecitationHighlightsPresenter
import com.quran.recitation.presenter.RecitationPopupPresenter
import com.quran.recitation.presenter.RecitationPresenter
import io.reactivex.rxjava3.core.Observable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranPageAdapterPoolingTest {

  private lateinit var quranInfo: QuranInfo

  @Before
  fun setUp() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    QuranSettings.setInstance(null)
    quranInfo = QuranInfo(MadaniDataSource())
  }

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
    Dispatchers.resetMain()
  }

  @Test
  fun `SingleArabicPage without pageViewFactory pools and rebinds PooledQuranImagePageView with zero fragments`() {
    val activity = Robolectric.buildActivity(TestPooledHostActivity::class.java).setup().get()
    val container = FrameLayout(activity).apply { id = android.R.id.content }
    activity.setContentView(container)

    val adapter = QuranPageAdapter(
      fm = activity.supportFragmentManager,
      isDualPages = false,
      isShowingTranslation = false,
      quranInfo = quranInfo,
      isSplitScreen = false,
      pageViewFactory = null
    )

    // Instantiate first page (position 0 -> page 604 in RTL Madani)
    adapter.startUpdate(container)
    val item0 = adapter.instantiateItem(container, 0)
    adapter.finishUpdate(container)

    assertThat(item0).isInstanceOf(PooledQuranImagePageView::class.java)
    val firstView = item0 as PooledQuranImagePageView
    assertThat(firstView.currentPageForTest()).isEqualTo(quranInfo.getPageFromPosition(0, false))
    assertThat(adapter.getActiveViewIfExists(0)).isSameInstanceAs(firstView)
    assertThat(activity.supportFragmentManager.fragments).isEmpty()
    assertThat(activity.injectionCount).isEqualTo(1)

    // Destroy position 0 -> view moves into pool instead of FragmentManager removal
    adapter.startUpdate(container)
    adapter.destroyItem(container, 0, firstView)
    adapter.finishUpdate(container)
    assertThat(adapter.pooledViewCountForTest()).isEqualTo(1)
    assertThat(adapter.getActiveViewIfExists(0)).isNull()

    // Instantiate position 2 -> reuses EXACT same PooledQuranImagePageView with ZERO new DI injection or fragments
    adapter.startUpdate(container)
    val item2 = adapter.instantiateItem(container, 2)
    adapter.finishUpdate(container)

    assertThat(item2).isSameInstanceAs(firstView)
    assertThat(firstView.currentPageForTest()).isEqualTo(quranInfo.getPageFromPosition(2, false))
    assertThat(adapter.pooledViewCountForTest()).isEqualTo(0)
    assertThat(activity.supportFragmentManager.fragments).isEmpty()
    assertThat(activity.injectionCount).isEqualTo(1)

    adapter.clearViewPool()
  }

  @Test
  fun `translation mode and dual-page mode preserve FragmentStatePagerAdapter path`() {
    val activity = Robolectric.buildActivity(TestPooledHostActivity::class.java).setup().get()
    val container = FrameLayout(activity).apply { id = android.R.id.content }
    activity.setContentView(container)

    val translationAdapter = QuranPageAdapter(
      fm = activity.supportFragmentManager,
      isDualPages = false,
      isShowingTranslation = true,
      quranInfo = quranInfo,
      isSplitScreen = false,
      pageViewFactory = null
    )
    assertThat(translationAdapter.getItem(0)).isInstanceOf(Fragment::class.java)
    assertThat(translationAdapter.getActiveViewIfExists(0)).isNull()

    val dualAdapter = QuranPageAdapter(
      fm = activity.supportFragmentManager,
      isDualPages = true,
      isShowingTranslation = false,
      quranInfo = quranInfo,
      isSplitScreen = false,
      pageViewFactory = null
    )
    assertThat(dualAdapter.getItem(0)).isInstanceOf(Fragment::class.java)
    assertThat(dualAdapter.getActiveViewIfExists(0)).isNull()
  }

  class TestPooledHostActivity : FragmentActivity(), QuranReadingPageComponentProvider {
    var injectionCount = 0
    private val quranInfo = QuranInfo(MadaniDataSource())
    private val readingEventPresenter = ReadingEventPresenter(quranInfo)

    override fun provideQuranReadingPageComponent(vararg pages: Int): QuranReadingPageComponent {
      val display = getSystemService(DisplayManager::class.java)
        .getDisplay(Display.DEFAULT_DISPLAY)!!
      val pageProvider = FakePageProvider()
      val screenInfo = QuranScreenInfo(
        this,
        display,
        pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
      )
      val coordsModel = FakeCoordinatesModel().apply {
        pageCoordinatesResult = Observable.empty()
      }
      val pageLoader = FakeQuranPageLoader().apply {
        loadPagesResult = Observable.empty()
      }
      val settings = QuranSettings.getInstance(this)
      val displayData = QuranDisplayData(quranInfo)

      return object : QuranReadingPageComponent, PooledQuranImagePageViewInjector {
        override fun inject(view: PooledQuranImagePageView) {
          injectionCount++
          view.quranInfo = quranInfo
          view.quranDisplayData = displayData
          view.quranSettings = settings
          view.quranPagePresenter = QuranPagePresenter(
            coordinatesModel = coordsModel,
            quranSettings = settings,
            quranPageLoader = pageLoader,
            quranInfo = quranInfo,
            pages = pages
          )
          view.ayahTrackerPresenter = AyahTrackerPresenter(
            quranInfo = quranInfo,
            quranFileUtils = FakeQuranFileUtils.create(application),
            quranDisplayData = displayData,
            quranSettings = settings,
            readingEventPresenter = readingEventPresenter,
            bookmarksDao = FakeBookmarksDao(),
            highlightsDao = FakeHighlightsDao(),
            readingBookmarksDao = FakeReadingBookmarksDao(),
            audioStatusRepository = AudioStatusRepository(),
            recitationPresenter = NoRecitation,
            recitationEventPresenter = RecitationEventPresenter(),
            recitationPopupPresenter = NoRecitationPopup,
            recitationHighlightsPresenter = NoRecitationHighlights
          )
          view.quranScreenInfo = screenInfo
          view.imageDrawHelpers = emptySet()
          view.readingEventPresenter = readingEventPresenter
        }
      }
    }
  }

  private object NoRecitation : RecitationPresenter {
    override fun bind(what: Activity) {}
    override fun unbind(what: Activity) {}
    override fun isRecitationEnabled() = false
    override fun isRecitationEnabledFlow() = MutableStateFlow(false)
    override fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray) {}
    override fun startOrStopRecitation(startAyah: () -> SuraAyah, showModeSelection: Boolean) {}
    override fun endSession() {}
  }

  private object NoRecitationPopup : RecitationPopupPresenter {
    override fun bind(what: RecitationPopupPresenter.PopupContainer) {}
    override fun unbind(what: RecitationPopupPresenter.PopupContainer) {}
  }

  private object NoRecitationHighlights : RecitationHighlightsPresenter {
    override fun bind(what: RecitationHighlightsPresenter.RecitationPage) {}
    override fun unbind(what: RecitationHighlightsPresenter.RecitationPage) {}
    override fun refresh() {}
  }
}
