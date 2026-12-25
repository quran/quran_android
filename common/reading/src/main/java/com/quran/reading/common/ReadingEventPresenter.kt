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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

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
  private val ayahJumpInternalFlow = MutableStateFlow<AyahJump?>(null)

  val clicksFlow: Flow<Unit> = clicksInternalFlow.asSharedFlow()
  val quranClicksFlow: Flow<QuranId> = quranClickInternalFlow.asSharedFlow()
  val detailsPanelFlow: Flow<Boolean> = detailsPanelInternalFlow.asSharedFlow()
  val ayahSelectionFlow: StateFlow<AyahSelection> = ayahSelectionInternalFlow.asStateFlow()

  val detailsPanelAyahFlow: StateFlow<SuraAyah?> = detailsPanelAyahInternalFlow.asStateFlow()

  /** The ayah to scroll to and highlight for a moment, without selecting it. */
  val ayahJumpFlow: StateFlow<AyahJump?> = ayahJumpInternalFlow.asStateFlow()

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
    if (selection != AyahSelection.None) {
      clearJump()
    }
    if (ayahSelectionInternalFlow.value != selection) {
      ayahSelectionInternalFlow.value = selection
    }
  }

  fun onJump(suraAyah: SuraAyah) {
    onAyahSelection(AyahSelection.None)
    ayahJumpInternalFlow.value = AyahJump(suraAyah)
  }

  fun clearJump() {
    ayahJumpInternalFlow.value = null
  }

  /** Clears each jump a few seconds after its ayah is shown. Runs until cancelled. */
  suspend fun expireJumps() {
    ayahJumpInternalFlow.collectLatest { jump ->
      if (jump != null) {
        // don't keep a jump whose page never loads
        withTimeoutOrNull(JUMP_LOAD_TIMEOUT) { jump.awaitShown() }
        delay(JUMP_HIGHLIGHT_DURATION)
        ayahJumpInternalFlow.compareAndSet(jump, null)
      }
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

  private companion object {
    val JUMP_HIGHLIGHT_DURATION = 3.seconds
    val JUMP_LOAD_TIMEOUT = 10.seconds
  }
}
