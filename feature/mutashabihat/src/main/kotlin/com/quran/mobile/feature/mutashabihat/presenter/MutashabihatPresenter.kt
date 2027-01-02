package com.quran.mobile.feature.mutashabihat.presenter

import com.quran.data.model.SuraAyah
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.mobile.feature.mutashabihat.data.MutashabihatRepository
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.transformLatest

@Inject
class MutashabihatPresenter(
  private val repository: MutashabihatRepository,
  private val uthmaniSource: UthmaniAyahTextSource
) {
  @OptIn(ExperimentalCoroutinesApi::class)
  fun states(selectedAyah: Flow<SuraAyah?>): Flow<MutashabihatState> =
    selectedAyah.filterNotNull().transformLatest { ayah ->
      emit(MutashabihatState.Loading)
      emit(load(ayah))
    }

  private suspend fun load(ayah: SuraAyah): MutashabihatState.Loaded {
    val phrases = repository.phrasesFor(ayah)
    val ayat = phrases.flatMap { phrase -> phrase.others.map { it.ayah } + phrase.selected.ayah }.distinct()
    val verses = buildMap {
      ayat.forEach { place ->
        uthmaniSource.getUthmaniVerses(place, place).singleOrNull()?.let { put(place, it.text) }
      }
    }
    return MutashabihatState.Loaded(ayah, phrases, verses)
  }
}
