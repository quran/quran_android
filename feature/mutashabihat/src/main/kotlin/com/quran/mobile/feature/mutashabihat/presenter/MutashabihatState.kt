package com.quran.mobile.feature.mutashabihat.presenter

import androidx.compose.runtime.Immutable
import com.quran.data.model.SuraAyah
import com.quran.mobile.feature.mutashabihat.data.MutashabihPhrase

@Immutable
sealed interface MutashabihatState {
  data object Loading : MutashabihatState

  /** [verses] holds the Uthmani text, and is empty if the Arabic database isn't installed. */
  data class Loaded(
    val ayah: SuraAyah,
    val phrases: List<MutashabihPhrase>,
    val verses: Map<SuraAyah, String>
  ) : MutashabihatState
}
