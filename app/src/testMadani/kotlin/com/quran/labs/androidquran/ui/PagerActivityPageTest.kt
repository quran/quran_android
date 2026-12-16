package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Looper
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.preference.PreferenceManager
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.test.FakeSettings
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.feature.sync.ReadingSessionWrites
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.fakes.RoboMenuItem

@Config(application = TestApplication::class, sdk = [33], qualifiers = "w1280dp-h800dp-land")
@RunWith(RobolectricTestRunner::class)
class PagerActivityPageTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()
  @get:Rule val compose = createEmptyComposeRule()
  private val scheduler = dispatcherRule.testDispatcher.scheduler
  private val dao = FakeRecentPagesDao()

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
  }

  @Test
  fun `leaving split translation on the first pages keeps the page for bookmarks and recents`() {
    val context = ApplicationProvider.getApplicationContext<TestApplication>()
    PreferenceManager.getDefaultSharedPreferences(context).edit()
      .putBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, true)
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, true)
      .commit()
    val intent = Intent(context, PagerActivity::class.java)
      .putExtra("page", 1)
      .putExtra(PagerActivity.EXTRA_JUMP_TO_TRANSLATION, true)
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.create().get()
      val tracker = LatestPageTracker(dao, FakeSettings(), ReadingSessionWrites(MutableStateFlow(0)))
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start().resume().visible()
      settle()

      reader.onOptionsItemSelected(RoboMenuItem(R.id.goto_quran))
      settle()
      val ribbon = hasContentDescription("Bookmarks") and isEnabled()
      awaitUntil { compose.onAllNodes(ribbon).fetchSemanticsNodes().isNotEmpty() }
      compose.onNode(ribbon).performClick()
      compose.onNodeWithText("Set here").performClick()
      val presenter = reader.readingBookmarkPresenter
      fun bookmark() = presenter.readingBookmarkFor(ReadingBookmarkType.ORANGE) as PageReadingBookmark?
      awaitUntil { bookmark() != null }
      val page = bookmark()?.page
      // other tests share this database
      presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE)
      awaitUntil { bookmark() == null }
      assertThat(page).isEqualTo(1)

      controller.pause()
      settle()
      assertThat(dao.sessions.map { it.recentPage.page }).containsExactly(1)
    }
  }

  private fun awaitUntil(condition: () -> Boolean) {
    compose.waitUntil(timeoutMillis = 5_000) {
      settle()
      condition()
    }
  }

  private fun settle() {
    repeat(3) {
      scheduler.runCurrent()
      shadowOf(Looper.getMainLooper()).idle()
    }
  }
}
