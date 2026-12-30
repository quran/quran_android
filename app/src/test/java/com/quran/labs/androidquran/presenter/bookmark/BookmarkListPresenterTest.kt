package com.quran.labs.androidquran.presenter.bookmark

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.dao.BookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.OldPageBookmarksCollection
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.dao.bookmark.AyahMark
import com.quran.labs.androidquran.dao.bookmark.BookmarkListMode
import com.quran.labs.androidquran.dao.bookmark.BookmarkListRowData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class BookmarkListPresenterTest {
  private val bookmarksDao = FakeBookmarksDao()
  private val highlightsDao = FakeHighlightsDao()
  private val appScope = AppCoroutineScope()
  private val presenter = BookmarkListPresenter(
    bookmarksDao,
    highlightsDao,
    { throw IllegalStateException("ArabicDatabaseUtils not wired up in test") },
    appScope
  )

  @Test
  fun `saved ayahs come from every collection, old page bookmarks included, but not from highlights`() = runTest {
    val old = Tag("old", OldPageBookmarksCollection.NAME)
    val study = Tag("study", "Study")
    bookmarksDao.setTags(listOf(old, study))
    bookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(old.id))
    bookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 6), setOf(old.id, study.id))
    highlightsDao.setHighlight(SuraAyah(2, 7), HighlightColor.BLUE)

    presenter.rows(BookmarkListMode.SavedAyahs, BookmarkSortOrder.SORT_LOCATION).test {
      val (page, row) = awaitItem().map { it as BookmarkListRowData.BookmarkItem }
      assertThat(page.bookmark.ayah).isEqualTo(1)
      assertThat(page.bookmark.tags).containsExactly(old.id)
      assertThat(row.bookmark.ayah).isEqualTo(6)
      assertThat(row.bookmark.tags).containsExactly(old.id, study.id)
      assertThat(row.mark).isEqualTo(AyahMark.Unhighlighted)

      highlightsDao.setHighlight(SuraAyah(2, 6), HighlightColor.GREEN)
      assertThat(awaitItem())
        .containsExactly(page, row.copy(mark = AyahMark.Highlighted(HighlightColor.GREEN))).inOrder()
    }
    val favorites = bookmarksDao.tags().single { it.isDefault }
    assertThat(presenter.collectionLabels().first())
      .containsExactly(favorites.id, favorites, old.id, old, study.id, study)
  }

  @Test
  fun `saved ayahs sort by location or bookmark date regardless of collection dates`() = runTest {
    bookmarksDao.setTags(listOf(Tag("study", "Study")))
    bookmarksDao.setBookmarks(
      listOf(
        Bookmark("favorite", 3, 8, 50, timestamp = 200),
        Bookmark("both", 2, 201, 31, timestamp = 100, tags = listOf("study")),
        Bookmark("page", null, null, 1, timestamp = 300, tags = listOf("study"))
      )
    )
    bookmarksDao.setAddedDate("both", "study", timestamp = 400)

    suspend fun rows(sortOrder: Int) =
      presenter.rows(BookmarkListMode.SavedAyahs, sortOrder).first().map { row ->
        val bookmark = (row as BookmarkListRowData.BookmarkItem).bookmark
        bookmark.id to bookmark.timestamp
      }

    assertThat(rows(BookmarkSortOrder.SORT_DATE_ADDED))
      .containsExactly("favorite" to 200L, "both" to 100L).inOrder()
    assertThat(rows(BookmarkSortOrder.SORT_LOCATION))
      .containsExactly("both" to 100L, "favorite" to 200L).inOrder()
  }

  @Test
  fun `pending saved ayah removal hides the row until undo`() = runTest {
    bookmarksDao.setBookmarks(listOf(Bookmark("favorite", 2, 201, 31)))

    presenter.rows(BookmarkListMode.SavedAyahs, BookmarkSortOrder.SORT_DATE_ADDED).test {
      val rows = awaitItem()
      presenter.removeAfterSomeTime(rows, 60_000)
      assertThat(awaitItem()).isEmpty()
      assertThat(bookmarksDao.currentBookmarks()).hasSize(1)

      presenter.cancelRemoval()
      assertThat(awaitItem()).isEqualTo(rows)
    }
  }

  @Test
  fun `deleting a saved ayah removes it from every collection and keeps its highlight`() = runTest {
    val ayah = SuraAyah(2, 201)
    bookmarksDao.setTags(listOf(Tag("study", "Study"), Tag("duas", "Duas")))
    bookmarksDao.setBookmarks(
      listOf(Bookmark("saved", 2, 201, 31, tags = listOf("study", "duas")))
    )
    highlightsDao.setHighlight(ayah, HighlightColor.GREEN)
    val rows = presenter.rows(BookmarkListMode.SavedAyahs, BookmarkSortOrder.SORT_LOCATION).first()

    presenter.removeAfterSomeTime(rows, 60_000)
    presenter.flushPendingRemovals()
    appScope.coroutineContext.job.children.toList().joinAll()

    assertThat(bookmarksDao.bookmarks()).isEmpty()
    assertThat(highlightsDao.highlights().single().suraAyah).isEqualTo(ayah)
  }

  @Test
  fun `an ayah deleted while an earlier delete is being saved is deleted too`() = runTest {
    val saving = CompletableDeferred<Unit>()
    val finishSaving = CompletableDeferred<Unit>()
    val slowDao = object : BookmarksDao by bookmarksDao {
      override suspend fun removeBookmarks(bookmarks: List<Bookmark>) {
        saving.complete(Unit)
        finishSaving.await()
        bookmarksDao.removeBookmarks(bookmarks)
      }
    }
    val presenter = BookmarkListPresenter(
      slowDao, highlightsDao, { error("No Arabic database") }, appScope
    )
    bookmarksDao.setBookmarks(listOf(Bookmark("first", 2, 201, 31), Bookmark("second", 3, 8, 50)))
    val rows = presenter.rows(BookmarkListMode.SavedAyahs, BookmarkSortOrder.SORT_LOCATION)
    val (first, second) = rows.first()

    presenter.removeAfterSomeTime(listOf(first), 0)
    saving.await()
    val firstSave = appScope.coroutineContext.job.children.toList()
    presenter.removeAfterSomeTime(listOf(second), 60_000)
    finishSaving.complete(Unit)
    firstSave.joinAll()
    assertThat(bookmarksDao.bookmarks().map { it.id }).containsExactly("second")
    assertThat(rows.first()).isEmpty()

    presenter.flushPendingRemovals()
    appScope.coroutineContext.job.children.toList().joinAll()
    assertThat(bookmarksDao.bookmarks()).isEmpty()
  }

  @Test
  fun `a color collection older apps created is read-only, so the screen offers no rename`() =
    runTest {
      // as sync writes it: not a system collection, but protected by the server
      bookmarksDao.setTags(listOf(Tag("green", "Green", isSystem = false, isReadOnly = true)))

      val collection = presenter.collection("green").first()

      assertThat(collection?.name).isEqualTo("Green")
      assertThat(collection?.isReadOnly).isTrue()
    }

  @Test
  fun `Favorites is read-only`() = runTest {
    val favorites = bookmarksDao.tags().single { it.isDefault }

    assertThat(presenter.collection(favorites.id).first()?.isReadOnly).isTrue()
  }

  @Test
  fun `a collection the user made can be renamed, and the screen sees the new name`() = runTest {
    bookmarksDao.setTags(listOf(Tag("study", "Study")))
    assertThat(presenter.collection("study").first()?.isReadOnly).isFalse()

    assertThat(bookmarksDao.updateTag(Tag("study", "Review"))).isTrue()

    assertThat(presenter.collection("study").first()?.name).isEqualTo("Review")
  }

  @Test
  fun `a collection dates and sorts its ayat by when they joined it`() = runTest {
    bookmarksDao.setTags(listOf(Tag("duas", "Duas")))
    bookmarksDao.setBookmarks(
      listOf(
        Bookmark("old", 2, 201, 31, timestamp = 100, tags = listOf("duas")),
        Bookmark("newer", 3, 8, 50, timestamp = 200, tags = listOf("duas")),
        Bookmark("elsewhere", 1, 1, 1, timestamp = 300)
      )
    )
    bookmarksDao.setAddedDate("old", "duas", timestamp = 400)

    suspend fun rows(sortOrder: Int) =
      presenter.rows(BookmarkListMode.Collection("duas"), sortOrder).first()
        .map { row -> (row as BookmarkListRowData.BookmarkItem).bookmark }
        .map { bookmark -> bookmark.id to bookmark.timestamp }

    assertThat(rows(BookmarkSortOrder.SORT_DATE_ADDED))
      .containsExactly("old" to 400L, "newer" to 200L).inOrder()
    bookmarksDao.setAddedDate("old", "duas", timestamp = 50)
    assertThat(rows(BookmarkSortOrder.SORT_LOCATION))
      .containsExactly("old" to 50L, "newer" to 200L).inOrder()
  }

  @Test
  fun `a change outside the collection leaves its rows alone`() = runBlocking {
    val ayah = Bookmark("ayah", 2, 201, 31, 100, listOf("duas"))
    bookmarksDao.setTags(listOf(Tag("duas", "Duas"), Tag("study", "Study")))
    bookmarksDao.setBookmarks(listOf(ayah))
    val updates = Channel<List<BookmarkListRowData>>(Channel.UNLIMITED)
    val rows = presenter.rows(
      BookmarkListMode.Collection("duas"), BookmarkSortOrder.SORT_DATE_ADDED
    )
    val job = launch { rows.collect { updates.send(it) } }
    updates.receive()

    bookmarksDao.setBookmarks(listOf(ayah, Bookmark("other", 3, 8, 50, 200, listOf("study"))))

    assertThat(withTimeoutOrNull(250.milliseconds) { updates.receive() }).isNull()
    job.cancel()
  }

  @Test
  fun `a deleted collection is gone`() = runTest {
    val study = Tag("study", "Study")
    bookmarksDao.setTags(listOf(study))

    bookmarksDao.removeTags(listOf(study))

    assertThat(presenter.collection("study").first()).isNull()
  }
}
