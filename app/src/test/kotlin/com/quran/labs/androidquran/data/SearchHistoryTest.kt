package com.quran.labs.androidquran.data

import android.content.Context
import androidx.core.content.edit
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SearchHistoryTest {
  private val context: Context = RuntimeEnvironment.getApplication()
  private val history = SearchHistory(context)

  @Test
  fun `starts out empty`() {
    assertThat(history.queries()).isEmpty()
  }

  @Test
  fun `newest search comes first and survives a restart`() = runTest {
    addAll("mercy", "الكهف", "light")
    assertThat(SearchHistory(context).queries()).containsExactly("light", "الكهف", "mercy").inOrder()
  }

  @Test
  fun `repeating a search moves it to the top without a duplicate`() = runTest {
    addAll("mercy", "light", "kahf", "  mercy ")
    assertThat(history.queries()).containsExactly("mercy", "kahf", "light").inOrder()
  }

  @Test
  fun `blank searches are ignored`() = runTest {
    addAll("mercy", "", "  \n")
    assertThat(history.queries()).containsExactly("mercy")
  }

  @Test
  fun `only the newest searches are kept`() = runTest {
    val searches = (1..SearchHistory.MAX_QUERIES + 3).map { "search $it" }
    addAll(*searches.toTypedArray())
    assertThat(history.queries())
      .containsExactlyElementsIn(searches.takeLast(SearchHistory.MAX_QUERIES).reversed()).inOrder()
  }

  @Test
  fun `removing a search leaves the others in order`() = runTest {
    addAll("mercy", "light", "kahf")
    history.remove("light")
    history.remove("never searched for")
    assertThat(SearchHistory(context).queries()).containsExactly("kahf", "mercy").inOrder()
  }

  @Test
  fun `unreadable history is treated as empty and can be added to`() = runTest {
    context.getSharedPreferences("search_history", Context.MODE_PRIVATE)
      .edit { putString("queries", "not json") }
    assertThat(history.queries()).isEmpty()
    history.add("mercy")
    assertThat(history.queries()).containsExactly("mercy")
  }

  private suspend fun addAll(vararg queries: String) = queries.forEach { history.add(it) }
}
