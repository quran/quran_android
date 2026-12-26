package com.quran.mobile.feature.mutashabihat.presenter

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.mobile.feature.mutashabihat.data.MutashabihatDatabase
import com.quran.mobile.feature.mutashabihat.data.MutashabihatRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

class MutashabihatPresenterTest {
  private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
  private val source = FakeUthmaniSource()
  private val presenter = MutashabihatPresenter(MutashabihatRepository { MutashabihatDatabase(driver) }, source)

  private val selected = SuraAyah(2, 190)
  private val other = SuraAyah(3, 13)

  @Before fun createDatabase() {
    MutashabihatDatabase.Schema.create(driver)
    driver.execute(null, "INSERT INTO phrase_verses VALUES (859, 2, 190, 1, 4), (859, 3, 13, 9, 12)", 0)
  }

  @After fun closeDatabase() {
    driver.close()
  }

  @Test fun `loads the phrases and their verses for each selected ayah`() = runTest {
    source.verses += mapOf(selected to "selected text", other to "other text")
    val ayah = MutableStateFlow<SuraAyah?>(null)

    presenter.states(ayah).test {
      expectNoEvents()

      ayah.value = selected
      assertThat(awaitItem()).isEqualTo(MutashabihatState.Loading)
      val loaded = awaitItem() as MutashabihatState.Loaded
      assertThat(loaded.ayah).isEqualTo(selected)
      assertThat(loaded.phrases.single().others.single().ayah).isEqualTo(other)
      assertThat(loaded.verses).containsExactly(selected, "selected text", other, "other text")

      ayah.value = SuraAyah(1, 1)
      assertThat(awaitItem()).isEqualTo(MutashabihatState.Loading)
      assertThat(awaitItem()).isEqualTo(MutashabihatState.Loaded(SuraAyah(1, 1), emptyList(), emptyMap()))
    }
  }

  @Test fun `phrases still load without the arabic database`() = runTest {
    presenter.states(MutableStateFlow(selected)).test {
      assertThat(awaitItem()).isEqualTo(MutashabihatState.Loading)
      val loaded = awaitItem() as MutashabihatState.Loaded
      assertThat(loaded.phrases).hasSize(1)
      assertThat(loaded.verses).isEmpty()
    }
  }

  private class FakeUthmaniSource : UthmaniAyahTextSource {
    val verses = mutableMapOf<SuraAyah, String>()

    override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText> =
      verses.filterKeys { it in start..end }.map { (ayah, text) -> QuranText(ayah.sura, ayah.ayah, text) }
  }
}
