package com.quran.reading.common

import com.quran.data.model.SuraAyah
import kotlinx.coroutines.Job

/** An ayah the reader was opened at. Not a data class, so jumping to the same ayah twice is two jumps. */
class AyahJump(val suraAyah: SuraAyah) {
  private val shown = Job()

  /** Called once the page with this ayah is loaded and highlights it. */
  fun onShown() {
    shown.complete()
  }

  internal suspend fun awaitShown() = shown.join()
}
