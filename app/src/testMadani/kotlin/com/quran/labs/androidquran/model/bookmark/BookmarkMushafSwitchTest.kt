package com.quran.labs.androidquran.model.bookmark

import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.widget.BookmarksWidgetListProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
@Config(application = TestApplication::class, sdk = [33], qualifiers = "en", shadows = [LegacyFileStat::class])
class BookmarkMushafSwitchTest {
  @Test
  fun `ayah bookmark moves from Madani to Shemerly without a collection edit`() = runTest {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    app.quranSettings.pageType = "madani"
    val widget = BookmarksWidgetListProvider(app)
    val dao = widget.bookmarksDao
    fun refreshedSubtitle(): String {
      widget.onDataSetChanged()
      val row = widget.getViewAt(0).apply(app, null)
      return row.findViewById<TextView>(R.id.sura_meta_data).text.toString()
    }

    val collection = dao.addCollection("Review")
    assertThat(dao.replaceAyahBookmarkCollections(SuraAyah(3, 1), setOf(collection.id))).isTrue()
    // The collection membership can arrive before the bookmark timestamp.
    val bookmark = dao.bookmarksForPage(50)
      .first { bookmarks -> bookmarks.any { it.timestamp > 0 } }
      .single()
    assertThat(refreshedSubtitle()).isEqualTo("Page 50, Juz' 3")

    dao.bookmarksForPage(41).test {
      assertThat(awaitItem()).isEmpty()
      app.quranSettings.pageType = "shemerly"
      assertThat(awaitItem()).containsExactly(bookmark.copy(page = 41))
      assertThat(dao.bookmarksForPage(50).first()).isEmpty()
      assertThat(refreshedSubtitle()).isEqualTo("Page 41, Juz' 3")
    }
  }
}
