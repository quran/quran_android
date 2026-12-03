package com.quran.reading.common

import com.quran.data.core.QuranInfo
import com.quran.data.di.ActivityScope
import com.quran.data.model.QuranRef.QuranId
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.model.selection.endSuraAyah
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

@ActivityScope
class ReadingEventPresenter @Inject constructor(private val quranInfo: QuranInfo) {
  private val clicksInternalFlow = MutableSharedFlow<Unit>(
    replay = 0,
    extraBufferCapacity = 1,
    onBufferOverflow = DROP_OLDEST
  )
  private val quranClickInternalFlow = MutableSharedFlow<QuranId>(
    replay = 0, extraBufferCapacity = 1, onBufferOverflow = DROP_OLDEST)
  private val detailsPanelInternalFlow = MutableStateFlow(false)
  private val ayahSelectionInternalFlow = MutableStateFlow<AyahSelection>(AyahSelection.None)
  private val detailsPanelAyahInternalFlow = MutableStateFlow<SuraAyah?>(null)

  val clicksFlow: Flow<Unit> = clicksInternalFlow.asSharedFlow()
  val quranClicksFlow: Flow<QuranId> = quranClickInternalFlow.asSharedFlow()
  val detailsPanelFlow: Flow<Boolean> = detailsPanelInternalFlow.asSharedFlow()
  val ayahSelectionFlow: StateFlow<AyahSelection> = ayahSelectionInternalFlow.asStateFlow()

  val detailsPanelAyahFlow: StateFlow<SuraAyah?> = detailsPanelAyahInternalFlow.asStateFlow()

  val isDetailsPanelOpen: Boolean
    get() = detailsPanelInternalFlow.value

  fun onClick() {
    clicksInternalFlow.tryEmit(Unit)
  }

  fun onClick(portion: QuranId) {
    quranClickInternalFlow.tryEmit(portion)
  }

  fun currentAyahSelection(): AyahSelection = ayahSelectionFlow.value

  fun onAyahSelection(selection: AyahSelection) {
    if (ayahSelectionInternalFlow.value != selection) {
      ayahSelectionInternalFlow.value = selection
    }
  }

  fun selectNextAyah(fallback: SuraAyah? = null) {
    val from = ayahSelectionFlow.value.endSuraAyah() ?: fallback
    if (from != null) {
      val ayat: Int = quranInfo.getNumberOfAyahs(from.sura)
      val updatedAyah = when {
        from.ayah + 1 <= ayat -> {
          SuraAyah(from.sura, from.ayah + 1)
        }
        from.sura < 114 -> {
          SuraAyah(from.sura + 1, 1)
        }
        else -> {
          null
        }
      }

      if (updatedAyah != null) {
        onAyahSelection(AyahSelection.Ayah(updatedAyah, SelectionIndicator.None))
      }
    }
  }

  fun selectPreviousAyah(fallback: SuraAyah? = null) {
    val from = ayahSelectionFlow.value.endSuraAyah() ?: fallback
    if (from != null) {
      val updatedAyah = when {
        from.ayah > 1 -> {
          SuraAyah(from.sura, from.ayah - 1)
        }
        from.sura > 1 -> {
          SuraAyah(from.sura - 1, quranInfo.getNumberOfAyahs(from.sura - 1))
        }
        else -> {
          null
        }
      }

      if (updatedAyah != null) {
        onAyahSelection(AyahSelection.Ayah(updatedAyah, SelectionIndicator.None))
      }
    }
  }

  fun setDetailsPanelAyah(ayah: SuraAyah) {
    detailsPanelAyahInternalFlow.value = ayah
  }

  fun onPanelOpened() {
    detailsPanelInternalFlow.value = true
  }

  fun onPanelClosed() {
    detailsPanelInternalFlow.value = false
    detailsPanelAyahInternalFlow.value = null
  }
}
