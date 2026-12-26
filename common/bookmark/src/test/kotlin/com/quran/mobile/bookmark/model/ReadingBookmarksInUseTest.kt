package com.quran.mobile.bookmark.model

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarkType.ORANGE
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.data.source.MushafType
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

/** What the app remembers. mobile-core tests the rules themselves. */
@RunWith(RobolectricTestRunner::class)
class ReadingBookmarksInUseTest {
  private val scope = AppCoroutineScope()
  private lateinit var dao: ReadingBookmarksDaoImpl
  private lateinit var inUse: ReadingBookmarksInUse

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
    inUse = ReadingBookmarksInUse(dao, scope)
  }

  @After
  fun tearDown() = scope.cancel()

  @Test
  fun `the first suggestion after the Quran opens is kept`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(103))
    awaitLastUsed(TEAL)

    // closer to the place the Quran opened at
    dao.setPageReadingBookmark(RED, 102)
    settle()
    assertThat(inUse.memory.value.lastUsed).isEqualTo(TEAL)

    inUse.onOpen(Page(103), RED)
    assertThat(inUse.memory.value.lastUsed).isEqualTo(RED)
  }

  @Test
  fun `one that was just cleared stays on offer until the reader closes`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(100), TEAL)

    inUse.clear(TEAL)
    settle()
    assertThat(inUse.memory.value.lastUsed).isEqualTo(TEAL)

    inUse.onOpen(Page(100))
    awaitLastUsed(RED)
  }

  @Test
  fun `one that another device cleared is not offered anymore`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 95)
    inUse.onOpen(Page(100), TEAL)
    settle()

    dao.clearReadingBookmark(TEAL)

    awaitLastUsed(RED)
  }

  @Test
  fun `a new one is offered when the Quran opens, until it is placed`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    assertThat(inUse.add(RED, "Memorization")).isTrue()

    inUse.onOpen(Page(100))
    settle()
    assertThat(inUse.memory.value.lastUsed).isEqualTo(RED)

    inUse.place(RED, ReadingBookmarkTarget.Page(5))
    withTimeout(TIMEOUT) { inUse.memory.first { it.justAdded == null } }
    assertThat(shown()).containsExactly(TEAL to null, RED to "Memorization").inOrder()
  }

  @Test
  fun `a color that another device just took is refused`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 300)

    assertThat(inUse.add(TEAL, "Memorization")).isFalse()

    assertThat(inUse.memory.value.justAdded).isNull()
    assertThat(shown()).containsExactly(TEAL to null)
  }

  @Test
  fun `only a placed bookmark can lose its name`() = runBlocking<Unit> {
    inUse.add(TEAL, "Memorization")
    inUse.rename(TEAL, null)
    assertThat(shown()).containsExactly(TEAL to "Memorization")

    inUse.place(TEAL, ReadingBookmarkTarget.Page(5))
    inUse.rename(TEAL, null)
    assertThat(shown()).containsExactly(TEAL to null)
  }

  @Test
  fun `restoring puts back places and names, but not over a newer place`() = runBlocking<Unit> {
    inUse.add(TEAL, "Memorization")
    inUse.place(TEAL, ReadingBookmarkTarget.Ayah(SuraAyah(2, 255)))
    inUse.add(RED, "Later")
    inUse.place(ORANGE, ReadingBookmarkTarget.Page(42))
    val before = shown()

    val deleted = inUse.delete(setOf(TEAL, RED, ORANGE))
    assertThat(shown()).containsExactly(TEAL to null)
    inUse.restore(deleted)
    assertThat(shown()).isEqualTo(before)
    assertThat((bookmark(TEAL) as AyahReadingBookmark).ayah).isEqualTo(255)
    assertThat((bookmark(ORANGE) as PageReadingBookmark).page).isEqualTo(42)

    val deletedAgain = inUse.delete(setOf(TEAL, ORANGE))
    dao.setPageReadingBookmark(TEAL, 300)
    dao.setPageReadingBookmark(ORANGE, 301)
    inUse.restore(deletedAgain)
    assertThat((bookmark(TEAL) as PageReadingBookmark).page).isEqualTo(300)
    assertThat((bookmark(ORANGE) as PageReadingBookmark).page).isEqualTo(301)
  }

  @Test
  fun `undo and signing out change what is remembered`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(100), TEAL)
    val before = inUse.memory.value
    inUse.place(RED, ReadingBookmarkTarget.Page(100))
    assertThat(inUse.memory.value.lastUsed).isEqualTo(RED)

    inUse.undoLastUsed(before)
    assertThat(inUse.memory.value.lastUsed).isEqualTo(TEAL)

    inUse.add(ORANGE, "Later")
    inUse.reset()
    settle()
    assertThat(inUse.memory.value).isEqualTo(ReadingBookmarksInUse.Memory())
  }

  private suspend fun shown() = dao.readingBookmarks().enabled.map { it.slot to it.name }

  private suspend fun bookmark(slot: ReadingBookmarkType) = dao.readingBookmarks().all.single { it.slot == slot }

  private suspend fun awaitLastUsed(slot: ReadingBookmarkType?) {
    withTimeout(TIMEOUT) { inUse.memory.first { it.lastUsed == slot } }
  }

  // changes reach the memory on the app's own scope
  private suspend fun settle() = delay(200)

  private companion object {
    const val TIMEOUT = 5_000L
  }
}
