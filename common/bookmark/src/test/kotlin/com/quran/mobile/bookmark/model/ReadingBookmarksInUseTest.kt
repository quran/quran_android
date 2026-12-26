package com.quran.mobile.bookmark.model

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarkType.ORANGE
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.data.source.MushafType
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ReadingBookmarksInUseTest {
  private val store = FakeReadingBookmarkSlotStore()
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
    inUse = ReadingBookmarksInUse(dao, store)
    inUse.bookmarks.launchIn(scope)
  }

  @After
  fun tearDown() = scope.cancel()

  @Test
  fun `only the first bookmark is there from the start, and nothing is stored for it`() = runBlocking {
    assertThat(shown()).containsExactly(ORANGE to null)
    assertThat(dao.readingBookmarks()).isEmpty()
    assertThat(store.slots).isEmpty()
  }

  @Test
  fun `added bookmarks and their names stay on the device until they are placed`() = runBlocking {
    inUse.add("Memorization")
    inUse.add(null)
    inUse.add("One too many")

    assertThat(shown()).containsExactly(TEAL to "Memorization", ORANGE to null, RED to null).inOrder()
    assertThat(dao.readingBookmarks()).isEmpty()

    inUse.rename(TEAL, "Hifz")
    assertThat(shown()).contains(TEAL to "Hifz")
    assertThat(dao.readingBookmarks()).isEmpty()

    inUse.place(TEAL, ReadingBookmarkTarget.Page(42))
    val stored = dao.readingBookmarks().single() as PageReadingBookmark
    assertThat(stored.page).isEqualTo(42)
    assertThat(stored.name).isEqualTo("Hifz")
  }

  @Test
  fun `a bookmark placed by sync replaces a first one that was never used`() = runBlocking {
    dao.setPageReadingBookmark(TEAL, 300)

    awaitShown(TEAL to null)
  }

  @Test
  fun `a bookmark placed by sync joins a first one that is in use`() = runBlocking {
    inUse.place(ORANGE, ReadingBookmarkTarget.Page(5))
    dao.setPageReadingBookmark(TEAL, 300)

    awaitShown(TEAL to null, ORANGE to null)
  }

  @Test
  fun `a synced bookmark keeps its own name over one that was waiting here`() = runBlocking {
    inUse.add("Memorization")
    dao.renameReadingBookmark(TEAL, "Khatmah")
    dao.setPageReadingBookmark(TEAL, 300)
    awaitWaiting(TEAL to null, ORANGE to null)

    dao.clearReadingBookmark(TEAL)
    assertThat(shown()).containsExactly(TEAL to "Khatmah", ORANGE to null).inOrder()
  }

  @Test
  fun `a cleared bookmark stays with its name, a removed one goes with it`() = runBlocking {
    inUse.add("Memorization")
    inUse.place(TEAL, ReadingBookmarkTarget.Ayah(SuraAyah(2, 255)))
    awaitWaiting(TEAL to null, ORANGE to null)

    inUse.clear(TEAL)
    assertThat(shown()).containsExactly(TEAL to "Memorization", ORANGE to null).inOrder()

    inUse.remove(setOf(TEAL))
    assertThat(shown()).containsExactly(ORANGE to null)
    assertThat(dao.readingBookmarks().single().name).isNull()

    inUse.add(null)
    assertThat(shown()).containsExactly(TEAL to null, ORANGE to null).inOrder()
  }

  @Test
  fun `the last bookmark is only cleared`() = runBlocking {
    inUse.place(ORANGE, ReadingBookmarkTarget.Page(5))
    inUse.rename(ORANGE, "Khatmah")
    awaitWaiting(ORANGE to null)

    inUse.remove(setOf(ORANGE))

    assertThat(shown()).containsExactly(ORANGE to "Khatmah")
    assertThat(inUse.current().single()).isInstanceOf(EmptyReadingBookmark::class.java)
  }

  @Test
  fun `a new bookmark is offered first until it is placed`() = runBlocking {
    inUse.add(null)
    assertThat(inUse.justAdded.value).isEqualTo(TEAL)

    inUse.place(TEAL, ReadingBookmarkTarget.Page(5))
    withTimeout(TIMEOUT) { inUse.justAdded.first { it == null } }
    Unit
  }

  @Test
  fun `bookmarks in use are remembered`() = runBlocking {
    inUse.add("Memorization")
    inUse.place(ORANGE, ReadingBookmarkTarget.Page(5))
    awaitWaiting(TEAL to "Memorization", ORANGE to null)
    dao.clearReadingBookmark(ORANGE)

    val restarted = ReadingBookmarksInUse(dao, store)
    assertThat(restarted.current().map { it.slot to it.name })
      .containsExactly(TEAL to "Memorization", ORANGE to null).inOrder()
  }

  @Test
  fun `removing bookmarks that were never placed stores nothing`() = runBlocking {
    inUse.add(null)
    inUse.remove(setOf(TEAL, ORANGE))
    assertThat(dao.readingBookmarks()).isEmpty()

    inUse.add("Memorization")
    inUse.remove(setOf(TEAL, ORANGE))
    assertThat(dao.readingBookmarks()).isEmpty()
    assertThat(shown()).hasSize(1)
  }

  @Test
  fun `a name is never stored without a place`() = runBlocking {
    val failing = object : ReadingBookmarksDao by dao {
      override suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int) = false
    }
    val inUse = ReadingBookmarksInUse(failing, store)
    inUse.add("Memorization")
    inUse.place(TEAL, ReadingBookmarkTarget.Page(42))

    assertThat(dao.readingBookmarks()).isEmpty()
    assertThat(inUse.current().map { it.slot to it.name }).contains(TEAL to "Memorization")
  }

  @Test
  fun `restoring puts back places and names, but not over a newer place`() = runBlocking {
    inUse.add("Memorization")
    inUse.place(TEAL, ReadingBookmarkTarget.Ayah(SuraAyah(2, 255)))
    inUse.add("Later")
    val before = shown()

    val removed = inUse.remove(setOf(TEAL, RED))
    assertThat(shown()).containsExactly(ORANGE to null)
    inUse.restore(removed)
    assertThat(shown()).isEqualTo(before)
    assertThat((dao.readingBookmarks().single { it.slot == TEAL } as AyahReadingBookmark).ayah).isEqualTo(255)

    val removedAgain = inUse.remove(setOf(TEAL))
    dao.setPageReadingBookmark(TEAL, 300)
    inUse.restore(removedAgain)
    assertThat((dao.readingBookmarks().single { it.slot == TEAL } as PageReadingBookmark).page).isEqualTo(300)
  }

  @Test
  fun `signing out forgets the list and the names on it`() = runBlocking {
    inUse.add("Memorization")
    inUse.place(ORANGE, ReadingBookmarkTarget.Page(5))
    dao.clearReadingBookmark(ORANGE)

    inUse.reset()

    assertThat(shown()).containsExactly(ORANGE to null)
    assertThat(store.slots).isEmpty()
    assertThat(inUse.justAdded.value).isNull()
  }

  private suspend fun shown() = inUse.current().map { it.slot to it.name }

  private suspend fun awaitShown(vararg expected: Pair<ReadingBookmarkType, String?>) {
    val bookmarks: List<ReadingBookmark> = withTimeout(TIMEOUT) {
      inUse.bookmarks.first { list -> list.map { it.slot to it.name } == expected.toList() }
    }
    assertThat(bookmarks).hasSize(expected.size)
  }

  private suspend fun awaitWaiting(vararg expected: Pair<ReadingBookmarkType, String?>) {
    withTimeout(TIMEOUT) { while (store.slots != expected.toMap()) kotlinx.coroutines.delay(10) }
  }

  private companion object {
    const val TIMEOUT = 5_000L
  }
}
