package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Looper
import android.text.format.DateUtils
import android.widget.TextView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.ShortcutsActivity
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.androidquran.ui.fragment.JuzListFragment
import com.quran.labs.androidquran.ui.fragment.SuraListFragment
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
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.fakes.RoboMenuItem
import java.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class LastPageNavigationTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val scheduler = dispatcherRule.testDispatcher.scheduler
  private val dao = FakeRecentPagesDao()
  private val tracker = LatestPageTracker(dao, FakeSettings(), ReadingSessionWrites(MutableStateFlow(0)))

  @After
  fun tearDown() {
    scheduler.runCurrent()
  }

  @Test
  fun `the menu and shortcut use the same synced page as the open lists`() {
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      // Supply the same tracker to both activities before their lifecycle coroutines run.
      val home = controller.setup().get()
      home.latestPageTracker = tracker
      val fragments = home.supportFragmentManager.fragments
      val suras = fragments.filterIsInstance<SuraListFragment>().single()
      val juzs = fragments.filterIsInstance<JuzListFragment>().single()
      suras.readingBookmarksDao = FakeReadingBookmarksDao()

      val reader = RecentPagePresenter(tracker, "madani")
      reader.onJump(50)
      home.onOptionsItemSelected(RoboMenuItem(R.id.last_page))
      assertOpensPage(home, 50)
      reader.unbind()
      scheduler.runCurrent()

      val local = dao.sessions.single().recentPage
      dao.setRecentPages(listOf(RecentPage(200, local.timestamp + 1.seconds), local))
      scheduler.runCurrent()
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
      val juz = suras.quranInfo.getJuzFromPage(200)
      suras.assertShowsRow(suras.quranInfo.getSuraOnPage(200) + juz - 1)
      juzs.assertShowsRow((juz - 1) * 9)

      home.onOptionsItemSelected(RoboMenuItem(R.id.last_page))
      assertOpensPage(home, 200)
      val shortcut = Intent(home, QuranActivity::class.java).setAction(ShortcutsActivity.ACTION_JUMP_TO_LATEST)
      Robolectric.buildActivity(QuranActivity::class.java, shortcut).use {
        val launched = it.setup().get()
        launched.latestPageTracker = tracker
        assertOpensPage(launched, 200)
      }

      dao.setRecentPages(emptyList())
      home.onOptionsItemSelected(RoboMenuItem(R.id.last_page))
      assertOpensPage(home, 1)
      shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
      suras.assertShowsRow(0)
      juzs.assertShowsRow(0)
    }
  }

  @Test
  fun `pin changes leave manual scrolling alone and the next page uses the current pin offset`() {
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      val home = controller.setup().get()
      home.latestPageTracker = tracker
      val suras = home.supportFragmentManager.fragments.filterIsInstance<SuraListFragment>().single()
      val pins = FakeReadingBookmarksDao()
      suras.readingBookmarksDao = pins
      dao.setRecentPages(listOf(RecentPage(200, Instant.fromEpochSeconds(1))))
      settleLists()
      val rowsWithoutPins = suras.list.adapter!!.itemCount
      suras.list.scrollToPosition(86)
      settleLists()
      suras.assertShowsRow(86)

      pins.setReadingBookmark(
        PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(2))
      )
      settleLists()
      assertThat(suras.list.adapter!!.itemCount).isEqualTo(rowsWithoutPins + 2)
      suras.assertShowsRow(86)

      dao.setRecentPages(listOf(RecentPage(300, Instant.fromEpochSeconds(3))))
      settleLists()
      val target = suras.quranInfo.getSuraOnPage(300) + suras.quranInfo.getJuzFromPage(300) - 1
      val layout = suras.list.layoutManager as LinearLayoutManager
      assertThat(layout.findFirstVisibleItemPosition()).isEqualTo(target + 2)

      suras.list.scrollToPosition(86)
      settleLists()
      pins.setReadingBookmark(EmptyReadingBookmark(ReadingBookmarkType.ORANGE, Instant.fromEpochSeconds(4)))
      settleLists()
      assertThat(suras.list.adapter!!.itemCount).isEqualTo(rowsWithoutPins)
      suras.assertShowsRow(86)
    }
  }

  @Test
  fun `resuming with empty history preserves manual scrolling in both lists`() {
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      val home = controller.setup().get()
      home.latestPageTracker = tracker
      val fragments = home.supportFragmentManager.fragments
      val suras = fragments.filterIsInstance<SuraListFragment>().single()
      suras.readingBookmarksDao = FakeReadingBookmarksDao()
      val juzs = fragments.filterIsInstance<JuzListFragment>().single()
      settleLists()
      suras.list.scrollToPosition(86)
      juzs.list.scrollToPosition(86)
      settleLists()
      suras.assertShowsRow(86)
      juzs.assertShowsRow(86)

      controller.pause()
      scheduler.runCurrent()
      controller.resume()
      settleLists()
      suras.assertShowsRow(86)
      juzs.assertShowsRow(86)

      dao.setRecentPages(listOf(RecentPage(200, Instant.fromEpochSeconds(1))))
      settleLists()
      controller.pause()
      scheduler.runCurrent()
      dao.setRecentPages(emptyList())
      controller.resume()
      settleLists()
      suras.assertShowsRow(0)
      juzs.assertShowsRow(0)
    }
  }

  @Test
  @Config(shadows = [RelativeTime::class])
  fun `resuming refreshes the relative time of an unchanged reading bookmark`() {
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      val home = controller.setup().get()
      home.latestPageTracker = tracker
      val suras = home.supportFragmentManager.fragments.filterIsInstance<SuraListFragment>().single()
      suras.readingBookmarksDao = FakeReadingBookmarksDao(
        PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(1))
      )
      fun metadata() = suras.list.findViewHolderForAdapterPosition(1)!!
        .itemView.findViewById<TextView>(R.id.metadata).text.toString()

      RelativeTime.label = "1 minute ago"
      settleLists()
      assertThat(metadata()).contains("1 minute ago")
      controller.pause()
      scheduler.runCurrent()
      RelativeTime.label = "5 minutes ago"
      controller.resume()
      settleLists()
      assertThat(metadata()).contains("5 minutes ago")
    }
  }

  @Implements(DateUtils::class)
  class RelativeTime {
    companion object {
      var label = ""

      @JvmStatic
      @Implementation
      fun getRelativeTimeSpanString(time: Long, now: Long, minResolution: Long): CharSequence = label
    }
  }

  private val Fragment.list: RecyclerView
    get() = requireView().findViewById(R.id.recycler_view)

  private fun settleLists() {
    scheduler.runCurrent()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32))
  }

  private fun Fragment.assertShowsRow(position: Int) {
    assertThat(list.findViewHolderForAdapterPosition(position)).isNotNull()
  }

  private fun assertOpensPage(home: QuranActivity, page: Int) {
    scheduler.runCurrent()
    val intent = shadowOf(home).nextStartedActivity
    assertThat(intent.component?.className).isEqualTo(PagerActivity::class.java.name)
    assertThat(intent.getIntExtra("page", -1)).isEqualTo(page)
  }
}
