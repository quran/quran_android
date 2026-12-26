package com.quran.mobile.feature.mutashabihat.data

import com.quran.data.model.SuraAyah

/** A phrase of the selected ayah that other ayat share. */
data class MutashabihPhrase(
  val id: Long,
  val selected: MutashabihPlace,
  val others: List<MutashabihPlace>
)

/** An ayah and where the phrase is in it. Positions start at 1 and include both ends. */
data class MutashabihPlace(val ayah: SuraAyah, val words: List<IntRange>)
