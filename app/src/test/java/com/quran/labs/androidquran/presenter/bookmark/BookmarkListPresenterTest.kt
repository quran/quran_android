package com.quran.labs.androidquran.presenter.bookmark

import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
import com.quran.labs.androidquran.dao.bookmark.BookmarkListMode
import com.quran.labs.androidquran.dao.bookmark.BookmarkListRowData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

class BookmarkListPresenterTest {
  private val bookmarksDao = FakeBookmarksDao()
  private val presenter = BookmarkListPresenter(
    bookmarksDao,
    FakeHighlightsDao(),
    { throw IllegalStateException("ArabicDatabaseUtils not wired up in test") },
    AppCoroutineScope()
  )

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
