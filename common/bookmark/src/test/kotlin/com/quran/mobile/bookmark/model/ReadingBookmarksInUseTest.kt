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
  fun `the guess is measured from where the Quran opened`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(103)).join()
    assertThat(suggestedOn(199)).isEqualTo(TEAL)

    // where the Quran opened
    dao.setPageReadingBookmark(RED, 103)
    assertThat(suggestedOn(199)).isEqualTo(RED)

    inUse.onOpen(Page(103), TEAL).join()
    assertThat(suggestedOn(199)).isEqualTo(TEAL)
  }

  @Test
  fun `one that was just cleared stays on offer until the Quran opens again`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(100), TEAL).join()

    inUse.clear(TEAL)
    assertThat(suggestedOn(100)).isEqualTo(TEAL)

    inUse.onOpen(Page(100)).join()
    assertThat(suggestedOn(100)).isEqualTo(RED)
  }

  @Test
  fun `a new one is offered until it is placed`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    assertThat(inUse.add(RED, "Memorization")).isTrue()

    inUse.onOpen(Page(101)).join()
    assertThat(suggestedOn(101)).isEqualTo(RED)

    inUse.place(RED, ReadingBookmarkTarget.Page(5))
    inUse.onOpen(Page(101)).join()
    assertThat(suggestedOn(101)).isEqualTo(TEAL)
    assertThat(shown()).containsExactly(TEAL to null, RED to "Memorization").inOrder()
  }

  @Test
  fun `one that was deleted is not offered anymore`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    dao.setPageReadingBookmark(RED, 200)
    inUse.onOpen(Page(200), RED).join()

    inUse.delete(setOf(RED))

    assertThat(suggestedOn(200)).isEqualTo(TEAL)
  }

  @Test
  fun `a color that another device just took is refused`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 300)

    assertThat(inUse.add(TEAL, "Memorization")).isFalse()

    assertThat(inUse.session.value.justAdded).isNull()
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
  fun `undo goes back to the session before, unless the Quran opened again`() = runBlocking<Unit> {
    dao.setPageReadingBookmark(TEAL, 100)
    inUse.onOpen(Page(100), TEAL).join()
    val before = inUse.session.value
    inUse.place(RED, ReadingBookmarkTarget.Page(100))

    inUse.undo(before)
    assertThat(inUse.session.value).isEqualTo(before)

    inUse.onOpen(Page(300)).join()
    val reopened = inUse.session.value
    inUse.undo(before)
    assertThat(inUse.session.value).isEqualTo(reopened)
  }

  @Test
  fun `signing out forgets the session`() = runBlocking<Unit> {
    inUse.add(ORANGE, "Later")
    inUse.onOpen(Page(100), TEAL).join()

    inUse.reset()

    assertThat(inUse.session.value).isEqualTo(ReadingBookmarkSession())
  }

  private suspend fun suggestedOn(page: Int) =
    dao.readingBookmarks().suggested(ReadingBookmarkTarget.Page(page), inUse.session.value).slot

  private suspend fun shown() = dao.readingBookmarks().enabled.map { it.slot to it.name }

  private suspend fun bookmark(slot: ReadingBookmarkType) = dao.readingBookmarks().all.single { it.slot == slot }
}
