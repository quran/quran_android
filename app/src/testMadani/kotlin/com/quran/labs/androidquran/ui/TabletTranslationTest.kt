package com.quran.labs.androidquran.ui

import android.content.Intent
import android.content.SharedPreferences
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
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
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
import com.quran.labs.androidquran.ui.translation.TranslationPlace
import com.quran.labs.androidquran.ui.translation.TranslationView
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationModel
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
import java.util.concurrent.atomic.AtomicInteger

@Config(
  application = TestApplication::class, sdk = [33], qualifiers = "en-sw800dp-w1280dp-h800dp-land"
)
@RunWith(RobolectricTestRunner::class)
class TabletTranslationTest {
  private lateinit var preferences: SharedPreferences
  private lateinit var settings: QuranSettings
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val model = FakeTranslationModel()
  private val loads = PAGES.associateWith { AtomicInteger() }
  private val tracker = LatestPageTracker(
    FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0))
  )

  @Before fun setup() {
    val context = RuntimeEnvironment.getApplication()
    preferences = PreferenceManager.getDefaultSharedPreferences(context)
    preferences.edit(commit = true) { clear() }
    settings = QuranSettings.getInstance(context)
    PAGES.forEach { model.setTranslationText(range(it), TRANSLATION, text(it, "Translation")) }
  }

  @After fun tearDown() {
    preferences.edit(commit = true) { clear() }
    QuranSettings.setInstance(null)
  }

  @Test fun `opening two pages loads them once`() = withPages {
    assertThat(loadCounts()).containsExactly(1, 1)
  }

  @Test fun `returning to two pages shows text added meanwhile`() = withPages { controller ->
    controller.leave()
    PAGES.forEach { model.setArabicText(range(it), text(it, "Arabic")) }
    controller.comeBack()
    controller.get().awaitRows(RIGHT_ROWS + RIGHT_VERSES, LEFT_ROWS + LEFT_VERSES)
  }

  @Test fun `returning to a split screen shows text added meanwhile`() {
    preferences.edit(commit = true) { putBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, true) }
    withPages(RIGHT_ROWS) { controller ->
      controller.leave()
      model.setArabicText(range(RIGHT_PAGE), text(RIGHT_PAGE, "Arabic"))
      controller.comeBack()
      controller.get().awaitRows(RIGHT_ROWS + RIGHT_VERSES)
    }
  }

  @Test fun `returning without changes keeps both pages in place`() = withPages { controller ->
    val views = controller.get().translationViews()
    controller.get().audioStatusRepository.updateAyahPlayback(pausedAudio(SuraAyah(81, 1)))
    settle()
    views.forEach { it.list().scrollBy(0, 777) }
    settle()
    val places = views.map { it.place() }
    assertThat(places.map { it.first }).doesNotContain(0)

    controller.leave()
    controller.comeBack()
    awaitLoads(2)
    assertThat(views.map { it.place() }).isEqualTo(places)
  }

  @Test fun `scrolling right after returning isn't undone by the reload`() = withPages { controller ->
    val views = controller.get().translationViews()
    views.forEach { it.list().scrollBy(0, 777) }
    settle()
    controller.leave()
    controller.comeBack()
    views.forEach { it.list().scrollBy(0, 1000) }
    val places = views.map { it.place() }
    awaitLoads(2)
    assertThat(views.map { it.place() }).isEqualTo(places)
  }

  @Test fun `recreating the reader restores the right page's place`() {
    val state = Bundle()
    var place: TranslationPlace? = null
    withPages { controller ->
      val rightPage = controller.get().translationViews().first()
      rightPage.list().scrollBy(0, 777)
      settle()
      place = rightPage.place
      controller.leave().saveInstanceState(state)
    }
    assertThat(place).isNotNull()
    withPages(state = state) { controller ->
      assertThat(controller.get().translationViews().first().place).isEqualTo(place)
    }
  }

  private fun withPages(
    vararg rows: Int = intArrayOf(RIGHT_ROWS, LEFT_ROWS),
    state: Bundle? = null,
    block: (ActivityController<PagerActivity>) -> Unit
  ) {
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java)
      .putExtra("page", RIGHT_PAGE)
      .putExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, true)
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.get()
      reader.supportFragmentManager.registerFragmentLifecycleCallbacks(useFakeTranslations, false)
      controller.create(state)
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start()
      if (state != null) controller.restoreInstanceState(state)
      controller.resume().visible()
      reader.awaitRows(*rows)
      block(controller)
    }
  }

  private val useFakeTranslations = object : FragmentManager.FragmentLifecycleCallbacks() {
    override fun onFragmentCreated(manager: FragmentManager, fragment: Fragment, state: Bundle?) {
      if (fragment is TabletFragment && fragment.page() == RIGHT_PAGE) {
        val pages = if (settings.isQuranSplitWithTranslation) intArrayOf(RIGHT_PAGE) else PAGES
        fragment.translationPresenter = lazyOf(translationPresenter(pages))
      }
    }
  }

  private fun translationPresenter(pages: IntArray): TranslationPresenter {
    val countingModel = object : TranslationModel by model {
      override suspend fun getTranslationFromDatabase(verses: VerseRange, db: String): List<QuranText> {
        val text = model.getTranslationFromDatabase(verses, db)
        loads.entries.single { (page, _) -> verses == range(page) }.value.incrementAndGet()
        return text
      }
    }
    val installed = FakeTranslationsDBAdapter().apply { addTranslation(LocalTranslation(filename = TRANSLATION)) }
    val translations = object : TranslationListPresenter {
      override fun translations() = emptyFlow<List<LocalTranslation>>()
      override fun registerForTranslations(callback: TranslationListCallback) = Job()
    }
    val loader = TranslationVerseLoader(countingModel, installed, TranslationUtil(quranInfo), quranInfo)
    return TranslationPresenter(loader, settings, translations, quranInfo, pages)
  }

  private fun pausedAudio(ayah: SuraAyah) = AudioStatus.Playback(
    currentAyah = ayah,
    audioRequest = AudioRequest(
      start = ayah,
      end = ayah,
      qari = QariItem(id = 1, name = "Qari", url = "", path = "", hasGaplessAlternative = false),
      enforceBounds = false,
      shouldStream = false,
      audioPathInfo = AudioPathInfo("", "", null, emptyList())
    ),
    playbackStatus = PlaybackStatus.PAUSED
  )

  private fun range(page: Int) = quranInfo.getVerseRangeForPage(page)

  private fun text(page: Int, text: String) = range(page).let { range ->
    (range.startAyah..range.endingAyah).map { QuranText(range.startSura, it, text) }
  }

  private fun ActivityController<PagerActivity>.leave() = pause().stop()

  private fun ActivityController<PagerActivity>.comeBack() = start().resume()

  private fun Fragment.page() = arguments?.getInt("pageNumber")

  // right page first
  private fun PagerActivity.translationViews(): List<TranslationView> {
    val fragment = supportFragmentManager.fragments.single { it is TabletFragment && it.page() == RIGHT_PAGE }
    return (fragment.requireView() as ViewGroup).descendants.filterIsInstance<TranslationView>().toList().reversed()
  }

  private fun TranslationView.list() = descendants.filterIsInstance<RecyclerView>().single()

  private fun TranslationView.place(): Pair<Int, Int> {
    val manager = list().layoutManager as LinearLayoutManager
    val first = manager.findFirstVisibleItemPosition()
    return first to manager.findViewByPosition(first)!!.top
  }

  // verses load on another thread
  private fun PagerActivity.awaitRows(vararg expected: Int) {
    val rows = { translationViews().map { it.list().adapter!!.itemCount } }
    repeat(150) {
      if (rows() != expected.toList()) settle(steps = 1)
    }
    assertThat(rows()).isEqualTo(expected.toList())
    settle()
  }

  private fun awaitLoads(expected: Int) {
    repeat(150) {
      if (loadCounts().any { it != expected }) settle(steps = 1)
    }
    assertThat(loadCounts()).containsExactly(expected, expected)
    settle()
  }

  private fun loadCounts() = loads.values.map { it.get() }

  private fun settle(steps: Int = 10) = repeat(steps) {
    Thread.sleep(20)
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
  }

  private companion object {
    const val TRANSLATION = "test.db"
    const val RIGHT_PAGE = 585
    val PAGES = intArrayOf(RIGHT_PAGE, 586)
    const val RIGHT_VERSES = 42
    const val LEFT_VERSES = 29
    // number, text and spacer for each verse, after the sura header and basmalah
    const val RIGHT_ROWS = 3 * RIGHT_VERSES + 2
    const val LEFT_ROWS = 3 * LEFT_VERSES + 2
  }
}
