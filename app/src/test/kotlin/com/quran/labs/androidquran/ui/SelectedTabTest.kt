package com.quran.labs.androidquran.ui

import android.widget.PopupMenu
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.ui.fragment.BookmarksFragment
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.labs.test.TestDispatcherRule
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import com.quran.mobile.feature.notes.R as NotesR

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SelectedTabTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val scheduler = dispatcherRule.testDispatcher.scheduler

  private val suras = R.string.quran_sura
  private val juzs = R.string.quran_juz2
  private val bookmarks = R.string.menu_bookmarks
  private val notes = NotesR.string.notes_title

  @After
  fun tearDown() {
    scheduler.runCurrent()
  }

  @Test
  fun `a fresh start opens the sura list`() = home {
    assertSelected(suras)
  }

  @Test
  @Config(qualifiers = "ar-rEG-ldrtl")
  fun `a fresh start opens the sura list in rtl`() = home {
    assertThat(QuranUtils.isRtl()).isTrue()
    assertSelected(suras)
  }

  @Test
  fun `recreating the screen keeps the selected tab`() = home {
    for (tab in listOf(juzs, bookmarks, notes, suras)) {
      select(tab)
      recreateAndSettle()
      assertSelected(tab)
    }
  }

  @Test
  fun `changing the layout direction keeps the selected tab`() = home {
    for (tab in listOf(suras, juzs, bookmarks, notes)) {
      select(tab)
      switchTo("ar-rEG-ldrtl", rtl = true)
      assertSelected(tab)
      switchTo("en-rUS-ldltr", rtl = false)
      assertSelected(tab)
    }
  }

  @Test
  fun `leaving Bookmarks ends its selection`() = home {
    for (tab in listOf(juzs, notes)) {
      select(bookmarks)
      val fragment = get().supportFragmentManager.fragments.filterIsInstance<BookmarksFragment>().single()
      val tag = Tag("1", "Review")
      val data = listOf(BookmarkRowData.CollectionItem(tag, 0))
      fragment.onNewRawData(data)
      fragment.onLongClick(fragment.bookmarkUIConverter.convertToUIResult(get(), data).single(), 0)
      assertThat(fragment.bookmarksContextualModePresenter.isInActionMode()).isTrue()
      select(tab)
      assertThat(fragment.bookmarksContextualModePresenter.isInActionMode()).isFalse()
    }
  }

  @Test
  fun `bookmark rows open their own pages and only editable collections can be selected`() = home {
    select(bookmarks)
    val fragment = get().supportFragmentManager.fragments.filterIsInstance<BookmarksFragment>().single()
    val data = listOf(
      BookmarkRowData.HighlightColorItem(HighlightColor.BLUE, 1),
      BookmarkRowData.CollectionsHeader,
      BookmarkRowData.SavedAyahs(1),
      BookmarkRowData.CollectionItem(Tag("favorites", "Favorites", isSystem = true, isDefault = true), 1),
      BookmarkRowData.CollectionItem(Tag("old", "Old Page Bookmarks"), 1),
      BookmarkRowData.CollectionItem(Tag("green", "Green", isReadOnly = true), 0),
      BookmarkRowData.CollectionItem(Tag("review", "Review"), 0)
    )
    fragment.onNewRawData(data)
    val rows = fragment.bookmarkUIConverter.convertToUIResult(get(), data)
    assertThat(rows[1].text).isEqualTo("Collections")
    val activity = shadowOf(get())
    fragment.onClick(rows[1], 1)
    assertThat(activity.nextStartedActivity).isNull()
    fragment.onClick(rows[0], 0)
    assertThat(activity.nextStartedActivity.getStringExtra("highlightColor")).isEqualTo("BLUE")
    fragment.onClick(rows[2], 2)
    val saved = activity.nextStartedActivity
    assertThat(saved.component?.className).isEqualTo(BookmarkListActivity::class.java.name)
    assertThat(saved.getBooleanExtra("savedAyahs", false)).isTrue()
    listOf("favorites", "old", "green", "review").forEachIndexed { index, id ->
      fragment.onClick(rows[index + 3], index + 3)
      val intent = activity.nextStartedActivity
      assertThat(intent.component?.className).isEqualTo(BookmarkListActivity::class.java.name)
      assertThat(intent.getStringExtra("collectionId")).isEqualTo(id)
    }

    for (index in listOf(0, 1, 2, 3, 5)) {
      assertThat(fragment.onLongClick(rows[index], index)).isFalse()
    }
    assertThat(fragment.onLongClick(rows[4], 4)).isTrue()
    fragment.onClick(rows[6], 6)
    assertThat(activity.nextStartedActivity).isNull()
    val menu = PopupMenu(get(), pager).menu
    get().menuInflater.inflate(R.menu.bookmark_contextual_menu, menu)
    fragment.prepareContextualMenu(menu)
    assertThat(menu.findItem(R.id.cab_delete).isVisible).isTrue()
    assertThat(menu.findItem(R.id.cab_edit_tag).isVisible).isFalse()
    assertThat(menu.findItem(R.id.cab_tag_bookmark)).isNull()
    fragment.onClick(rows[4], 4)
    fragment.prepareContextualMenu(menu)
    assertThat(menu.findItem(R.id.cab_edit_tag).isVisible).isTrue()
  }

  private fun home(test: ActivityController<QuranActivity>.() -> Unit) {
    Robolectric.buildActivity(QuranActivity::class.java).use {
      it.setup()
      scheduler.runCurrent()
      it.test()
    }
  }

  private fun ActivityController<QuranActivity>.recreateAndSettle() {
    recreate()
    scheduler.runCurrent()
  }

  private fun ActivityController<QuranActivity>.switchTo(qualifiers: String, rtl: Boolean) {
    RuntimeEnvironment.setQualifiers("+$qualifiers")
    recreateAndSettle()
    assertThat(QuranUtils.isRtl()).isEqualTo(rtl)
  }

  private val ActivityController<QuranActivity>.pager: ViewPager
    get() = get().findViewById(R.id.index_pager)

  private fun ActivityController<QuranActivity>.titles(): List<String> =
    (0 until pager.adapter!!.count).map { pager.adapter!!.getPageTitle(it).toString() }

  private fun ActivityController<QuranActivity>.select(tab: Int) {
    pager.currentItem = titles().indexOf(get().getString(tab))
    assertSelected(tab)
  }

  private fun ActivityController<QuranActivity>.assertSelected(tab: Int) {
    assertThat(titles()[pager.currentItem]).isEqualTo(get().getString(tab))
  }
}
