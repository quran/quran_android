package com.quran.labs.androidquran.presenter.bookmark

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.NotesDao
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.dao.RecentPagesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.bookmark.AyahMark
import com.quran.labs.androidquran.dao.bookmark.BookmarkRawResult
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.model.translation.ArabicDatabaseUtils
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.test.RxSchedulerRule
import com.quran.labs.test.TestDispatcherRule
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.TestScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkPresenterTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()
  @get:Rule val rxRule = RxSchedulerRule()

  private val updates = Channel<BookmarkRawResult>(Channel.UNLIMITED)
  private val view = BookmarkView { updates.trySend(it) }

  private lateinit var quranSettings: QuranSettings
  private lateinit var fakeBookmarksDao: FakeBookmarksDao
  private lateinit var fakeRecentPagesDao: FakeRecentPagesDao
  private lateinit var fakeReadingBookmarksDao: FakeReadingBookmarksDao
  private lateinit var fakeHighlightsDao: FakeHighlightsDao

  @Before
  fun setupTest() {
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(ApplicationProvider.getApplicationContext())
    fakeBookmarksDao = FakeBookmarksDao()
    fakeRecentPagesDao = FakeRecentPagesDao()
    fakeReadingBookmarksDao = FakeReadingBookmarksDao()
    fakeHighlightsDao = FakeHighlightsDao()
  }

  @After
  fun teardown() {
    QuranSettings.setInstance(null)
  }

  @Test
  fun `first notifications after rebind refresh recents pins and highlights independently`() = runTest {
    quranSettings.bookmarksGroupedByTags = false
    val recents = MutableSharedFlow<List<RecentPage>>()
    val pins = MutableSharedFlow<List<ReadingBookmark>>()
    val highlights = MutableSharedFlow<List<Highlight>>()
    val presenter = makeBookmarkPresenter(
      recentPagesDao = object : RecentPagesDao by fakeRecentPagesDao {
        override fun recentPagesFlow() = recents
      },
      readingBookmarksDao = object : ReadingBookmarksDao by fakeReadingBookmarksDao {
        override fun readingBookmarksFlow() = pins
      },
      highlightsDao = object : HighlightsDao by fakeHighlightsDao {
        override fun highlightsFlow() = highlights
      }
    )
    repeat(2) {
      presenter.bind(view)
      updates.receive()
      assertThat(recents.subscriptionCount.value).isEqualTo(1)
      presenter.unbind(view)
      testScheduler.runCurrent()
      assertThat(recents.subscriptionCount.value).isEqualTo(0)
      assertThat(pins.subscriptionCount.value).isEqualTo(0)
      assertThat(highlights.subscriptionCount.value).isEqualTo(0)
    }
    presenter.bind(view)
    try {
      updates.receive()
      // Each save commits after the initial read but before that observer's first notification.
      fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
      recents.emit(RECENT_PAGES)
      assertThat(updates.receive().rows).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))

      val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
      fakeReadingBookmarksDao.setReadingBookmark(pin)
      pins.emit(listOf(pin))
      assertThat(updates.receive().rows).contains(BookmarkRowData.ReadingBookmarkItem(pin))

      fakeHighlightsDao.setHighlights(HIGHLIGHTS)
      highlights.emit(HIGHLIGHTS)
      assertThat(updates.receive().rows).contains(BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS.first()))
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `notes alone show above highlights in either grouping until the last note is removed`() = runTest {
    quranSettings.bookmarksGroupedByTags = false
    val notes = MutableSharedFlow<List<Note>>()
    val presenter = makeBookmarkPresenter(notes = notes)
    val ayah = SuraAyah(2, 255)
    val note = Note("1", "First note", listOf(NoteRange(ayah, ayah)), Instant.fromEpochSeconds(100))
    presenter.bind(view)
    try {
      assertThat(updates.receive().rows).isEmpty()
      notes.emit(listOf(note))
      assertThat(updates.receive().rows).containsExactly(
        BookmarkRowData.NotesHeader(1),
        BookmarkRowData.HighlightsHeader(isCollapsed = true)
      ).inOrder()

      presenter.toggleGroupByTags()
      assertThat(updates.receive().rows.take(2)).containsExactly(
        BookmarkRowData.NotesHeader(1),
        BookmarkRowData.HighlightsHeader(isCollapsed = true)
      ).inOrder()
      notes.emit(listOf(note, note.copy(id = "2")))
      assertThat(updates.receive().rows.first()).isEqualTo(BookmarkRowData.NotesHeader(2))

      presenter.unbind(view)
      testScheduler.runCurrent()
      assertThat(notes.subscriptionCount.value).isEqualTo(0)
      presenter.bind(view)
      assertThat(updates.receive().rows.first()).isEqualTo(BookmarkRowData.NotesHeader(2))

      presenter.toggleGroupByTags()
      assertThat(updates.receive().rows.first()).isEqualTo(BookmarkRowData.NotesHeader(2))
      notes.emit(emptyList())
      assertThat(updates.receive().rows).isEmpty()
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `a failed notes observer leaves bookmarks and later updates available`() = runTest {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter(notes = flow { error("observer interrupted") })
    presenter.bind(view)
    try {
      val rows = updates.receive().rows
      assertThat(rows.first()).isEqualTo(BookmarkRowData.NotesHeader(null))
      assertThat(rows.filterIsInstance<BookmarkRowData.BookmarkItem>()).hasSize(2)

      fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
      assertThat(updates.receive().rows).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `a delayed pin notification cannot bring a deletion back after the undo window`() = runTest {
    val timer = TestScheduler()
    RxJavaPlugins.setComputationSchedulerHandler { timer }
    val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
    fakeReadingBookmarksDao.setReadingBookmark(pin)
    val pins = object : ReadingBookmarksDao by fakeReadingBookmarksDao {
      override fun readingBookmarksFlow() = flowOf(listOf(pin))
    }
    val presenter = makeBookmarkPresenter(readingBookmarksDao = pins)
    presenter.bind(view)
    try {
      val row = BookmarkRowData.ReadingBookmarkItem(pin)
      assertThat(updates.receive().rows).contains(row)
      presenter.deleteAfterSomeTime(listOf(readingBookmarkRow(pin.slot)))
      assertThat(updates.receive().rows).doesNotContain(row)
      timer.advanceTimeBy(BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS.toLong(), TimeUnit.MILLISECONDS)
      assertThat(fakeReadingBookmarksDao.readingBookmarks()).isEmpty()
      assertThat(updates.receive().rows).doesNotContain(row)
      presenter.toggleShowDate()
      assertThat(updates.receive().rows).doesNotContain(row)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `a failed pin observer recovers without stopping updates from recents`() = runTest {
    var attempts = 0
    val pins = object : ReadingBookmarksDao by fakeReadingBookmarksDao {
      override fun readingBookmarksFlow() = flow {
        if (++attempts == 1) {
          emit(emptyList<ReadingBookmark>())
          error("observer interrupted")
        }
        emitAll(fakeReadingBookmarksDao.readingBookmarksFlow())
      }
    }
    val presenter = makeBookmarkPresenter(readingBookmarksDao = pins)
    presenter.bind(view)
    try {
      updates.receive()
      assertThat(attempts).isEqualTo(2)
      fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
      assertThat(updates.receive().rows).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))
      val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
      fakeReadingBookmarksDao.setReadingBookmark(pin)
      assertThat(updates.receive().rows).contains(BookmarkRowData.ReadingBookmarkItem(pin))
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `an older in-flight read cannot overwrite a newer synced position`() = runTest {
    val started = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val recents = object : RecentPagesDao by fakeRecentPagesDao {
      override suspend fun recentPages(): List<RecentPage> {
        val result = fakeRecentPagesDao.recentPages()
        if (started.complete(Unit)) release.await()
        return result
      }
    }
    val presenter = makeBookmarkPresenter(recentPagesDao = recents)
    presenter.bind(view)
    try {
      started.await()
      fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
      assertThat(updates.receive().rows).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))
      release.complete(Unit)
      testScheduler.runCurrent()
      assertThat(updates.tryReceive().isFailure).isTrue()
    } finally {
      release.complete(Unit)
      presenter.unbind(view)
    }
  }

  @Test
  fun `renders ayah bookmarks with inline tag data`() {
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    // the default collection is a tag like any other now, so it is in the map too
    assertThat(result.tagMap).containsAtLeast("tag-1", TAGS[0], "tag-2", TAGS[1])
    assertThat(result.tagMap.values.single { it.isDefault }.name).isEqualTo("Favorites")
    assertThat(result.rows.filterIsInstance<BookmarkRowData.AyahBookmarksHeader>()).hasSize(1)
    assertThat(result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>()).hasSize(2)
  }

  @Test
  fun `page bookmarks are not rendered`() {
    fakeBookmarksDao.setBookmarks(listOf(PAGE_BOOKMARK) + AYAH_BOOKMARKS.take(1))

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.filterIsInstance<BookmarkRowData.PageBookmarksHeader>()).isEmpty()
    assertThat(result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>())
      .containsExactly(
        BookmarkRowData.BookmarkItem(
          taggedBookmark(AYAH_BOOKMARKS.first()), null, AyahMark.Unhighlighted
        )
      )
  }

  @Test
  fun `renders recent pages ahead of ayah bookmarks`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.take(3)).containsExactly(
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1])
    ).inOrder()
  }

  @Test
  fun `renders reading bookmark ahead of recent pages`() {
    val readingBookmark = PageReadingBookmark(ReadingBookmarkType.ORANGE, 42, Instant.fromEpochSeconds(300))
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeReadingBookmarksDao.setReadingBookmark(readingBookmark)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.take(5)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1),
      BookmarkRowData.ReadingBookmarkItem(readingBookmark),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1])
    ).inOrder()
  }

  @Test
  fun `renders every placed reading bookmark in pin order and leaves unplaced ones out`() {
    val red =
      AyahReadingBookmark(ReadingBookmarkType.RED, 2, 255, Instant.fromEpochSeconds(400))
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(
      red,
      EmptyReadingBookmark(ReadingBookmarkType.ORANGE, Instant.fromEpochSeconds(500)),
      teal
    )
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.take(4)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(2),
      BookmarkRowData.ReadingBookmarkItem(teal),
      BookmarkRowData.ReadingBookmarkItem(red),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `omits the reading bookmarks section when no pin is placed`() {
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(
      EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.fromEpochSeconds(500))
    )
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.first()).isEqualTo(BookmarkRowData.RecentPageHeader(RECENT_PAGES.size))
  }

  @Test
  fun `ayah bookmarks carry their ayah text`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS + PAGE_BOOKMARK)

    val presenter = makeBookmarkPresenter(fakeArabicDatabaseUtils())
    val result = getBookmarkResultByDateAndValidate(presenter)

    val quranInfo = QuranInfo(MadaniDataSource())
    assertThat(
      result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>()
        .associate { it.bookmark.id to it.bookmark.ayahText }
    ).containsExactly(
      "bookmark-42", "verse ${quranInfo.getAyahId(46, 1)}",
      "bookmark-2", "verse ${quranInfo.getAyahId(2, 4)}"
    )
  }

  @Test
  fun `ayah bookmarks fall back to sura and ayah without the arabic database`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    // the default presenter's arabic database throws, as a missing one would
    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(
      result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>().map { it.bookmark.ayahText }
    ).containsExactly(null, null)
  }

  @Test
  fun `renders grouped tag rows`() {
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    val result = getBookmarkResultAndValidate(makeBookmarkPresenter(), BookmarkSortOrder.SORT_DATE_ADDED, true)

    assertThat(result.rows).containsAtLeast(
      BookmarkRowData.TagHeader(TAGS[0], 1, false),
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), "tag-1"),
      BookmarkRowData.TagHeader(TAGS[1], 1, false),
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), "tag-2"),
    ).inOrder()
  }

  @Test
  fun `grouped rows sort by when each ayah joined that collection`() {
    fakeBookmarksDao.setTags(listOf(TAGS[0]))
    fakeBookmarksDao.setBookmarks(
      listOf(
        Bookmark("bookmark-1", 2, 4, 2, 100, listOf("tag-1")),
        Bookmark("bookmark-2", 46, 1, 502, 200, listOf("tag-1"))
      )
    )
    fakeBookmarksDao.setAddedDate("bookmark-1", "tag-1", timestamp = 300)

    val rows = getBookmarkResultAndValidate(
      makeBookmarkPresenter(), BookmarkSortOrder.SORT_DATE_ADDED, groupByTags = true
    ).rows.filterIsInstance<BookmarkRowData.BookmarkItem>()

    assertThat(rows.filter { it.tagId == "tag-1" }.map { it.bookmark.id })
      .containsExactly("bookmark-1", "bookmark-2").inOrder()
    assertThat(rows.filter { it.tagId == "fake-default" }.map { it.bookmark.id })
      .containsExactly("bookmark-2", "bookmark-1").inOrder()
  }

  @Test
  fun `a sort order changed on another screen applies when the tab returns`() = runTest {
    quranSettings.bookmarksGroupedByTags = false
    fakeBookmarksDao.setBookmarks(
      listOf(Bookmark("first", 2, 4, 2, 100), Bookmark("second", 46, 1, 502, 200))
    )
    val presenter = makeBookmarkPresenter()
    suspend fun boundIds(): List<String> {
      presenter.bind(view)
      val rows = updates.receive().rows
      presenter.unbind(view)
      return rows.filterIsInstance<BookmarkRowData.BookmarkItem>().map { it.bookmark.id }
    }

    assertThat(boundIds()).containsExactly("second", "first").inOrder()
    quranSettings.bookmarksSortOrder = BookmarkSortOrder.SORT_LOCATION
    assertThat(boundIds()).containsExactly("first", "second").inOrder()
    assertThat(presenter.getSortOrder()).isEqualTo(BookmarkSortOrder.SORT_LOCATION)
  }

  @Test
  fun `default collection is an ordinary header, listed above the named collections`() {
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    val result = getBookmarkResultAndValidate(
      makeBookmarkPresenter(), BookmarkSortOrder.SORT_DATE_ADDED, true
    )

    val headers = result.rows.filterIsInstance<BookmarkRowData.TagHeader>()
    assertThat(headers.map { it.tag.name })
      .containsExactly("Favorites", "Review", "Important")
      .inOrder()
    assertThat(headers.first().tag.isDefault).isTrue()
    assertThat(headers.first().tag.isSystem).isTrue()
    // every ayah bookmark is in the default collection in the fake, so nothing is left over
    assertThat(headers.first().count).isEqualTo(2)
  }

  @Test
  fun `system collection headers offer no rename or delete`() {
    val presenter = makeBookmarkPresenter()

    val systemHeader = presenter.getContextualOperationsForItems(
      listOf(
        QuranRow.Builder()
          .withType(QuranRow.BOOKMARK_HEADER)
          .withTagId("fake-default")
          .withReadOnlyCollection(true)
          .build()
      )
    )

    assertThat(systemHeader.asList()).containsExactly(false, false, false).inOrder()
  }

  @Test
  fun `collapsed collection hides its bookmarks but keeps its header and count`() {
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter()

    presenter.toggleCollectionCollapsed("tag-1")
    val result = getBookmarkResultAndValidate(
      presenter, BookmarkSortOrder.SORT_DATE_ADDED, true
    )

    assertThat(result.rows).containsAtLeast(
      BookmarkRowData.TagHeader(TAGS[0], 1, true),
      BookmarkRowData.TagHeader(TAGS[1], 1, false),
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), "tag-2"),
    ).inOrder()
    assertThat(result.rows).doesNotContain(
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), "tag-1")
    )
    assertThat(quranSettings.collapsedCollections).containsExactly("tag-1")
  }

  @Test
  fun `deleting a bookmark drops the collection count while the undo window is open`() {
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    quranSettings.bookmarksGroupedByTags = true
    val presenter = makeBookmarkPresenter()
    val current = getBookmarkResultAndValidate(
      presenter, BookmarkSortOrder.SORT_DATE_ADDED, true
    )

    val preview = presenter.previewAfterDeletion(
      current,
      listOf(
        QuranRow.Builder()
          .withType(QuranRow.AYAH_BOOKMARK)
          .withBookmark(taggedBookmark(AYAH_BOOKMARKS[0]))
          .withTagId("tag-1")
          .build()
      )
    )

    assertThat(preview.rows).contains(BookmarkRowData.TagHeader(TAGS[0], 0, false))
    assertThat(preview.rows).contains(BookmarkRowData.TagHeader(TAGS[1], 1, false))
    assertThat(preview.rows).doesNotContain(
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), "tag-1")
    )
  }

  @Test
  fun `a selected reading bookmark can only be deleted, alone or alongside other rows`() {
    val presenter = makeBookmarkPresenter()
    val readingBookmark = readingBookmarkRow(ReadingBookmarkType.TEAL)

    val alone = presenter.getContextualOperationsForItems(listOf(readingBookmark))
    val withBookmark = presenter.getContextualOperationsForItems(
      listOf(readingBookmark, QuranRow.Builder().withType(QuranRow.AYAH_BOOKMARK).build())
    )
    val withHeader = presenter.getContextualOperationsForItems(
      listOf(
        readingBookmark,
        QuranRow.Builder().withType(QuranRow.BOOKMARK_HEADER).withTagId("tag-1").build()
      )
    )

    assertThat(alone.asList()).containsExactly(false, true, false).inOrder()
    assertThat(withBookmark.asList()).containsExactly(false, true, false).inOrder()
    assertThat(withHeader.asList()).containsExactly(false, true, false).inOrder()
  }

  @Test
  fun `an unplaced reading bookmark row offers nothing`() {
    val presenter = makeBookmarkPresenter()

    val result = presenter.getContextualOperationsForItems(
      listOf(QuranRow.Builder().withType(QuranRow.PAGE_READING_BOOKMARK).build())
    )

    assertThat(result.asList()).containsExactly(false, false, false).inOrder()
  }

  @Test
  fun `deleting a reading bookmark drops it and the section count while the undo window is open`() {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    val red = AyahReadingBookmark(ReadingBookmarkType.RED, 2, 255, Instant.fromEpochSeconds(400))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, red)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    val current = getBookmarkResultByDateAndValidate(presenter)

    val preview = presenter.previewAfterDeletion(
      current, listOf(readingBookmarkRow(ReadingBookmarkType.TEAL))
    )

    assertThat(preview.rows.take(3)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1),
      BookmarkRowData.ReadingBookmarkItem(red),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `deleting the last reading bookmark takes its section header with it`() {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    val current = getBookmarkResultByDateAndValidate(presenter)

    val preview = presenter.previewAfterDeletion(
      current, listOf(readingBookmarkRow(ReadingBookmarkType.TEAL))
    )

    assertThat(preview.rows.filterIsInstance<BookmarkRowData.ReadingBookmarkHeader>()).isEmpty()
    assertThat(preview.rows.filterIsInstance<BookmarkRowData.ReadingBookmarkItem>()).isEmpty()
    assertThat(preview.rows.first()).isEqualTo(BookmarkRowData.RecentPageHeader(RECENT_PAGES.size))
  }

  @Test
  fun `removing a reading bookmark clears only its slot`() {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    val red = AyahReadingBookmark(ReadingBookmarkType.RED, 2, 255, Instant.fromEpochSeconds(400))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, red)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter()

    runBlocking {
      presenter.removeItems(listOf(readingBookmarkRow(ReadingBookmarkType.TEAL)))
    }

    assertThat(runBlocking { fakeReadingBookmarksDao.readingBookmarks() }).containsExactly(red)
    assertThat(fakeBookmarksDao.currentBookmarks().map { it.id })
      .containsExactly("bookmark-42", "bookmark-2")
  }

  @Test
  fun `a selected highlighted ayah can only be deleted, alone or alongside other rows`() {
    val presenter = makeBookmarkPresenter()
    val highlight = highlightRow(HIGHLIGHTS[0])

    val alone = presenter.getContextualOperationsForItems(listOf(highlight))
    val withBookmark = presenter.getContextualOperationsForItems(
      listOf(highlight, QuranRow.Builder().withType(QuranRow.AYAH_BOOKMARK).build())
    )

    assertThat(alone.asList()).containsExactly(false, true, false).inOrder()
    assertThat(withBookmark.asList()).containsExactly(false, true, false).inOrder()
  }

  @Test
  fun `deleting a highlighted ayah drops it and its color count while the undo window is open`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)
    val presenter = makeBookmarkPresenter()
    val current = getBookmarkResultAndValidate(presenter, BookmarkSortOrder.SORT_LOCATION)

    val preview = presenter.previewAfterDeletion(current, listOf(highlightRow(HIGHLIGHTS[0])))

    assertThat(preview.rows).containsAtLeast(
      BookmarkRowData.HighlightColorItem(HighlightColor.GREEN, 1),
      BookmarkRowData.HighlightColorItem(HighlightColor.BLUE, 1)
    ).inOrder()
    assertThat(preview.rows.filterIsInstance<BookmarkRowData.HighlightedAyahItem>())
      .containsExactly(
        BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS[1]),
        BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS[2])
      ).inOrder()
    assertThat(preview.rows.filterIsInstance<BookmarkRowData.BookmarkItem>()).hasSize(2)
  }

  @Test
  fun `deleting the last ayah row takes the ayahs header with it`() {
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeHighlightsDao.setHighlights(listOf(HIGHLIGHTS[2]))
    val presenter = makeBookmarkPresenter()
    val current = getBookmarkResultByDateAndValidate(presenter)
    assertThat(current.rows).contains(BookmarkRowData.AyahBookmarksHeader)

    val preview = presenter.previewAfterDeletion(current, listOf(highlightRow(HIGHLIGHTS[2])))

    assertThat(preview.rows).doesNotContain(BookmarkRowData.AyahBookmarksHeader)
    assertThat(preview.rows).contains(BookmarkRowData.HighlightColorItem(HighlightColor.GREEN, 0))
  }

  @Test
  fun `removing a highlighted ayah clears only its highlight`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)
    val presenter = makeBookmarkPresenter()

    runBlocking { presenter.removeItems(listOf(highlightRow(HIGHLIGHTS[0]))) }

    assertThat(runBlocking { fakeHighlightsDao.highlightsFlow().first() })
      .containsExactly(HIGHLIGHTS[1], HIGHLIGHTS[2])
    assertThat(fakeBookmarksDao.currentBookmarks().map { it.id })
      .containsExactly("bookmark-42", "bookmark-2")
  }

  @Test
  fun `renders notes then highlights after recent pages, with every color and its count`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.take(10)).containsExactly(
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1]),
      BookmarkRowData.NotesHeader(null),
      BookmarkRowData.HighlightsHeader(isCollapsed = false),
      BookmarkRowData.HighlightColorItem(HighlightColor.YELLOW, 0),
      BookmarkRowData.HighlightColorItem(HighlightColor.GREEN, 1),
      BookmarkRowData.HighlightColorItem(HighlightColor.BLUE, 2),
      BookmarkRowData.HighlightColorItem(HighlightColor.PINK, 0),
      BookmarkRowData.HighlightColorItem(HighlightColor.PURPLE, 0)
    ).inOrder()
  }

  @Test
  fun `ungrouped list has one row per ayah, highlighted or bookmarked`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)

    val result = getBookmarkResultAndValidate(
      makeBookmarkPresenter(), BookmarkSortOrder.SORT_LOCATION
    )

    val ayahRows = result.rows.dropWhile { row -> row !is BookmarkRowData.AyahBookmarksHeader }
    assertThat(ayahRows.first()).isInstanceOf(BookmarkRowData.AyahBookmarksHeader::class.java)
    assertThat(ayahRows.drop(1)).containsExactly(
      // 2:4 is bookmarked, the other four ayat are highlighted, and none is both
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[1]), null, AyahMark.Unhighlighted),
      BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS[0]),
      BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS[1]),
      BookmarkRowData.BookmarkItem(taggedBookmark(AYAH_BOOKMARKS[0]), null, AyahMark.Unhighlighted),
      BookmarkRowData.HighlightedAyahItem(HIGHLIGHTS[2])
    ).inOrder()
  }

  @Test
  fun `highlighted ayat in the ungrouped list carry their ayah text, like the bookmarks`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)

    val presenter = makeBookmarkPresenter(fakeArabicDatabaseUtils())
    val result = getBookmarkResultAndValidate(presenter, BookmarkSortOrder.SORT_LOCATION)

    val quranInfo = QuranInfo(MadaniDataSource())
    assertThat(
      result.rows.filterIsInstance<BookmarkRowData.HighlightedAyahItem>()
        .associate { it.highlight.suraAyah to it.ayahText }
    ).containsExactly(
      SuraAyah(2, 255), "verse ${quranInfo.getAyahId(2, 255)}",
      SuraAyah(3, 93), "verse ${quranInfo.getAyahId(3, 93)}",
      SuraAyah(50, 44), "verse ${quranInfo.getAyahId(50, 44)}"
    )
  }

  @Test
  fun `a bookmarked ayah that is also highlighted is one row carrying the mark`() {
    val bookmark = Bookmark("bookmark-99", 2, 255, 42, 500)
    fakeBookmarksDao.setBookmarks(listOf(bookmark))
    fakeHighlightsDao.setHighlights(listOf(HIGHLIGHTS[0]))

    val result = getBookmarkResultAndValidate(
      makeBookmarkPresenter(), BookmarkSortOrder.SORT_LOCATION
    )

    assertThat(result.rows.filterIsInstance<BookmarkRowData.HighlightedAyahItem>()).isEmpty()
    assertThat(result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>()).containsExactly(
      BookmarkRowData.BookmarkItem(
        taggedBookmark(bookmark), null, AyahMark.Highlighted(HighlightColor.BLUE)
      )
    )
  }

  @Test
  fun `grouped rows say nothing about highlights, since collections are the axis there`() {
    val bookmark = Bookmark("bookmark-99", 2, 255, 42, 500, listOf("tag-1"))
    fakeBookmarksDao.setTags(TAGS)
    fakeBookmarksDao.setBookmarks(listOf(bookmark))
    fakeHighlightsDao.setHighlights(listOf(HIGHLIGHTS[0]))
    quranSettings.bookmarksGroupedByTags = true
    val presenter = makeBookmarkPresenter()

    val result = getBookmarkResultAndValidate(
      presenter, BookmarkSortOrder.SORT_DATE_ADDED, true
    )

    assertThat(result.rows).contains(
      BookmarkRowData.BookmarkItem(taggedBookmark(bookmark), "tag-1", AyahMark.Bookmark)
    )
    // and the collection names are already in the headers, so the rows do not repeat them
    assertThat(presenter.isGroupedByTags).isTrue()
    assertThat(presenter.shouldShowInlineTags()).isFalse()
  }

  @Test
  fun `highlights section is there but collapsed when there are no highlights`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows.take(2)).containsExactly(
      BookmarkRowData.NotesHeader(null),
      BookmarkRowData.HighlightsHeader(isCollapsed = true)
    ).inOrder()
    assertThat(result.rows.filterIsInstance<BookmarkRowData.HighlightColorItem>()).isEmpty()
  }

  @Test
  fun `an expanded highlights section stays expanded with no highlights left`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter()
    getBookmarkResultByDateAndValidate(presenter)

    presenter.toggleHighlightsCollapsed()
    val result = getBookmarkResultByDateAndValidate(presenter)

    assertThat(result.rows[1])
      .isEqualTo(BookmarkRowData.HighlightsHeader(isCollapsed = false))
    assertThat(result.rows.filterIsInstance<BookmarkRowData.HighlightColorItem>()).hasSize(5)
  }

  @Test
  fun `a collapsed highlights section keeps its count and hides its colors`() {
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)
    val presenter = makeBookmarkPresenter()
    getBookmarkResultByDateAndValidate(presenter)

    presenter.toggleHighlightsCollapsed()
    val result = getBookmarkResultByDateAndValidate(presenter)

    assertThat(result.rows[1])
      .isEqualTo(BookmarkRowData.HighlightsHeader(isCollapsed = true))
    assertThat(result.rows.filterIsInstance<BookmarkRowData.HighlightColorItem>()).isEmpty()
  }

  @Test
  fun `an empty tab has no rows at all, so its empty state can show`() {
    val result = getBookmarkResultByDateAndValidate(makeBookmarkPresenter())

    assertThat(result.rows).isEmpty()
  }

  @Test
  fun `old page bookmarks are explained until dismissed, however the list is grouped`() {
    fakeBookmarksDao.setTags(TAGS + OLD_PAGE_BOOKMARKS)
    fakeBookmarksDao.setBookmarks(listOf(AYAH_BOOKMARKS[0].copy(tags = listOf(OLD_PAGE_BOOKMARKS.id))))
    val presenter = makeBookmarkPresenter()
    presenter.toggleCollectionCollapsed(OLD_PAGE_BOOKMARKS.id)
    val results = listOf(false, true).map { grouped ->
      getBookmarkResultAndValidate(presenter, BookmarkSortOrder.SORT_DATE_ADDED, grouped)
    }

    // the collection can also come from another device
    assertThat(results.map(presenter::oldPageBookmarksToExplain)).containsExactly(null, null)

    quranSettings.offerOldPageBookmarksCard()
    assertThat(results.map(presenter::oldPageBookmarksToExplain))
      .containsExactly(OLD_PAGE_BOOKMARKS, OLD_PAGE_BOOKMARKS)

    presenter.dismissOldPageBookmarksCard()
    assertThat(results.map(presenter::oldPageBookmarksToExplain)).containsExactly(null, null)
  }

  @Test
  fun `an empty or missing old page bookmarks collection is not explained`() {
    quranSettings.offerOldPageBookmarksCard()
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter()

    for (tags in listOf(TAGS, TAGS + OLD_PAGE_BOOKMARKS)) {
      fakeBookmarksDao.setTags(tags)
      for (grouped in listOf(false, true)) {
        val result = getBookmarkResultAndValidate(presenter, BookmarkSortOrder.SORT_DATE_ADDED, grouped)
        assertThat(presenter.oldPageBookmarksToExplain(result)).isNull()
      }
    }
  }

  @Test
  fun `group by tags toggles setting`() {
    quranSettings.bookmarksGroupedByTags = true
    val presenter = makeBookmarkPresenter()

    presenter.toggleGroupByTags()

    assertThat(presenter.isGroupedByTags).isFalse()
    assertThat(quranSettings.bookmarksGroupedByTags).isFalse()
  }

  @Test
  fun `contextual actions allow editing one tag header and tagging bookmark rows`() {
    val presenter = makeBookmarkPresenter()
    val tagHeaderResult = presenter.getContextualOperationsForItems(
      listOf(QuranRow.Builder().withType(QuranRow.BOOKMARK_HEADER).withTagId("tag-1").build())
    )
    val bookmarkResult = presenter.getContextualOperationsForItems(
      listOf(
        QuranRow.Builder().withType(QuranRow.AYAH_BOOKMARK).build()
      )
    )

    assertThat(tagHeaderResult.asList()).containsExactly(true, true, false).inOrder()
    assertThat(bookmarkResult.asList()).containsExactly(false, true, true).inOrder()
  }

  @Test
  fun `contextual actions ignore non-tag collection header`() {
    val presenter = makeBookmarkPresenter()
    val result = presenter.getContextualOperationsForItems(
      listOf(
        QuranRow.Builder()
          .withType(QuranRow.BOOKMARK_HEADER)
          .build()
      )
    )

    assertThat(result.asList()).containsExactly(false, false, false).inOrder()
  }

  @Test
  fun `location sort delegates to bookmarks dao`() {
    fakeBookmarksDao.setBookmarks(
      listOf(
        Bookmark("bookmark-1", 4, 1, 75, 2),
        Bookmark("bookmark-2", 2, 255, 42, 1)
      )
    )

    val result = getBookmarkResultAndValidate(makeBookmarkPresenter(), BookmarkSortOrder.SORT_LOCATION)

    assertThat(result.rows.filterIsInstance<BookmarkRowData.BookmarkItem>().map { it.bookmark.id })
      .containsExactly("bookmark-2", "bookmark-1")
      .inOrder()
  }

  private fun makeBookmarkPresenter(
    arabicDatabaseUtils: ArabicDatabaseUtils? = null,
    recentPagesDao: RecentPagesDao = fakeRecentPagesDao,
    readingBookmarksDao: ReadingBookmarksDao = fakeReadingBookmarksDao,
    highlightsDao: HighlightsDao = fakeHighlightsDao,
    notes: Flow<List<Note>> = emptyFlow()
  ): BookmarkPresenter {
    return BookmarkPresenter(
      fakeBookmarksDao,
      recentPagesDao,
      readingBookmarksDao,
      highlightsDao,
      object : NotesDao {
        override fun notesFlow() = notes
        override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) = error("Unexpected add")
        override suspend fun updateNote(id: String, body: String) = error("Unexpected update")
        override suspend fun deleteNote(id: String) = error("Unexpected delete")
      },
      quranSettings,
      {
        arabicDatabaseUtils ?: throw IllegalStateException("ArabicDatabaseUtils not wired up in test")
      },
    )
  }

  private fun fakeArabicDatabaseUtils(): ArabicDatabaseUtils {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val pageProvider = FakePageProvider()
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val quranScreenInfo = QuranScreenInfo(
      context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    )
    return object : ArabicDatabaseUtils(
      context,
      QuranInfo(MadaniDataSource()),
      QuranFileUtils(context, pageProvider, quranScreenInfo)
    ) {
      override fun getArabicDatabaseHandler(): DatabaseHandler? = null

      override fun getAyahTextForAyat(ayat: List<Int>): Map<Int, String> =
        ayat.associateWith { ayahId -> "verse $ayahId" }
    }
  }

  private fun getBookmarkResultByDateAndValidate(presenter: BookmarkPresenter): BookmarkRawResult {
    return getBookmarkResultAndValidate(presenter, BookmarkSortOrder.SORT_DATE_ADDED)
  }

  private fun getBookmarkResultAndValidate(
    presenter: BookmarkPresenter,
    sortOrder: Int,
    groupByTags: Boolean = false
  ): BookmarkRawResult {
    return runBlocking {
      presenter.getBookmarksList(sortOrder, groupByTags)
    }
  }

  /** A placed pin's row, as the factory builds it; only the slot matters for removing it. */
  private fun readingBookmarkRow(slot: ReadingBookmarkType): QuranRow =
    QuranRow.Builder()
      .withType(QuranRow.PAGE_READING_BOOKMARK)
      .withPage(77)
      .withReadingBookmarkType(slot)
      .build()

  private fun highlightRow(highlight: Highlight): QuranRow =
    QuranRow.Builder()
      .withType(QuranRow.HIGHLIGHTED_AYAH)
      .withSura(highlight.suraAyah.sura)
      .withAyah(highlight.suraAyah.ayah)
      .withHighlightColor(highlight.color)
      .build()

  /** The fake puts every ayah bookmark in the default collection, the way the dao does. */
  private fun taggedBookmark(bookmark: Bookmark): Bookmark =
    bookmark.copy(tags = bookmark.tags + "fake-default")

  private companion object {
    private val TAGS = listOf(
      Tag("tag-1", "Review"),
      Tag("tag-2", "Important")
    )
    private val OLD_PAGE_BOOKMARKS = Tag("tag-3", "Old Page Bookmarks")
    private val AYAH_BOOKMARKS = listOf(
      Bookmark("bookmark-42", 46, 1, 502, 200, listOf("tag-1", "tag-2")),
      Bookmark("bookmark-2", 2, 4, 2, 100)
    )
    private val PAGE_BOOKMARK = Bookmark("bookmark-23", null, null, 400, 300)
    private val RECENT_PAGES = listOf(
      RecentPage(42, Instant.fromEpochSeconds(200)),
      RecentPage(43, Instant.fromEpochSeconds(100))
    )
    private val HIGHLIGHTS = listOf(
      Highlight(SuraAyah(2, 255), HighlightColor.BLUE, Instant.fromEpochSeconds(300)),
      Highlight(SuraAyah(3, 93), HighlightColor.BLUE, Instant.fromEpochSeconds(200)),
      Highlight(SuraAyah(50, 44), HighlightColor.GREEN, Instant.fromEpochSeconds(100))
    )
  }
}
