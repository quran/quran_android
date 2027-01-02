package com.quran.mobile.feature.mutashabihat.data

import com.quran.data.model.SuraAyah
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MutashabihatRepository internal constructor(
  private val provideDatabase: suspend () -> MutashabihatDatabase?
) {
  @Inject constructor(databaseProvider: MutashabihatDatabaseProvider) : this(databaseProvider::provideDatabase)

  /** Phrases that [ayah] shares with other ayat, in the order that they appear in it. */
  suspend fun phrasesFor(ayah: SuraAyah): List<MutashabihPhrase> = withContext(Dispatchers.IO) {
    val queries = provideDatabase()?.mutashabihatQueries ?: return@withContext emptyList()
    queries.placesForPhrasesInAyah(ayah.sura.toLong(), ayah.ayah.toLong())
      .executeAsList()
      .groupBy { it.phrase_id }
      .mapNotNull { (id, rows) ->
        val places = rows
          .groupBy({ SuraAyah(it.surah.toInt(), it.ayah.toInt()) }, { it.word_from.toInt()..it.word_to.toInt() })
          .map { (place, words) -> MutashabihPlace(place, words) }
        val (selected, others) = places.partition { it.ayah == ayah }
        if (others.isEmpty()) null else MutashabihPhrase(id, selected.single(), others)
      }
      .sortedBy { it.selected.words.first().first }
  }
}
