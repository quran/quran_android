package com.quran.labs.androidquran.feature.reading.presenter

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.audio.Qari
import com.quran.data.model.selection.AyahSelection
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioPathInfo
import com.quran.labs.androidquran.common.audio.model.playback.AudioRequest
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.model.playback.PlaybackStatus
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.data.TimingRepository
import com.quran.labs.androidquran.fakes.FakeAudioExtensionDecider
import com.quran.labs.androidquran.fakes.FakeAudioPrefetcher
import com.quran.labs.androidquran.fakes.FakeAudioUtils
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.reading.common.ReadingEventPresenter
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File
import java.util.concurrent.TimeUnit

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class AudioPrefetchPresenterTest {
  @get:Rule
  val temporaryFolder = TemporaryFolder()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val qari = Qari(
    id = 1,
    nameResource = R.string.app_name,
    url = "https://example.com/",
    path = "qari",
    hasGaplessAlternative = false,
    db = "qari"
  )
  private val qariItem = QariItem.fromQari(context, qari)
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val audioUtils = FakeAudioUtils()
  private val extensionDecider = FakeAudioExtensionDecider()
  private val audioStatusRepository = AudioStatusRepository()
  private val readingEventPresenter = ReadingEventPresenter(quranInfo)
  private val prefetcher = FakeAudioPrefetcher()

  // page 42 starts at 2:253, and page 41 at 2:249
  private val pageFlow = MutableStateFlow(42)
  private lateinit var presenter: AudioPrefetchPresenter

  @Before
  fun setup() {
    QuranSettings.setInstance(null)
    setShouldStream(true)
    audioUtils.localQariUrls[qariItem] = temporaryFolder.root.path
    audioUtils.qariDatabasePaths[qariItem] = createTimings().path
    setExtension("mp3")

    presenter = AudioPrefetchPresenter(
      context, quranInfo, QuranSettings.getInstance(context),
      CurrentQariManager(context, QariUtil(FakePageProvider(listOf(qari)))),
      audioUtils, extensionDecider, TimingRepository(), audioStatusRepository,
      readingEventPresenter, prefetcher
    )
  }

  @After
  fun tearDown() {
    presenter.unbind()
    QuranSettings.setInstance(null)
  }

  @Test
  fun `prefetches the first ayah on the page`() {
    presenter.bind(pageFlow)
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly(AL_BAQARAH to 253_000L)
  }

  @Test
  fun `prefetches the selected ayah`() {
    presenter.bind(pageFlow)
    readingEventPresenter.onAyahSelection(AyahSelection.Ayah(SuraAyah(2, 255)))
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly(AL_BAQARAH to 255_000L)
  }

  @Test
  fun `prefetches from the basmallah for the first ayah of a sura`() {
    pageFlow.value = 2
    presenter.bind(pageFlow)
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly(AL_BAQARAH to 0L)
  }

  @Test
  fun `prefetches from the start of the file when there is no timing for the basmallah`() {
    // page 50 starts at 3:1
    pageFlow.value = 50
    presenter.bind(pageFlow)
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly("https://example.com/003.mp3" to 0L)
  }

  @Test
  fun `only prefetches the page that was stopped on`() {
    presenter.bind(pageFlow)
    pageFlow.value = 41
    ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
    pageFlow.value = 40
    ShadowLooper.idleMainLooper(500, TimeUnit.MILLISECONDS)
    pageFlow.value = 42
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly(AL_BAQARAH to 253_000L)
  }

  @Test
  fun `does not prefetch when streaming is off`() {
    setShouldStream(false)
    assertOnlyPrefetchesAfter { setShouldStream(true) }
  }

  @Test
  fun `does not prefetch what is already downloaded`() {
    audioUtils.haveAllFilesResult = true
    assertOnlyPrefetchesAfter { audioUtils.haveAllFilesResult = false }
  }

  @Test
  fun `does not prefetch until the timing database is downloaded`() {
    val timings = audioUtils.qariDatabasePaths[qariItem]
    val missing = File(temporaryFolder.root, "missing.db")
    audioUtils.qariDatabasePaths[qariItem] = missing.path
    assertOnlyPrefetchesAfter { audioUtils.qariDatabasePaths[qariItem] = timings }

    // opening a database that isn't there would get in the way of downloading it
    assertThat(missing.exists()).isFalse()
  }

  @Test
  fun `does not prefetch gapped audio`() {
    val timings = audioUtils.qariDatabasePaths[qariItem]
    audioUtils.qariDatabasePaths[qariItem] = null
    assertOnlyPrefetchesAfter { audioUtils.qariDatabasePaths[qariItem] = timings }
  }

  @Test
  fun `does not prefetch opus`() {
    setExtension("opus")
    assertOnlyPrefetchesAfter { setExtension("mp3") }
  }

  @Test
  fun `waits for playback to stop before prefetching`() {
    audioStatusRepository.updateAyahPlayback(playing())
    assertOnlyPrefetchesAfter { audioStatusRepository.updateAyahPlayback(AudioStatus.Stopped) }
  }

  @Test
  fun `ignores pages that do not exist`() {
    pageFlow.value = 0
    assertOnlyPrefetchesAfter { }
  }

  @Test
  fun `does not prefetch after unbind`() {
    presenter.bind(pageFlow)
    presenter.unbind()
    ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)

    assertThat(prefetcher.requests).isEmpty()
  }

  /**
   * Stops on one page, runs [enable], then stops on another. Pages are handled in order, so if the
   * first one was going to be prefetched, it would have been by the time the second one is.
   */
  private fun assertOnlyPrefetchesAfter(enable: () -> Unit) {
    presenter.bind(pageFlow)
    ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
    enable()
    pageFlow.value = 41
    awaitPrefetch()

    assertThat(prefetcher.requests).containsExactly(AL_BAQARAH to 249_000L)
  }

  // files and timings are read on Dispatchers.IO, so keep the main looper running until they are
  private fun awaitPrefetch() {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
    while (prefetcher.requests.isEmpty() && System.nanoTime() < deadline) {
      ShadowLooper.idleMainLooper(100, TimeUnit.MILLISECONDS)
    }
  }

  private fun setShouldStream(shouldStream: Boolean) {
    PreferenceManager.getDefaultSharedPreferences(context)
      .edit { putBoolean(Constants.PREF_PREFER_STREAMING, shouldStream) }
  }

  private fun setExtension(extension: String) {
    extensionDecider.extensionForQariMap[qariItem] = extension
    extensionDecider.allowedExtensionsMap[qariItem] = listOf(extension)
    audioUtils.qariUrls[qariItem to extension] = "https://example.com/%03d.$extension"
  }

  // each ayah starts at a second per ayah. as in the real databases, only some suras have a timing
  // for the basmallah, which is ayah 0.
  private fun createTimings(): File {
    val file = temporaryFolder.newFile("qari.db")
    SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
      database.execSQL("CREATE TABLE timings(sura INTEGER, ayah INTEGER, time INTEGER)")
      for (ayah in 0..quranInfo.getNumberOfAyahs(2)) {
        database.execSQL("INSERT INTO timings VALUES(2, $ayah, ${ayah * 1_000})")
      }
      database.execSQL("INSERT INTO timings VALUES(3, 1, 1000)")
    }
    return file
  }

  private fun playing(): AudioStatus {
    val ayah = SuraAyah(2, 1)
    val request = AudioRequest(
      start = ayah,
      end = ayah,
      qari = qariItem,
      enforceBounds = false,
      shouldStream = true,
      audioPathInfo = AudioPathInfo("", "", null, emptyList())
    )
    return AudioStatus.Playback(ayah, request, PlaybackStatus.PLAYING)
  }

  companion object {
    private const val AL_BAQARAH = "https://example.com/002.mp3"
  }
}
