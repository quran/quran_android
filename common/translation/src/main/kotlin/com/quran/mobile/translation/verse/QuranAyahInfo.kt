package com.quran.mobile.translation.verse

import com.quran.data.model.SuraAyah

/** [translations] holds only the translations with text for this ayah, in display order. */
data class QuranAyahInfo(
  val sura: Int,
  val ayah: Int,
  val arabicText: String?,
  val translations: List<AyahTranslation>,
  val ayahId: Int
) {
  fun asSuraAyah(): SuraAyah = SuraAyah(sura, ayah)
}
