package com.quran.mobile.bookmark.model

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.Page
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.data.source.MushafType
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.model.ReadingBookmarkSession
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the app remembers. mobile-core tests the rules themselves. */
@RunWith(RobolectricTestRunner::class)
class ReadingBookmarkTrackerTest {
  private val scope = AppCoroutineScope()
  private lateinit var dao: ReadingBookmarksDaoImpl
  private lateinit var tracker: ReadingBookmarkTracker

  @Before
  fun setup() {
    val context = RuntimeEnvironment.getApplication().applicationContext as Context
    context.deleteDatabase("user_data.db")
    dao = ReadingBookmarksDaoImpl(
      ReadingBookmarkPageMapper(
        FakeSettings(),
        mapOf("madani" to TestPageProvider(MushafType.MADANI_1405, MadaniDataSource())),
        fallbackPageType = "madani"
      ),
      ReadingBookmarksRepositoryImpl(MobileSyncDatabase(context).database.synced),
      FakeMobileSyncTimestampProvider()
    )
    tracker = ReadingBookmarkTracker(dao, scope)
  }

  @After
  fun tearDown() = scope.cancel()

  @Test
  fun `the guess is measured from where the Quran opened`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    tracker.onOpen(Page(103)).join()
    assertThat(suggestedOn(199)).isEqualTo(TEAL)

    // where the Quran opened
    dao.setPageReadingBookmark(RED, 103)
    assertThat(suggestedOn(199)).isEqualTo(RED)

    tracker.onOpen(Page(103), TEAL).join()
    assertThat(suggestedOn(199)).isEqualTo(TEAL)
  }

  @Test
  fun `one that was just cleared stays on offer until the Quran opens again`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    tracker.onOpen(Page(100), TEAL).join()

    tracker.clear(TEAL)
    assertThat(suggestedOn(100)).isEqualTo(TEAL)

    tracker.onOpen(Page(100)).join()
    assertThat(suggestedOn(100)).isEqualTo(RED)
  }

  @Test
  fun `undo goes back to the session before, unless the Quran opened again`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    tracker.onOpen(Page(100), TEAL).join()
    val before = tracker.session.value
    tracker.place(RED, ReadingBookmarkTarget.Page(100))

    tracker.undo(before)
    assertThat(tracker.session.value).isEqualTo(before)

    tracker.onOpen(Page(300)).join()
    val reopened = tracker.session.value
    tracker.undo(before)
    assertThat(tracker.session.value).isEqualTo(reopened)
  }

  @Test
  fun `signing out forgets the session`() = runBlocking<Unit> {
    tracker.onOpen(Page(100), TEAL).join()

    tracker.reset()

    assertThat(tracker.session.value).isEqualTo(ReadingBookmarkSession())
  }

  private suspend fun suggestedOn(page: Int) =
    dao.readingBookmarks().suggested(ReadingBookmarkTarget.Page(page), tracker.session.value).slot
}
