package com.quran.labs.androidquran

import android.app.SearchManager
import android.content.Intent
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.view.View
import android.widget.ListView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import androidx.loader.content.Loader
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.util.QuranSettings
import kotlinx.coroutines.job
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SearchActivityTest {
  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
  }

  @Test
  fun `sura suggestion opens its first ayah in Arabic even for an English query`() {
    Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
      val activity = controller.create().get()
      markReaderReady(activity)
      controller.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("content://search/-19"))
        .putExtra(SearchManager.USER_QUERY, "kahf"))

      assertFirstAyahDestination(shadowOf(activity).nextStartedActivity)
      assertThat(activity.isFinishing).isTrue()
    }
  }

  @Test
  fun `sura suggestion still respects reader setup`() {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("content://search/-19"))
      .putExtra(SearchManager.USER_QUERY, "kahf")
    Robolectric.buildActivity(SearchActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      val launched = shadowOf(activity).nextStartedActivity
      assertThat(launched.component?.className).isEqualTo(QuranDataActivity::class.java.name)
      assertThat(launched.extras).isNull()
    }
  }

  @Test
  fun `sura row uses sura metadata and opens the first ayah`() {
    Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
      val activity = controller.create().get()
      markReaderReady(activity)
      activity.onCreateLoader(0, Bundle().apply { putString("EXTRA_QUERY", "kahf") })
      MatrixCursor(arrayOf("_id", "sura", "ayah", "text")).use { cursor ->
        cursor.addRow(arrayOf<Any>(-19, 18, 1, "Surah Al-Kahf"))
        activity.onLoadFinished(Loader<Cursor?>(activity), cursor)
        val list = activity.findViewById<ListView>(R.id.results_list)
        val row = list.adapter.getView(0, null, list)
        assertThat(row.findViewById<TextView>(R.id.verseText).text.toString()).isEqualTo("Surah Al-Kahf")
        assertThat(row.findViewById<TextView>(R.id.verseLocation).text.toString())
          .isEqualTo(activity.quranDisplayData.getSuraListMetaString(activity, 18))
        list.performItemClick(row, 0, -19)
        assertFirstAyahDestination(shadowOf(activity).nextStartedActivity)
      }
    }
  }

  @Test
  fun `Arabic sura matches do not require the search pack or retain an earlier warning`() {
    Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
      val activity = controller.create().get()
      activity.onCreateLoader(0, Bundle().apply { putString("EXTRA_QUERY", "الكهف") })
      activity.onLoadFinished(Loader<Cursor?>(activity), null)
      assertThat(activity.findViewById<View>(R.id.search_warning).visibility).isEqualTo(View.VISIBLE)
      MatrixCursor(arrayOf("_id", "sura", "ayah", "text")).use { cursor ->
        cursor.addRow(arrayOf<Any>(-19, 18, 1, "Surah Al-Kahf"))
        activity.onLoadFinished(Loader<Cursor?>(activity), cursor)
        assertThat(activity.findViewById<View>(R.id.search_warning).visibility).isEqualTo(View.GONE)
        assertThat(activity.findViewById<View>(R.id.btnGetTranslations).visibility).isEqualTo(View.GONE)
      }
    }
  }

  @Test
  fun `English verse results still open translation mode`() {
    Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
      val activity = controller.create().get()
      markReaderReady(activity)
      activity.onCreateLoader(0, Bundle().apply { putString("EXTRA_QUERY", "mercy") })
      MatrixCursor(arrayOf("_id", "sura", "ayah", "text")).use { cursor ->
        cursor.addRow(arrayOf<Any>(1, 1, 1, "mercy"))
        activity.onLoadFinished(Loader<Cursor?>(activity), cursor)
        val list = activity.findViewById<ListView>(R.id.results_list)
        list.performItemClick(list.adapter.getView(0, null, list), 0, 1)
        val launched = shadowOf(activity).nextStartedActivity
        assertThat(launched.component?.className).isEqualTo(PagerActivity::class.java.name)
        assertThat(launched.getBooleanExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, false)).isTrue()
      }
    }
  }

  @Test
  fun `search suggestion before migration opens setup without a pending destination`() {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("content://search/1"))
      .putExtra(SearchManager.USER_QUERY, "mercy")
    Robolectric.buildActivity(SearchActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      shadowOf(Looper.getMainLooper()).idle()
      assertThat(activity.quranSettings.haveMigratedLegacyBookmarksToMobileSync()).isFalse()
      val launched = shadowOf(activity).nextStartedActivity
      assertThat(launched.component?.className).isEqualTo(QuranDataActivity::class.java.name)
      assertThat(launched.action).isNull()
      assertThat(launched.extras).isNull()
      assertThat(activity.isFinishing).isTrue()
    }
  }

  @Test
  fun `a submitted search is saved once, even when it is repeated for the user`() {
    val intent = Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, " mercy ")
    Robolectric.buildActivity(SearchActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      activity.awaitSaving()
      assertThat(activity.searchHistory.queries()).containsExactly("mercy")

      // a newer search from elsewhere should stay on top
      runTest { activity.searchHistory.add("light") }
      activity.handleDownloadSuccess()
      activity.awaitSaving()
      assertThat(activity.searchHistory.queries()).containsExactly("light", "mercy").inOrder()

      controller.recreate()
      val recreated = controller.get()
      assertThat(recreated).isNotSameInstanceAs(activity)
      recreated.awaitSaving()
      assertThat(recreated.searchHistory.queries()).containsExactly("light", "mercy").inOrder()

      controller.newIntent(intent)
      recreated.awaitSaving()
      assertThat(recreated.searchHistory.queries()).containsExactly("mercy", "light").inOrder()
    }
  }

  @Test
  fun `reopening a search from recents does not save it again`() {
    val intent = Intent(Intent.ACTION_SEARCH).putExtra(SearchManager.QUERY, "mercy")
      .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)
    Robolectric.buildActivity(SearchActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      activity.awaitSaving()
      assertThat(activity.searchHistory.queries()).isEmpty()
    }
  }

  @Test
  fun `full results are saved but opening a suggestion is not`() {
    Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
      val activity = controller.create().get()
      markReaderReady(activity)
      controller.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("content://search/-1"))
        .putExtra(SearchManager.USER_QUERY, "mercy"))
      activity.awaitSaving()
      assertThat(activity.searchHistory.queries()).containsExactly("mercy")

      for (id in listOf(-19, 1)) {
        controller.newIntent(Intent(Intent.ACTION_VIEW, Uri.parse("content://search/$id"))
          .putExtra(SearchManager.USER_QUERY, "kahf"))
        activity.awaitSaving()
      }
      assertThat(activity.searchHistory.queries()).containsExactly("mercy")
    }
  }

  /** Waits for the work this screen started, some of which is on other threads. */
  private fun SearchActivity.awaitSaving() {
    val job = lifecycleScope.coroutineContext.job
    val deadline = System.nanoTime() + 10_000_000_000
    while (job.children.any { it.isActive }) {
      check(System.nanoTime() < deadline) { "timed out" }
      shadowOf(Looper.getMainLooper()).idle()
      Thread.yield()
    }
  }

  private fun markReaderReady(activity: SearchActivity) {
    activity.quranSettings.setMigratedLegacyBookmarksToMobileSync()
    activity.quranSettings.pageType = "madani"
    activity.readerReadinessTracker.markReady("madani")
  }

  private fun assertFirstAyahDestination(intent: Intent) {
    assertThat(intent.component?.className).isEqualTo(PagerActivity::class.java.name)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, -1)).isEqualTo(18)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, -1)).isEqualTo(1)
    assertThat(intent.getBooleanExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, true)).isFalse()
  }
}
