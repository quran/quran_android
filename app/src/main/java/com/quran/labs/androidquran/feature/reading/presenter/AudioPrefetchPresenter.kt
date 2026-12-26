package com.quran.labs.androidquran.feature.reading.presenter

import android.content.Context
import com.quran.data.core.QuranInfo
import com.quran.data.di.ActivityScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.audio.Qari
import com.quran.data.model.selection.startSuraAyah
import com.quran.labs.androidquran.common.audio.model.QariItem
import com.quran.labs.androidquran.common.audio.model.playback.AudioStatus
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
import com.quran.labs.androidquran.data.TimingRepository
import com.quran.labs.androidquran.service.util.AudioPrefetcher
import com.quran.labs.androidquran.util.AudioUtilsInterface
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.reading.common.ReadingEventPresenter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * Prefetches the start of the ayah that would play next - the selected one if there is one, and
 * otherwise the first one on the page - so that streaming it starts right away.
 *
 * This only covers streaming gapless audio, where starting in the middle of a sura is slow.
 */
@ActivityScope
@Inject
class AudioPrefetchPresenter(
  @ApplicationContext private val appContext: Context,
  private val quranInfo: QuranInfo,
  private val quranSettings: QuranSettings,
  private val qariManager: CurrentQariManager,
  private val audioUtil: AudioUtilsInterface,
  private val audioExtensionDecider: AudioExtensionDecider,
  private val timingRepository: TimingRepository,
  private val audioStatusRepository: AudioStatusRepository,
  private val readingEventPresenter: ReadingEventPresenter,
  private val audioPrefetcher: AudioPrefetcher
) {
  private val scope = MainScope()
  private var currentJob: Job? = null

  fun bind(pageFlow: Flow<Int>) {
    currentJob?.cancel()
    currentJob = scope.launch {
      val startFlow =
        combine(pageFlow, readingEventPresenter.ayahSelectionFlow) { page, selection ->
          val selectedAyah = selection.startSuraAyah()
          if (selectedAyah != null) {
            Start(selectedAyah, SELECTION_DELAY_MS)
          } else if (quranInfo.isValidPage(page)) {
            val ayah = SuraAyah(quranInfo.getSuraOnPage(page), quranInfo.getFirstAyahOnPage(page))
            Start(ayah, PAGE_DELAY_MS)
          } else {
            null
          }
        }
      val isStoppedFlow =
        audioStatusRepository.audioPlaybackFlow.map { it is AudioStatus.Stopped }

      combine(startFlow, qariManager.flow(), isStoppedFlow) { start, qari, isStopped ->
        // don't compete with what is playing for bandwidth
        if (start != null && isStopped) start to qari else null
      }
        .distinctUntilChanged()
        .collectLatest { target ->
          if (target != null) {
            val (start, qari) = target
            delay(start.delayMs)
            prefetch(start.ayah, qari)
          }
        }
    }
  }

  fun unbind() {
    currentJob?.cancel()
    currentJob = null
  }

  private suspend fun prefetch(ayah: SuraAyah, qari: Qari) {
    if (!quranSettings.shouldStream()) {
      return
    }

    val item = QariItem.fromQari(appContext, qari)
    val databasePath = audioUtil.getQariDatabasePathIfGapless(item) ?: return
    val extension = audioExtensionDecider.audioExtensionForQari(item)
    // finding a position in opus takes a search through the file, which this doesn't cover
    if (extension != "mp3") {
      return
    }

    val shouldPrefetch = withContext(Dispatchers.IO) {
      File(databasePath).exists() && !isDownloaded(item, ayah, extension)
    }
    if (shouldPrefetch) {
      val timings = timingRepository.timings(databasePath, ayah.sura).ayahTimings
      // as in playback, the first ayah starts from the basmallah, which is at 0 if it has no timing
      val position = if (ayah.ayah == 1) timings[0] else timings[ayah.ayah, -1]
      if (position > -1) {
        val url = String.format(Locale.US, audioUtil.getQariUrl(item, extension), ayah.sura)
        audioPrefetcher.prefetch(url, position)
      }
    }
  }

  private fun isDownloaded(item: QariItem, ayah: SuraAyah, extension: String): Boolean {
    val path = audioUtil.getLocalQariUrl(item) ?: return false
    return audioUtil.haveAllFiles(
      "$path${File.separator}%03d.$extension", path, ayah, ayah, true,
      audioExtensionDecider.allowedAudioExtensions(item)
    )
  }

  private data class Start(val ayah: SuraAyah, val delayMs: Long)

  companion object {
    // wait for the person to stop on a page instead of prefetching each one they pass
    private const val PAGE_DELAY_MS = 1_000L

    // play is usually tapped soon after selecting, so only skip ayahs that are dragged over
    private const val SELECTION_DELAY_MS = 200L
  }
}
