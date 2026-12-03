package com.quran.labs.androidquran.cast

import java.util.Locale

/**
 * Pure helpers for casting, kept free of Android types so they can be unit tested.
 */
object CastPositions {

  /**
   * The ayah playing at [positionMs] in a surah file. [timingOf] gives the start of each entry,
   * where entry 0 is the basmala and entry N is ayah N. [timingCount] is the number of entries
   * (the ayah count plus one). Before the first ayah's start, this returns ayah 1.
   */
  fun ayahAt(positionMs: Long, timingOf: (Int) -> Long, timingCount: Int): Int {
    var ayah = 1
    for (candidate in 1 until timingCount) {
      if (timingOf(candidate) <= positionMs) ayah = candidate else break
    }
    return ayah
  }

  /**
   * The streaming address for an ayah. A gapless reciter has one file per surah, otherwise one
   * file per ayah. [baseUrl] is the reciter's internet address, ending where the file name starts.
   */
  fun streamUrl(baseUrl: String, extension: String, gapless: Boolean, sura: Int, ayah: Int): String {
    val pattern = if (gapless) "%03d.$extension" else "%03d%03d.$extension"
    val values = if (gapless) arrayOf(sura) else arrayOf(sura, ayah)
    return String.format(Locale.US, baseUrl + pattern, *values)
  }
}
