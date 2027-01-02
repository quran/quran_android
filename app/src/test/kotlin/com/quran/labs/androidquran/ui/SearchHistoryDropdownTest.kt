package com.quran.labs.androidquran.ui

import android.app.SearchManager
import android.app.SearchableInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.cursoradapter.widget.CursorAdapter
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.SearchHistory
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter
import java.util.concurrent.FutureTask
import kotlin.concurrent.thread

/** Checks the previous searches offered by every screen with a search box. */
@Config(
  application = TestApplication::class,
  sdk = [33],
  shadows = [SearchHistoryDropdownTest.ManifestSearchManager::class]
)
@RunWith(RobolectricTestRunner::class)
class SearchHistoryDropdownTest {
  private val history = SearchHistory(RuntimeEnvironment.getApplication())

  @Test
  fun `the index screen offers previous searches`() = checkPreviousSearches(QuranActivity::class.java)

  @Test
  fun `the reader offers previous searches`() = checkPreviousSearches(PagerActivity::class.java)

  @Test
  fun `the search screen offers previous searches`() = checkPreviousSearches(SearchActivity::class.java)

  @Test
  fun `removing a search only removes its row`() {
    seed("mercy", "light", "kahf")
    withSearchView(SearchActivity::class.java) { _, searchView ->
      val adapter = searchView.suggestionsAdapter
      adapter.query("")
      val remove = adapter.row(1).findViewById<View>(R.id.search_history_remove)
      assertThat(remove.contentDescription.toString()).isEqualTo("Remove “light” from search history")

      remove.performClick()
      idleUntil { adapter.count == 2 }
      assertThat(adapter.texts()).containsExactly("kahf", "mercy").inOrder()
      assertThat(history.queries()).containsExactly("kahf", "mercy").inOrder()
    }
  }

  @Test
  fun `typing shows the usual suggestions instead of previous searches`() {
    seed("kahf")
    withSearchView(SearchActivity::class.java) { activity, searchView ->
      val adapter = searchView.suggestionsAdapter
      adapter.query("")
      val historyType = adapter.getItemViewType(0)

      searchView.whileWindowVisible { adapter.query("kahf") }
      assertThat(adapter.count).isEqualTo(1)
      assertThat(adapter.getItemViewType(0)).isNotEqualTo(historyType)
      val row = adapter.row(0)
      assertThat(row.findViewById<View>(R.id.search_history_remove)).isNull()
      assertThat(row.findViewById<TextView>(android.R.id.text1).text.toString()).isEqualTo("Surah Al-Kahf")

      searchView.clickRow(0)
      val launched = shadowOf(activity).nextStartedActivity
      assertThat(launched.action).isEqualTo(Intent.ACTION_VIEW)
      assertThat(launched.data?.lastPathSegment).isEqualTo("-19")
    }
  }

  @Test
  fun `there is nothing to show without previous searches`() {
    withSearchView(SearchActivity::class.java) { _, searchView ->
      searchView.suggestionsAdapter.query("")
      assertThat(searchView.suggestionsAdapter.count).isEqualTo(0)
    }
  }

  private fun <T : AppCompatActivity> checkPreviousSearches(screen: Class<T>) {
    seed("mercy", "الكهف")
    withSearchView(screen) { activity, searchView ->
      val adapter = searchView.suggestionsAdapter
      adapter.query("")
      assertThat(adapter.texts()).containsExactly("الكهف", "mercy").inOrder()

      searchView.clickRow(1)
      val launched = shadowOf(activity).nextStartedActivity
      assertThat(launched.component?.className).isEqualTo(SearchActivity::class.java.name)
      assertThat(launched.action).isEqualTo(Intent.ACTION_SEARCH)
      assertThat(launched.getStringExtra(SearchManager.QUERY)).isEqualTo("mercy")
      assertThat(searchView.query.toString()).isEqualTo("mercy")
      assertThat(searchView.hasFocus()).isFalse()
    }
  }

  private fun seed(vararg queries: String) = runTest { queries.forEach { history.add(it) } }

  private fun <T : AppCompatActivity> withSearchView(screen: Class<T>, test: (T, SearchView) -> Unit) {
    val intent = Intent(RuntimeEnvironment.getApplication(), screen).putExtra("page", 6)
    Robolectric.buildActivity(screen, intent).use { controller ->
      val activity = controller.create().get()
      if (activity is PagerActivity) {
        val tracker =
          LatestPageTracker(FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0)))
        activity.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      }
      controller.start().resume().visible()
      shadowOf(Looper.getMainLooper()).idle()
      val item = activity.findViewById<Toolbar>(R.id.toolbar).menu.findItem(R.id.search)
      item.expandActionView()
      shadowOf(Looper.getMainLooper()).idle()
      while (shadowOf(activity).nextStartedActivity != null) {
        // only what the test does next matters
      }
      test(activity, item.actionView as SearchView)
    }
  }

  /** Does what the search box does for [text], off the main thread as on a device. */
  private fun CursorAdapter.query(text: String) {
    val query = FutureTask { runQueryOnBackgroundThread(text) }
    thread { query.run() }
    idleUntil { query.isDone }
    changeCursor(query.get())
  }

  /**
   * Runs [block] with the window reported as visible, without which SearchView skips suggestions.
   * Only for [block], since Robolectric filters on the main thread, where the provider can't run.
   */
  private fun SearchView.whileWindowVisible(block: () -> Unit) {
    val attachInfo = ReflectionHelpers.getField<Any>(this, "mAttachInfo")
    val original = ReflectionHelpers.getField<Int>(attachInfo, "mWindowVisibility")
    ReflectionHelpers.setField(attachInfo, "mWindowVisibility", View.VISIBLE)
    try {
      block()
    } finally {
      ReflectionHelpers.setField(attachInfo, "mWindowVisibility", original)
    }
  }

  private fun CursorAdapter.row(position: Int): View =
    getView(position, null, FrameLayout(RuntimeEnvironment.getApplication()))

  private fun CursorAdapter.texts() =
    (0 until count).map { row(it).findViewById<TextView>(R.id.search_history_query).text.toString() }

  private fun SearchView.clickRow(position: Int) {
    val box = findViewById<SearchView.SearchAutoComplete>(androidx.appcompat.R.id.search_src_text)
    box.onItemClickListener.onItemClick(null, null, position, 0)
  }

  /** Runs main thread work until [condition] holds, for work that also uses other threads. */
  private fun idleUntil(condition: () -> Boolean) {
    val deadline = System.nanoTime() + 10_000_000_000
    while (!condition()) {
      check(System.nanoTime() < deadline) { "timed out" }
      shadowOf(Looper.getMainLooper()).idle()
      Thread.yield()
    }
  }

  /** Robolectric's own shadow never finds a searchable activity. */
  @Implements(SearchManager::class)
  class ManifestSearchManager {
    @Implementation
    fun getSearchableInfo(componentName: ComponentName): SearchableInfo? {
      val context: Context = RuntimeEnvironment.getApplication()
      val info = context.packageManager.getActivityInfo(componentName, PackageManager.GET_META_DATA)
      return ReflectionHelpers.callStaticMethod(
        SearchableInfo::class.java, "getActivityMetaData",
        ClassParameter.from(Context::class.java, context),
        ClassParameter.from(android.content.pm.ActivityInfo::class.java, info),
        ClassParameter.from(Int::class.javaPrimitiveType, 0)
      )
    }
  }
}
