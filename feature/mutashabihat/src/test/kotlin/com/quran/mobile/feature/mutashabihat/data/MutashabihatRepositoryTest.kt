package com.quran.mobile.feature.mutashabihat.data

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class MutashabihatRepositoryTest {
  private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
  private val repository = MutashabihatRepository { MutashabihatDatabase(driver) }

  @Before fun createDatabase() {
    MutashabihatDatabase.Schema.create(driver)
  }

  @After fun closeDatabase() {
    driver.close()
  }

  @Test fun `finds the other ayah from both sides`() = runTest {
    addPlaces(859, place(2, 190, 1..4), place(3, 13, 9..12))

    assertThat(repository.phrasesFor(SuraAyah(2, 190))).containsExactly(
      MutashabihPhrase(859, place(2, 190, 1..4), listOf(place(3, 13, 9..12)))
    )
    assertThat(repository.phrasesFor(SuraAyah(3, 13))).containsExactly(
      MutashabihPhrase(859, place(3, 13, 9..12), listOf(place(2, 190, 1..4)))
    )
  }

  @Test fun `an ayah without phrases has no results`() = runTest {
    addPlaces(1, place(2, 190, 1..4), place(3, 13, 9..12))
    assertThat(repository.phrasesFor(SuraAyah(1, 1))).isEmpty()
  }

  @Test fun `phrases follow their order in the ayah`() = runTest {
    addPlaces(1, place(2, 10, 8..10), place(3, 1, 1..3))
    addPlaces(2, place(2, 10, 1..3), place(4, 1, 1..3))
    assertThat(repository.phrasesFor(SuraAyah(2, 10)).map { it.id }).containsExactly(2L, 1L).inOrder()
  }

  @Test fun `an ayah that repeats a phrase is listed once with every position`() = runTest {
    addPlaces(1, place(2, 10, 1..3, 7..9), place(3, 1, 2..4, 12..14))
    // the source data can list the same place twice.
    addPlaces(1, place(3, 1, 2..4))

    assertThat(repository.phrasesFor(SuraAyah(2, 10))).containsExactly(
      MutashabihPhrase(1, place(2, 10, 1..3, 7..9), listOf(place(3, 1, 2..4, 12..14)))
    )
  }

  @Test fun `a phrase that is only in the selected ayah is left out`() = runTest {
    addPlaces(1, place(2, 10, 1..3, 7..9))
    assertThat(repository.phrasesFor(SuraAyah(2, 10))).isEmpty()
  }

  @Test fun `a build without the database has no results`() = runTest {
    assertThat(MutashabihatRepository { null }.phrasesFor(SuraAyah(2, 190))).isEmpty()
  }

  private fun place(sura: Int, ayah: Int, vararg words: IntRange) =
    MutashabihPlace(SuraAyah(sura, ayah), words.toList())

  private fun addPlaces(phraseId: Long, vararg places: MutashabihPlace) {
    places.forEach { place ->
      place.words.forEach { words ->
        driver.execute(
          null,
          "INSERT INTO phrase_verses VALUES (?, ?, ?, ?, ?)",
          5
        ) {
          bindLong(0, phraseId)
          bindLong(1, place.ayah.sura.toLong())
          bindLong(2, place.ayah.ayah.toLong())
          bindLong(3, words.first.toLong())
          bindLong(4, words.last.toLong())
        }
      }
    }
  }
}
