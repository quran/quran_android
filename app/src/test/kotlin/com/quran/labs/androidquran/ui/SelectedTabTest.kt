package com.quran.labs.androidquran.ui

import android.os.Looper
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.widget.Toolbar
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.ui.fragment.AddTagDialog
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
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.TimeUnit
import com.quran.mobile.feature.notes.R as NotesR

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SelectedTabTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val scheduler = dispatcherRule.testDispatcher.scheduler

  private val suras = R.string.quran_sura
  private val juzs = R.string.quran_juz2
  private val bookmarks = R.string.saved_title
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
  fun `only Bookmarks offers the recent pages toggle and it keeps its check state`() = home {
    val toolbar = get().findViewById<Toolbar>(R.id.toolbar)
    var checked = true
    for (tab in listOf(suras, bookmarks, juzs, notes, bookmarks)) {
      select(tab)
      shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
      val menu = toolbar.menu
      assertThat(menu.findItem(R.id.sort)).isNull()
      val recents = menu.findItem(R.id.show_recents)
      assertThat(recents.isVisible).isEqualTo(tab == bookmarks)
      if (tab == bookmarks) {
        assertThat(recents.isCheckable).isTrue()
        assertThat(recents.isChecked).isEqualTo(checked)
        assertThat(menu.performIdentifierAction(R.id.show_recents, 0)).isTrue()
        checked = !checked
        assertThat(recents.isChecked).isEqualTo(checked)
      }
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
      BookmarkRowData.Highlights(mapOf(HighlightColor.BLUE to 1)),
      BookmarkRowData.SavedAyahsHeader(isInUse = true),
      BookmarkRowData.AllSavedAyahs(1),
      BookmarkRowData.CollectionItem(Tag("favorites", "Favorites", isSystem = true, isDefault = true), 1),
      BookmarkRowData.CollectionItem(Tag("old", "Old Page Bookmarks"), 1),
      BookmarkRowData.CollectionItem(Tag("green", "Green", isReadOnly = true), 0),
      BookmarkRowData.CollectionItem(Tag("review", "Review"), 0)
    )
    val rows = fragment.layoutRows(data)
    assertThat(rows[1].findViewById<TextView>(R.id.title).text.toString()).isEqualTo("Saved ayahs")
    val activity = shadowOf(get())
    rows[1].performClick()
    assertThat(activity.nextStartedActivity).isNull()
    val blue = (rows[0] as ViewGroup).children.first { it.contentDescription == "Blue, 1" }
    blue.performClick()
    assertThat(activity.nextStartedActivity.getStringExtra("highlightColor")).isEqualTo("BLUE")
    rows[2].performClick()
    val saved = activity.nextStartedActivity
    assertThat(saved.component?.className).isEqualTo(BookmarkListActivity::class.java.name)
    assertThat(saved.getBooleanExtra("savedAyahs", false)).isTrue()
    listOf("favorites", "old", "green", "review").forEachIndexed { index, id ->
      rows[index + 3].performClick()
      val intent = activity.nextStartedActivity
      assertThat(intent.component?.className).isEqualTo(BookmarkListActivity::class.java.name)
      assertThat(intent.getStringExtra("collectionId")).isEqualTo(id)
    }

    for (index in listOf(0, 1, 2, 3, 5)) {
      assertThat(rows[index].performLongClick()).isFalse()
    }
    assertThat(rows[4].performLongClick()).isTrue()
    rows[6].performClick()
    blue.performClick()
    assertThat(activity.nextStartedActivity).isNull()
    val menu = PopupMenu(get(), pager).menu
    get().menuInflater.inflate(R.menu.bookmark_contextual_menu, menu)
    fragment.prepareContextualMenu(menu)
    assertThat(menu.findItem(R.id.cab_delete).isVisible).isTrue()
    assertThat(menu.findItem(R.id.cab_edit_tag).isVisible).isFalse()
    assertThat(menu.findItem(R.id.cab_tag_bookmark)).isNull()
    rows[4].performClick()
    fragment.prepareContextualMenu(menu)
    assertThat(menu.findItem(R.id.cab_edit_tag).isVisible).isTrue()
  }

  @Test
  fun `the collections plus opens the dialog only outside selection mode`() = home {
    select(bookmarks)
    val manager = get().supportFragmentManager
    val fragment = manager.fragments.filterIsInstance<BookmarksFragment>().single()
    val rows = fragment.layoutRows(listOf(
      BookmarkRowData.SavedAyahsHeader(isInUse = true),
      BookmarkRowData.CollectionItem(Tag("1", "Review"), 0)
    ))
    val add = rows[0].findViewById<ImageButton>(R.id.add)
    assertThat(add.contentDescription.toString()).isEqualTo("New collection")

    assertThat(rows[1].performLongClick()).isTrue()
    add.performClick()
    manager.executePendingTransactions()
    assertThat(manager.findFragmentByTag(AddTagDialog.TAG)).isNull()

    fragment.bookmarksContextualModePresenter.finishActionMode()
    add.performClick()
    manager.executePendingTransactions()
    val dialog = manager.findFragmentByTag(AddTagDialog.TAG) as AddTagDialog
    assertThat(dialog.requireDialog().isShowing).isTrue()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "360dpi")
  fun `a large highlight count shrinks to fit a narrow row`() = home {
    val swatches = highlightSwatches(mapOf(HighlightColor.YELLOW to 1204, HighlightColor.GREEN to 318))
    val large = swatches.first { it.text.toString() == "1,204" }
    val small = swatches.first { it.text.toString() == "318" }
    assertThat(large.layout.getEllipsisCount(0)).isEqualTo(0)
    assertThat(large.textSize).isLessThan(small.textSize)
    assertThat(swatches.map { it.top }.distinct()).hasSize(1)
  }

  @Test
  fun `highlight counts show at the smallest text sizes`() {
    RuntimeEnvironment.setFontScale(0.5f)
    home {
      val swatches = highlightSwatches(mapOf(HighlightColor.GREEN to 1204))
      assertThat(swatches.map { it.text.toString() }).contains("1,204")
    }
  }

  private fun ActivityController<QuranActivity>.highlightSwatches(counts: Map<HighlightColor, Int>): List<TextView> {
    select(bookmarks)
    val fragment = get().supportFragmentManager.fragments.filterIsInstance<BookmarksFragment>().single()
    val row = fragment.layoutRows(listOf(BookmarkRowData.Highlights(counts))).single()
    return (row as ViewGroup).children.filterIsInstance<TextView>().toList()
  }

  private fun BookmarksFragment.layoutRows(data: List<BookmarkRowData>): List<View> {
    onNewRawData(data)
    val list = requireView().findViewById<RecyclerView>(R.id.recycler_view)
    val size = MeasureSpec.makeMeasureSpec(800, MeasureSpec.EXACTLY)
    list.measure(size, size)
    list.layout(0, 0, 800, 800)
    val start = list.adapter!!.itemCount - data.size
    return data.indices.map { list.findViewHolderForAdapterPosition(start + it)!!.itemView }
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
