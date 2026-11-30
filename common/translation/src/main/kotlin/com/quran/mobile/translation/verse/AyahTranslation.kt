package com.quran.mobile.translation.verse

import com.quran.data.model.SuraAyah
import com.quran.mobile.translation.model.LocalTranslation

/** [ayat] and [footnotes] are inclusive character ranges in [text]. */
data class AyahTranslation(
  val translation: LocalTranslation,
  val text: String,
  val link: SuraAyah? = null,
  val linkPageNumber: Int? = null,
  val ayat: List<IntRange> = emptyList(),
  val footnotes: List<IntRange> = emptyList()
)
