package com.quran.labs.androidquran.presenter.bookmark

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarkTracker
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
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.test.FakeReadingBookmarksDao
import com.quran.labs.test.RxSchedulerRule
import com.quran.labs.test.TestDispatcherRule
import com.quran.labs.test.readingBookmarksOf
import io.reactivex.rxjava3.plugins.RxJavaPlugins
import io.reactivex.rxjava3.schedulers.TestScheduler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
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
    val pins = MutableSharedFlow<ReadingBookmarks>()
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
      pins.emit(readingBookmarksOf(pin))
      assertThat(updates.receive()).contains(item(pin))

      fakeHighlightsDao.setHighlights(HIGHLIGHTS)
      highlights.emit(HIGHLIGHTS)
      assertThat(updates.receive()).contains(HIGHLIGHT_COUNTS)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `a late pin notification cannot bring a deletion back`() = runTest {
    val pin = PageReadingBookmark(ReadingBookmarkType.ORANGE, 55, Instant.fromEpochSeconds(200))
    fakeReadingBookmarksDao.setReadingBookmark(pin)
    val pins = object : ReadingBookmarksDao by fakeReadingBookmarksDao {
      override fun readingBookmarksFlow() = flowOf(readingBookmarksOf(pin))
    }
    val presenter = makeBookmarkPresenter(readingBookmarksDao = pins)
    presenter.bind(view)
    try {
      val row = item(pin)
      assertThat(updates.receive()).contains(row)
      presenter.delete(listOf(readingBookmarkRow(pin.slot)))
      awaitStored()
      while (updates.tryReceive().isSuccess) Unit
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
          emit(readingBookmarksOf())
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
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = false),
      item(unplaced(ReadingBookmarkType.TEAL)),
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
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true),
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
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true),
      item(teal, isOnlyOne = false),
      item(red, isOnlyOne = false),
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size)
    ).inOrder()
  }

  @Test
  fun `added reading bookmarks are listed before they are placed, up to all three`() {
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val teal = unplaced(ReadingBookmarkType.TEAL, "Memorization")
    val orange = unplaced(ReadingBookmarkType.ORANGE, "Khatmah")
    val red = unplaced(ReadingBookmarkType.RED, "Review")
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, orange, red)

    assertThat(rows(makeBookmarkPresenter()).take(4)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(canAdd = false, isInUse = true),
      item(teal, isOnlyOne = false),
      item(red, isOnlyOne = false),
      item(orange, isOnlyOne = false)
    ).inOrder()
  }

  @Test
  fun `removing a reading bookmark takes it off the list at once, and undo puts it back`() = runTest {
    val teal = PageReadingBookmark(ReadingBookmarkType.TEAL, 77, FAKE_TIME, "Hifz")
    val red = AyahReadingBookmark(ReadingBookmarkType.RED, 2, 255, FAKE_TIME)
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(teal, red)
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      awaitRows { item(teal, isOnlyOne = false) in it }
      presenter.delete(listOf(readingBookmarkRow(teal.slot)))
      awaitRows { it.take(2) == listOf(BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true), item(red)) }
      awaitStored(red)

      presenter.undoDeletion()
      awaitRows { item(teal, isOnlyOne = false) in it }
      awaitStored(teal, red)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `removing the last reading bookmark too, name and all, leaves an empty one`() = runTest {
    val named = PageReadingBookmark(ReadingBookmarkType.ORANGE, 50, FAKE_TIME, "Khatmah")
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(PageReadingBookmark(ReadingBookmarkType.TEAL, 77, FAKE_TIME), named)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      awaitRows { BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true) in it }
      presenter.delete(listOf(readingBookmarkRow(ReadingBookmarkType.TEAL)))
      awaitRows { item(named) in it }
      val last = readingBookmarkRow(ReadingBookmarkType.ORANGE)
      assertThat(presenter.isLastReadingBookmark(last)).isTrue()
      assertThat(presenter.isUnusedReadingBookmark(last)).isFalse()
      presenter.delete(listOf(last))
      awaitRows { item(EmptyReadingBookmark(ReadingBookmarkType.TEAL, FAKE_TIME)) in it }
      assertThat(presenter.isUnusedReadingBookmark(readingBookmarkRow(ReadingBookmarkType.TEAL))).isTrue()

      presenter.undoDeletion()
      awaitRows { item(named) in it }
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `a reading bookmark placed right after removing it stays, even after undo`() = runTest {
    val timer = TestScheduler()
    RxJavaPlugins.setComputationSchedulerHandler { timer }
    val old = PageReadingBookmark(ReadingBookmarkType.ORANGE, 50, FAKE_TIME)
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(old)
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    awaitRows { item(old) in it }
    presenter.delete(listOf(readingBookmarkRow(old.slot)))
    awaitStored()
    presenter.unbind(view)

    fakeReadingBookmarksDao.setPageReadingBookmark(old.slot, 100)
    timer.advanceTimeBy(1, TimeUnit.MINUTES)
    presenter.undoDeletion()
    runBlocking { delay(100) }
    awaitStored(old.copy(page = 100))
  }

  @Test
  fun `a refused color is not offered again right away`() = runTest {
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(unplaced(ReadingBookmarkType.RED, "Review"))
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      updates.receive()
      assertThat(presenter.nextReadingBookmark()).isEqualTo(ReadingBookmarkType.TEAL)
      assertThat(presenter.nextReadingBookmark(refused = ReadingBookmarkType.TEAL)).isEqualTo(ReadingBookmarkType.ORANGE)
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `the only bookmark is listed and in use when it has a name`() {
    val named = unplaced(ReadingBookmarkType.ORANGE, "Khatmah")
    fakeReadingBookmarksDao = FakeReadingBookmarksDao(named)
    assertThat(rows(makeBookmarkPresenter()).take(2)).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true), item(named)
    ).inOrder()
  }

  @Test
  fun `renders highlights after recent pages, with a count for each color in use`() {
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    fakeHighlightsDao.setHighlights(HIGHLIGHTS)

    val result = rows(makeBookmarkPresenter())

    assertThat(result.afterReadingBookmarks().take(5)).containsExactly(
      BookmarkRowData.RecentPageHeader(RECENT_PAGES.size),
      BookmarkRowData.RecentPage(RECENT_PAGES[0]),
      BookmarkRowData.RecentPage(RECENT_PAGES[1]),
      BookmarkRowData.HighlightsHeader(isInUse = true),
      HIGHLIGHT_COUNTS
    ).inOrder()
  }

  @Test
  fun `a new user sees all three sections, none of them in use`() = runTest {
    val favorites = fakeBookmarksDao.tags().single()

    assertThat(rows(makeBookmarkPresenter())).containsExactly(
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = false),
      item(unplaced(ReadingBookmarkType.TEAL)),
      BookmarkRowData.HighlightsHeader(isInUse = false),
      BookmarkRowData.Highlights(emptyMap()),
      BookmarkRowData.SavedAyahsHeader(isInUse = false),
      BookmarkRowData.CollectionItem(favorites, 0)
    ).inOrder()
  }

  @Test
  fun `each section is in use on its own`() {
    fun sectionsInUse() = rows(makeBookmarkPresenter()).mapNotNull {
      when (it) {
        is BookmarkRowData.ReadingBookmarkHeader -> it.isInUse
        is BookmarkRowData.HighlightsHeader -> it.isInUse
        is BookmarkRowData.SavedAyahsHeader -> it.isInUse
        else -> null
      }
    }
    fakeRecentPagesDao.setRecentPages(RECENT_PAGES)
    assertThat(sectionsInUse()).containsExactly(false, false, false).inOrder()

    fakeHighlightsDao.setHighlights(HIGHLIGHTS)
    assertThat(sectionsInUse()).containsExactly(false, true, false).inOrder()

    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS)
    assertThat(sectionsInUse()).containsExactly(false, true, true).inOrder()

    fakeReadingBookmarksDao.setReadingBookmark(PageReadingBookmark(ReadingBookmarkType.TEAL, 5, FAKE_TIME))
    assertThat(sectionsInUse()).containsExactly(true, true, true).inOrder()
  }

  @Test
  fun `collections follow all saved ayahs, favorites and old pages in name order`() = runTest {
    val favorites = fakeBookmarksDao.tags().single()
    val alpha = Tag("alpha", "alpha")
    val readOnly = Tag("blue", "Blue", isReadOnly = true)
    fakeBookmarksDao.setTags(TAGS + listOf(readOnly, OLD_PAGE_BOOKMARKS, alpha))
    fakeBookmarksDao.setBookmarks(AYAH_BOOKMARKS + PAGE_BOOKMARK.copy(tags = listOf(alpha.id)))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(OLD_PAGE_BOOKMARKS.id))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 6), setOf(OLD_PAGE_BOOKMARKS.id, alpha.id))
    val presenter = makeBookmarkPresenter()

    val expected = listOf(
      BookmarkRowData.HighlightsHeader(isInUse = false),
      BookmarkRowData.Highlights(emptyMap()),
      BookmarkRowData.SavedAyahsHeader(isInUse = true),
      BookmarkRowData.AllSavedAyahs(4),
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
  fun `all saved ayahs are listed only while two collections have some`() = runTest {
    val review = TAGS.first()
    fakeBookmarksDao.setTags(TAGS + OLD_PAGE_BOOKMARKS)
    val presenter = makeBookmarkPresenter()
    suspend fun all(remove: List<QuranRow> = emptyList()) =
      presenter.rows(presenter.loadBookmarks(), remove).filterIsInstance<BookmarkRowData.AllSavedAyahs>()

    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 1), setOf(review.id))
    assertThat(all()).isEmpty()

    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 2), setOf(OLD_PAGE_BOOKMARKS.id))
    assertThat(all()).containsExactly(BookmarkRowData.AllSavedAyahs(2))
    assertThat(all(remove = listOf(collectionRow(OLD_PAGE_BOOKMARKS)))).isEmpty()
  }

  @Test
  fun `a newly created collection appears without reopening the tab`() = runTest {
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      updates.receive()

      val id = fakeBookmarksDao.addTag("Review")

      assertThat(updates.receive()).contains(BookmarkRowData.CollectionItem(Tag(id, "Review"), 0))
    } finally {
      presenter.unbind(view)
    }
  }

  @Test
  fun `an empty user collection puts collections in use until it is deleted`() = runTest {
    val favorites = fakeBookmarksDao.tags().single()
    val tag = TAGS.first()
    fakeBookmarksDao.setTags(listOf(tag))
    val presenter = makeBookmarkPresenter()
    val data = presenter.loadBookmarks()

    assertThat(presenter.rows(data).afterReadingBookmarks()).containsExactly(
      BookmarkRowData.HighlightsHeader(isInUse = false),
      BookmarkRowData.Highlights(emptyMap()),
      BookmarkRowData.SavedAyahsHeader(isInUse = true),
      BookmarkRowData.CollectionItem(favorites, 0),
      BookmarkRowData.CollectionItem(tag, 0)
    ).inOrder()
    assertThat(presenter.rows(data, listOf(collectionRow(tag))))
      .contains(BookmarkRowData.SavedAyahsHeader(isInUse = false))
  }

  @Test
  fun `collections the app made do not put saved ayahs in use`() = runTest {
    fakeBookmarksDao.setTags(listOf(OLD_PAGE_BOOKMARKS, Tag("green", "Green", isReadOnly = true)))
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(OLD_PAGE_BOOKMARKS.id))

    assertThat(rows(makeBookmarkPresenter())).containsAtLeast(
      BookmarkRowData.SavedAyahsHeader(isInUse = false),
      BookmarkRowData.CollectionItem(OLD_PAGE_BOOKMARKS, 1)
    ).inOrder()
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
    fakeBookmarksDao.replaceAyahBookmarkCollections(SuraAyah(1, 4), setOf("fake-default"))
    val presenter = makeBookmarkPresenter()
    presenter.bind(view)
    try {
      val original = updates.receive()
      assertThat(original).contains(BookmarkRowData.AllSavedAyahs(4))
      presenter.deleteAfterSomeTime(TAGS.map(::collectionRow))
      val preview = updates.receive()
      assertThat(preview).contains(BookmarkRowData.AllSavedAyahs(3))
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
      ReadingBookmarkTracker(readingBookmarksDao, appCoroutineScope),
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

  private suspend fun awaitRows(condition: (List<BookmarkRowData>) -> Boolean) {
    while (!condition(updates.receive())) Unit
  }

  // removals run on the app's own scope, outside the test's clock
  private suspend fun awaitStored(vararg expected: ReadingBookmark) {
    withContext(Dispatchers.Default) {
      withTimeoutOrNull(5_000) {
        while (fakeReadingBookmarksDao.placed().toSet() != expected.toSet()) delay(10)
      }
    }
    assertThat(fakeReadingBookmarksDao.placed()).containsExactlyElementsIn(expected)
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
    // what the fake stores for every change
    private val FAKE_TIME = Instant.fromEpochSeconds(1)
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
    private val HIGHLIGHT_COUNTS =
      BookmarkRowData.Highlights(mapOf(HighlightColor.BLUE to 2, HighlightColor.GREEN to 1))
  }
}
