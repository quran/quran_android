package com.quran.labs.androidquran.presenter.bookmark

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.dao.RecentPagesDao
import com.quran.data.di.AppCoroutineScope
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
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.labs.test.RxSchedulerRule
import com.quran.labs.test.TestDispatcherRule
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.TestScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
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

  private val updates = Channel<List<BookmarkRowData>>(Channel.UNLIMITED)
  private val view = BookmarkView { updates.trySend(it) }

  private lateinit var quranSettings: QuranSettings
  private lateinit var fakeBookmarksDao: FakeBookmarksDao
  private lateinit var fakeRecentPagesDao: FakeRecentPagesDao
  private lateinit var fakeReadingBookmarksDao: FakeReadingBookmarksDao
  private val readingBookmarkSlots = FakeReadingBookmarkSlotStore()
  private val appCoroutineScope = AppCoroutineScope()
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
    appCoroutineScope.cancel()
    QuranSettings.setInstance(null)
  }

  @Test
  fun `first notifications after rebind refresh recents pins and highlights independently`() = runTest {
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
      assertThat(updates.receive()).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))

      val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
      fakeReadingBookmarksDao.setReadingBookmark(pin)
      pins.emit(listOf(pin))
      assertThat(updates.receive()).contains(item(pin))

      fakeHighlightsDao.setHighlights(HIGHLIGHTS)
      highlights.emit(HIGHLIGHTS)
      assertThat(updates.receive()).contains(BookmarkRowData.HighlightColorItem(HighlightColor.BLUE, 2))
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
      val row = item(pin)
      assertThat(updates.receive()).contains(row)
      presenter.deleteAfterSomeTime(listOf(readingBookmarkRow(pin.slot)))
      assertThat(updates.receive()).doesNotContain(row)
      timer.advanceTimeBy(BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS.toLong(), TimeUnit.MILLISECONDS)
      assertThat(fakeReadingBookmarksDao.readingBookmarks()).isEmpty()
      assertThat(updates.receive()).doesNotContain(row)
      presenter.requestData(false)
      assertThat(updates.receive()).doesNotContain(row)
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
      assertThat(updates.receive()).contains(BookmarkRowData.RecentPage(RECENT_PAGES.first()))
      val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
      fakeReadingBookmarksDao.setReadingBookmark(pin)
      assertThat(updates.receive()).contains(item(pin))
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
      val newer = BookmarkRowData.RecentPage(RECENT_PAGES.first())
      while (newer !in updates.receive()) Unit
      release.complete(Unit)
      testScheduler.runCurrent()
      generateSequence { updates.tryReceive().getOrNull() }.forEach { assertThat(it).contains(newer) }
    } finally {
      release.complete(Unit)
      presenter.unbind(view)
    }
  }

  @Test
  fun `renders recent pages ahead of collections`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.take(5)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true),
      item(unplaced(ReadingBookmarkType.ORANGE)),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1])
    ).inOrder()
  }

  @Test
  fun `toggling recent pages shows the last page or all pages and remembers the choice`() = runTest {
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      val all = updates.receive()
      assertThat(all.filterIsInstance<BookmarkRowData.RecentPage>()).hasSize(RECENT_PAGES.size)

      presenter.toggleShowRecents()
      val collapsed = updates.receive()
      assertThat(collapsed).contains(BookmarkRowData.RecentPageHeader(1))
      assertThat(collapsed.filterIsInstance<BookmarkRowData.RecentPage>())
        .containsExactly(BookmarkRowData.RecentPage(RECENT_PAGES.first()))
      assertThat(quranSettings.showRecents).isFalse()

      presenter.toggleShowRecents()
      assertThat(updates.receive()).isEqualTo(all)
      assertThat(quranSettings.showRecents).isTrue()
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `renders reading bookmark ahead of recent pages`() {
    val readingBookmark = PageReadingBookmark(ReadingBookmarkType.ORANGE, 42, Instant.fromEpochSeconds(300))
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeReadingBookmarksDao.setReadingBookmark(readingBookmark)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.take(5)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true),
      item(readingBookmark),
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

    val result = rows(makeBookmarkPresenter())

    assertThat(result.take(4)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(2, canAdd = true),
      item(teal, isOnlyOne = false),
      item(red, isOnlyOne = false),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `shows the first reading bookmark when none is in use`() {
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(
      EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.fromEpochSeconds(500))
    )
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.take(3)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true),
      item(unplaced(ReadingBookmarkType.ORANGE)),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `added reading bookmarks are listed before they are placed, up to all three`() {
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    readingBookmarkSlots.slots =
      mapOf(ReadingBookmarkType.TEAL to "Memorization", ReadingBookmarkType.ORANGE to null, ReadingBookmarkType.RED to "")

    assertThat(rows(makeBookmarkPresenter()).take(4)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(3, canAdd = false),
      item(unplaced(ReadingBookmarkType.TEAL, "Memorization"), isOnlyOne = false),
      item(unplaced(ReadingBookmarkType.ORANGE), isOnlyOne = false),
      item(unplaced(ReadingBookmarkType.RED), isOnlyOne = false)
    ).inOrder()
  }

  @Test
  fun `adding right after removing uses the color that was removed`() = runTest {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    val orange = PageReadingBookmark(ReadingBookmarkType.ORANGE, 50, Instant.fromEpochSeconds(400))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, orange)
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      while (item(teal, isOnlyOne = false) !in updates.receive()) Unit
      presenter.deleteAfterSomeTime(listOf(readingBookmarkRow(teal.slot)))
      while (BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true) !in updates.receive()) Unit
      assertThat(presenter.nextReadingBookmark()).isEqualTo(teal.slot)

      presenter.addReadingBookmark("Memorization")

      val added = item(unplaced(ReadingBookmarkType.TEAL, "Memorization"), isOnlyOne = false)
      while (added !in updates.receive().map { it.withoutTimestamp() }) Unit
      assertThat(fakeReadingBookmarksDao.readingBookmarks()).containsExactly(orange)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `deleting a reading bookmark drops it and the section count while the undo window is open`() {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    val red = AyahReadingBookmark(ReadingBookmarkType.RED, 2, 255, Instant.fromEpochSeconds(400))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, red)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    val current = runBlocking { presenter.loadBookmarks() }

    val preview = presenter.rows(
      current, listOf(readingBookmarkRow(ReadingBookmarkType.TEAL))
    )

    assertThat(preview.take(3)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true),
      item(red),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `deleting the last reading bookmark only clears it`() {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.fromEpochSeconds(300))
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    val current = runBlocking { presenter.loadBookmarks() }

    val preview = presenter.rows(
      current, listOf(readingBookmarkRow(ReadingBookmarkType.TEAL))
    )

    assertThat(preview.take(3)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(1, canAdd = true),
      item(EmptyReadingBookmark(teal.slot, teal.timestamp)),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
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
  fun `renders highlights after recent pages, with every color and its count`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.afterReadingBookmarks().take(9)).containsExactly(
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1]),
      BookmarkRowData.HighlightsHeader(isCollapsed = false),
      BookmarkRowData.HighlightColorItem(HighlightColor.YELLOW, 0),
      BookmarkRowData.HighlightColorItem(HighlightColor.GREEN, 1),
      BookmarkRowData.HighlightColorItem(HighlightColor.BLUE, 2),
      BookmarkRowData.HighlightColorItem(HighlightColor.PINK, 0),
      BookmarkRowData.HighlightColorItem(HighlightColor.PURPLE, 0)
    ).inOrder()
  }

  @Test
  fun `highlights section is there but collapsed when there are no highlights`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.afterReadingBookmarks().first())
      .isEqualTo(BookmarkRowData.HighlightsHeader(isCollapsed = true))
    assertThat(result.filterIsInstance<BookmarkRowData.HighlightColorItem>()).isEmpty()
  }

  @Test
  fun `an expanded highlights section stays expanded with no highlights left`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    val presenter = makeBookmarkPresenter()
    rows(presenter)

    presenter.toggleHighlightsCollapsed()
    val result = rows(presenter)

    assertThat(result.afterReadingBookmarks().first())
      .isEqualTo(BookmarkRowData.HighlightsHeader(isCollapsed = false))
    assertThat(result.filterIsInstance<BookmarkRowData.HighlightColorItem>()).hasSize(5)
  }

  @Test
  fun `a collapsed highlights section hides its colors`() {
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)
    val presenter = makeBookmarkPresenter()
    rows(presenter)

    presenter.toggleHighlightsCollapsed()
    val result = rows(presenter)

    assertThat(result.afterReadingBookmarks().first())
      .isEqualTo(BookmarkRowData.HighlightsHeader(isCollapsed = true))
    assertThat(result.filterIsInstance<BookmarkRowData.HighlightColorItem>()).isEmpty()
  }

  @Test
  fun `an empty tab has no rows at all, so its empty state can show`() {
    val result = rows(makeBookmarkPresenter())

    assertThat(result).isEmpty()
  }

  @Test
  fun `collections follow saved ayahs, favorites and old pages in name order`() = runTest {
    val favorites = fakeBookmarksDao.tags().single()
    val alpha = Tag("alpha", "alpha")
    val readOnly = Tag("blue", "Blue", isReadOnly = true)
    fakeBookmarksDao.setTags(TAGS + listOf(readOnly, OLD_PAGE_BOOKMARKS, alpha))
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS + PAGE_BOOKMARK.copy(tags = listOf(alpha.id)))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(OLD_PAGE_BOOKMARKS.id))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 6), setOf(OLD_PAGE_BOOKMARKS.id, alpha.id))
    val presenter = makeBookmarkPresenter()

    val expected = listOf(
      BookmarkRowData.HighlightsHeader(true),
      BookmarkRowData.CollectionsHeader,
      BookmarkRowData.SavedAyahs(3),
      BookmarkRowData.CollectionItem(favorites, 2),
      BookmarkRowData.CollectionItem(OLD_PAGE_BOOKMARKS, 2),
      BookmarkRowData.CollectionItem(alpha, 1),
      BookmarkRowData.CollectionItem(readOnly, 0),
      BookmarkRowData.CollectionItem(TAGS[1], 1),
      BookmarkRowData.CollectionItem(TAGS[0], 1)
    )
    assertThat(presenter.rows(presenter.loadBookmarks()).afterReadingBookmarks()).isEqualTo(expected)
  }

  @Test
  fun `a newly created collection appears without reopening the tab`() = runTest {
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      assertThat(updates.receive()).isEmpty()

      val id = fakeBookmarksDao.addTag("Review")

      assertThat(updates.receive()).contains(BookmarkRowData.CollectionItem(Tag(id, "Review"), 0))
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `an empty user collection keeps the tab visible until it is deleted`() = runTest {
    val favorites = fakeBookmarksDao.tags().single()
    val tag = TAGS.first()
    fakeBookmarksDao.setTags(listOf(tag))
    val presenter = makeBookmarkPresenter()
    val data = presenter.loadBookmarks()

    assertThat(presenter.rows(data).afterReadingBookmarks()).containsExactly(
      BookmarkRowData.HighlightsHeader(true),
      BookmarkRowData.CollectionsHeader,
      BookmarkRowData.SavedAyahs(0),
      BookmarkRowData.CollectionItem(favorites, 0),
      BookmarkRowData.CollectionItem(tag, 0)
    ).inOrder()
    assertThat(presenter.rows(data, listOf(collectionRow(tag)))).isEmpty()
  }

  @Test
  fun `deletion preview counts remaining memberships and undo restores the collections`() = runTest {
    val timer = TestScheduler()
    RxJavaPlugins.setComputationSchedulerHandler { timer }
    val (review, important) = TAGS
    val kept = Tag("kept", "Kept")
    fakeBookmarksDao.setTags(TAGS + listOf(kept, OLD_PAGE_BOOKMARKS))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 1), setOf(review.id, important.id))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 2), setOf(review.id, kept.id))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 3), setOf(important.id, OLD_PAGE_BOOKMARKS.id))
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      val original = updates.receive()
      assertThat(original).contains(BookmarkRowData.SavedAyahs(3))
      presenter.deleteAfterSomeTime(TAGS.map(::collectionRow))
      val preview = updates.receive()
      assertThat(preview).contains(BookmarkRowData.SavedAyahs(1))
      assertThat(preview.filterIsInstance<BookmarkRowData.CollectionItem>().map { it.tag.id })
        .containsExactly("fake-default", OLD_PAGE_BOOKMARKS.id, kept.id).inOrder()

      presenter.requestData(false)
      assertThat(updates.receive()).isEqualTo(preview)
      presenter.cancelDeletion()
      presenter.requestData(true)
      assertThat(updates.receive()).isEqualTo(original)
      timer.advanceTimeBy(BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS.toLong(), TimeUnit.MILLISECONDS)
      assertThat(fakeBookmarksDao.currentTags()).containsAtLeastElementsIn(TAGS)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `committing collection deletion leaves read-only collections alone`() = runTest {
    val protected = Tag("green", "Green", isReadOnly = true)
    fakeBookmarksDao.setTags(TAGS + protected)
    val presenter = makeBookmarkPresenter()

    presenter.removeItems((TAGS + protected).map(::collectionRow))

    assertThat(fakeBookmarksDao.currentTags()).containsExactly(protected)
  }

  @Test
  fun `old page bookmarks are explained until dismissed or removed`() = runTest {
    fakeBookmarksDao.setTags(listOf(OLD_PAGE_BOOKMARKS))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(OLD_PAGE_BOOKMARKS.id))
    val presenter = makeBookmarkPresenter()
    val data = presenter.loadBookmarks()
    val rows = presenter.rows(data)
    assertThat(rows).contains(BookmarkRowData.SavedAyahs(0))
    assertThat(presenter.oldPageBookmarksToExplain(rows)).isNull()

    quranSettings.offerOldPageBookmarksCard()
    assertThat(presenter.oldPageBookmarksToExplain(rows)).isEqualTo(OLD_PAGE_BOOKMARKS)
    val preview = presenter.rows(data, listOf(collectionRow(OLD_PAGE_BOOKMARKS)))
    assertThat(presenter.oldPageBookmarksToExplain(preview)).isNull()

    presenter.dismissOldPageBookmarksCard()
    assertThat(presenter.oldPageBookmarksToExplain(rows)).isNull()
  }

  @Test
  fun `an empty, missing or system collection never triggers the old page card`() {
    quranSettings.offerOldPageBookmarksCard()
    val presenter = makeBookmarkPresenter()
    val system = OLD_PAGE_BOOKMARKS.copy(isSystem = true)
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    for (tags in listOf(TAGS, TAGS + OLD_PAGE_BOOKMARKS)) {
      fakeBookmarksDao.setTags(tags)
      assertThat(presenter.oldPageBookmarksToExplain(rows(presenter))).isNull()
    }

    fakeBookmarksDao.setTags(listOf(system))
    fakeBookmarksDao.setBookmarks(listOf(AYAH_BOOKMARKS.first().copy(tags = listOf(system.id))))
    assertThat(presenter.oldPageBookmarksToExplain(rows(presenter))).isNull()
  }

  private fun makeBookmarkPresenter(
    recentPagesDao: RecentPagesDao = fakeRecentPagesDao,
    readingBookmarksDao: ReadingBookmarksDao = fakeReadingBookmarksDao,
    highlightsDao: HighlightsDao = fakeHighlightsDao
  ): BookmarkPresenter {
    return BookmarkPresenter(
      fakeBookmarksDao,
      recentPagesDao,
      ReadingBookmarksInUse(readingBookmarksDao, readingBookmarkSlots),
      highlightsDao,
      quranSettings,
      appCoroutineScope
    )
  }

  private fun rows(presenter: BookmarkPresenter): List<BookmarkRowData> = runBlocking {
    presenter.rows(presenter.loadBookmarks())
  }

  private fun item(bookmark: ReadingBookmark, isOnlyOne: Boolean = true) =
    BookmarkRowData.ReadingBookmarkItem(bookmark, isOnlyOne)

  private fun List<BookmarkRowData>.afterReadingBookmarks() = dropWhile {
    it is BookmarkRowData.ReadingBookmarkHeader || it is BookmarkRowData.ReadingBookmarkItem
  }

  private fun unplaced(slot: ReadingBookmarkType, name: String? = null) =
    EmptyReadingBookmark(slot, Instant.DISTANT_PAST, name)

  private fun BookmarkRowData.withoutTimestamp(): BookmarkRowData {
    val bookmark = (this as? BookmarkRowData.ReadingBookmarkItem)?.readingBookmark as? EmptyReadingBookmark
    return if (bookmark == null) this else copy(readingBookmark = bookmark.copy(timestamp = Instant.DISTANT_PAST))
  }

  private fun collectionRow(tag: Tag): QuranRow =
    QuranRow.Builder().withType(QuranRow.COLLECTION).withCollection(tag).build()

  /** A placed pin's row, as the factory builds it; only the slot matters for removing it. */
  private fun readingBookmarkRow(slot: ReadingBookmarkType): QuranRow =
    QuranRow.Builder()
      .withType(QuranRow.PAGE_READING_BOOKMARK)
      .withPage(77)
      .withReadingBookmarkType(slot)
      .build()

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
