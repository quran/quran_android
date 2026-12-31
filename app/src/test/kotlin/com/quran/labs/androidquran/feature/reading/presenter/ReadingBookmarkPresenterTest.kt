package com.quran.labs.androidquran.feature.reading.presenter

import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.test.FakeReadingBookmarksDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ReadingBookmarkPresenterTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var quranSettings: QuranSettings
  private lateinit var appCoroutineScope: AppCoroutineScope

  @Before
  fun setup() {
    Dispatchers.setMain(testDispatcher)
    QuranSettings.setInstance(null)
    quranSettings = QuranSettings.getInstance(ApplicationProvider.getApplicationContext())
    appCoroutineScope = AppCoroutineScope()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    QuranSettings.setInstance(null)
  }

  private fun presenter(readingBookmarksDao: FakeReadingBookmarksDao) =
    ReadingBookmarkPresenter(
      readingBookmarksDao,
      ReadingBookmarkTracker(readingBookmarksDao, appCoroutineScope),
      quranSettings,
      appCoroutineScope
    )

  private fun pageBookmark(page: Int, slot: ReadingBookmarkType = ReadingBookmarkType.ORANGE) =
    PageReadingBookmark(slot, page, Instant.fromEpochSeconds(1))

  private fun ayahBookmark(
    sura: Int,
    ayah: Int,
    slot: ReadingBookmarkType = ReadingBookmarkType.ORANGE
  ) = AyahReadingBookmark(slot, sura, ayah, Instant.fromEpochSeconds(1))

  private fun named(slot: ReadingBookmarkType, name: String = "Name") =
    EmptyReadingBookmark(slot, Instant.fromEpochSeconds(1), name)

  // writes run on appCoroutineScope, which is backed by the real Dispatchers.IO rather than the
  // test's virtual-time dispatcher, so it isn't advanced by testDispatcher.scheduler - give it a
  // moment to actually complete instead
  private fun waitForRealDispatch() = runBlocking { delay(100) }

  @Test
  fun `placing a pin on a page writes it immediately`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10, ReadingBookmarkType.TEAL))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed())
      .containsExactly(pageBookmark(42, ReadingBookmarkType.TEAL))
  }

  @Test
  fun `placing a pin on an ayah writes an ayah bookmark`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(
      ReadingBookmarkType.RED,
      ReadingBookmarkTarget.Ayah(SuraAyah(4, 6))
    )
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed())
      .containsExactly(ayahBookmark(4, 6, ReadingBookmarkType.RED))
  }

  @Test
  fun `placing a pin where it already sits changes nothing and says nothing`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(42, ReadingBookmarkType.ORANGE))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    assertThat(screen.changes).isEmpty()
    assertThat(readingBookmarksDao.placed())
      .containsExactly(pageBookmark(42, ReadingBookmarkType.ORANGE))
  }

  @Test
  fun `the toast names the pin and where it moved from`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10, ReadingBookmarkType.TEAL))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))

    val change = screen.changes.single()
    assertThat(change).isInstanceOf(ReadingBookmarkChange.Placed::class.java)
    assertThat(change.slot).isEqualTo(ReadingBookmarkType.TEAL)
    assertThat(change.previous).isEqualTo(pageBookmark(10, ReadingBookmarkType.TEAL))
    assertThat((change as ReadingBookmarkChange.Placed).target)
      .isEqualTo(ReadingBookmarkTarget.Page(42))
  }

  @Test
  fun `the first placement and the first move each get a tip, later moves do not`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(43))
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(44))

    assertThat(screen.tips)
      .containsExactly(ReadingBookmarkTip.FirstPlacement, ReadingBookmarkTip.FirstMove, null)
      .inOrder()
  }

  @Test
  fun `the only bookmark shows a message from the toolbar just when it moves`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42), isFromToolbar = true)
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()
    assertThat(screen.changes).isEmpty()

    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(43), isFromToolbar = true)
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE, isFromToolbar = true)
    waitForRealDispatch()

    assertThat(screen.changes.single().previous).isEqualTo(pageBookmark(42))
    assertThat(screen.tips).containsExactly(ReadingBookmarkTip.FirstMove)
    assertThat(readingBookmarksDao.placed()).isEmpty()
  }

  @Test
  fun `clearing a pin removes it and offers to put it back`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(42, ReadingBookmarkType.ORANGE))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE)
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed()).isEmpty()
    assertThat(screen.changes.single())
      .isEqualTo(
        ReadingBookmarkChange.Cleared(
          slot = ReadingBookmarkType.ORANGE,
          name = null,
          previous = pageBookmark(42, ReadingBookmarkType.ORANGE)
        )
      )
  }

  @Test
  fun `clearing a pin that isn't placed does nothing`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE)
    waitForRealDispatch()

    assertThat(screen.changes).isEmpty()
  }

  @Test
  fun `undo puts the pin back where it was`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10, ReadingBookmarkType.TEAL))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    screen.undoActions.last().invoke()
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed())
      .containsExactly(pageBookmark(10, ReadingBookmarkType.TEAL))
    assertThat(screen.dismissCount).isEqualTo(1)
  }

  @Test
  fun `undo of a first placement takes the pin back off`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    screen.undoActions.last().invoke()
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed()).isEmpty()
  }

  @Test
  fun `undo of a clear puts the pin back`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(ayahBookmark(4, 6, ReadingBookmarkType.ORANGE))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE)
    waitForRealDispatch()

    screen.undoActions.last().invoke()
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed())
      .containsExactly(ayahBookmark(4, 6, ReadingBookmarkType.ORANGE))
  }

  @Test
  fun `undo refuses to clobber a change that landed after ours`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10, ReadingBookmarkType.ORANGE))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    // something else (the ayah sheet, a synced change from another device) moves the same pin
    // while the toast is still up
    val newerBookmark = ayahBookmark(2, 255, ReadingBookmarkType.ORANGE)
    readingBookmarksDao.setReadingBookmark(newerBookmark)

    screen.undoActions.last().invoke()
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed()).containsExactly(newerBookmark)
  }

  @Test
  fun `a pin moved right after the screen returns can still be put back`() = runTest {
    val original = pageBookmark(10)
    val readingBookmarksDao = FakeReadingBookmarksDao(original)
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.unbind(screen)
    // the bookmarks haven't loaded again yet
    presenter.bind(screen)
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))

    assertThat(screen.changes.single().previous).isEqualTo(original)
  }

  @Test
  fun `undo leaves a pin that was since moved to the other page on screen`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(
      ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(41, otherPage = 42)
    )
    waitForRealDispatch()
    val newerBookmark = pageBookmark(42)
    readingBookmarksDao.setReadingBookmark(newerBookmark)

    screen.undoActions.last().invoke()
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed()).containsExactly(newerBookmark)
  }

  @Test
  fun `moving a second pin leaves the first one alone`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao()
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.RED, ReadingBookmarkTarget.Page(43))
    waitForRealDispatch()

    assertThat(readingBookmarksDao.placed()).containsExactly(
      pageBookmark(42, ReadingBookmarkType.TEAL),
      pageBookmark(43, ReadingBookmarkType.RED)
    )
  }

  @Test
  fun `the toast carries the pin's custom name when it has one`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(
      pageBookmark(10, ReadingBookmarkType.TEAL).copy(name = "Tafsir study")
    )
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))

    assertThat(screen.changes.single().name).isEqualTo("Tafsir study")
  }

  @Test
  fun `a pin named while unplaced still reports its name when first placed`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(
      named(ReadingBookmarkType.RED, "Memorizing")
    )
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.RED, ReadingBookmarkTarget.Page(42))

    val change = screen.changes.single()
    assertThat(change.name).isEqualTo("Memorizing")
    // the pin had nowhere to move from, so the toast has no "moved from" line to show
    assertThat(change.previous).isNull()
  }

  @Test
  fun `the toolbar names the bookmark when there are several, without explaining the first placement`() = runTest {
    val screen = RecordingScreen()
    val presenter =
      presenter(FakeReadingBookmarksDao(named(ReadingBookmarkType.TEAL), named(ReadingBookmarkType.ORANGE)))

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42), isFromToolbar = true)

    assertThat(screen.changes.single().slot).isEqualTo(ReadingBookmarkType.TEAL)
    assertThat(screen.tips).containsExactly(null)
    assertThat(screen.isOnlyOne).containsExactly(false)
  }

  @Test
  fun `the first placement is not explained after the first move was`() = runTest {
    val screen = RecordingScreen()
    val presenter = presenter(FakeReadingBookmarksDao(pageBookmark(10), named(ReadingBookmarkType.TEAL)))

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    presenter.placeReadingBookmark(ReadingBookmarkType.TEAL, ReadingBookmarkTarget.Page(42))

    assertThat(screen.tips).containsExactly(ReadingBookmarkTip.FirstMove, null).inOrder()
  }

  @Test
  fun `undo still works after tapping the toolbar button again`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(5))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)
    fun settle() {
      waitForRealDispatch()
      testDispatcher.scheduler.advanceUntilIdle()
    }

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(100), isFromToolbar = true)
    settle()
    presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE, isFromToolbar = true)
    settle()
    assertThat(screen.dismissCount).isEqualTo(0)

    screen.undoActions.single().invoke()
    settle()
    assertThat(readingBookmarksDao.placed()).containsExactly(pageBookmark(5))
  }

  @Test
  fun `an undo that no longer applies goes away with a silent placement`() = runTest {
    val screen = RecordingScreen()
    val presenter = presenter(FakeReadingBookmarksDao(pageBookmark(5)))
    fun tap(page: Int) {
      val isHere = (presenter.readingBookmarkFor(ReadingBookmarkType.ORANGE) as? PageReadingBookmark)?.page == page
      if (isHere) {
        presenter.clearReadingBookmark(ReadingBookmarkType.ORANGE, isFromToolbar = true)
      } else {
        presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(page), isFromToolbar = true)
      }
      waitForRealDispatch()
      testDispatcher.scheduler.advanceUntilIdle()
    }

    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    tap(100)
    tap(100)
    tap(100)
    assertThat(screen.dismissCount).isEqualTo(0)

    tap(100)
    tap(101)
    assertThat(screen.dismissCount).isEqualTo(1)
  }

  @Test
  fun `clearing the second of two bookmarks can still be undone`() = runTest {
    val readingBookmarksDao =
      FakeReadingBookmarksDao(pageBookmark(100, ReadingBookmarkType.TEAL), pageBookmark(101, ReadingBookmarkType.RED))
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)
    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()

    for (slot in listOf(ReadingBookmarkType.TEAL, ReadingBookmarkType.RED)) {
      presenter.clearReadingBookmark(slot, isFromToolbar = true)
      waitForRealDispatch()
      testDispatcher.scheduler.advanceUntilIdle()
    }

    assertThat(screen.changes.map { it.slot })
      .containsExactly(ReadingBookmarkType.TEAL, ReadingBookmarkType.RED).inOrder()
  }

  @Test
  fun `a new one is placed under its name, and undo removes both`() = runTest {
    val existing = pageBookmark(10, ReadingBookmarkType.TEAL)
    val readingBookmarksDao = FakeReadingBookmarksDao(existing)
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)
    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()

    presenter.addReadingBookmark(
      ReadingBookmarkType.RED, "Tafsir", ReadingBookmarkTarget.Page(42, otherPage = 43)
    )
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()

    val added = pageBookmark(42, ReadingBookmarkType.RED).copy(name = "Tafsir")
    assertThat(readingBookmarksDao.placed()).containsExactly(existing, added)
    val change = screen.changes.single() as ReadingBookmarkChange.Placed
    assertThat(change.name).isEqualTo("Tafsir")
    assertThat(change.target).isEqualTo(ReadingBookmarkTarget.Page(42))
    assertThat(screen.tips).containsExactly(null)
    assertThat(screen.isOnlyOne).containsExactly(false)

    screen.undoActions.single().invoke()
    waitForRealDispatch()
    assertThat(readingBookmarksDao.readingBookmarks().enabled).containsExactly(existing)
  }

  @Test
  fun `a new one takes another color if its own was just taken`() = runTest {
    val teal = pageBookmark(10, ReadingBookmarkType.TEAL)
    val red = pageBookmark(20, ReadingBookmarkType.RED)
    val readingBookmarksDao = FakeReadingBookmarksDao(teal, red)
    val screen = RecordingScreen()
    val presenter = presenter(readingBookmarksDao)
    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()

    presenter.addReadingBookmark(ReadingBookmarkType.RED, "Tafsir", ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()
    testDispatcher.scheduler.advanceUntilIdle()

    assertThat(readingBookmarksDao.placed())
      .containsExactly(teal, red, pageBookmark(42, ReadingBookmarkType.ORANGE).copy(name = "Tafsir"))
    assertThat(screen.changes.single().slot).isEqualTo(ReadingBookmarkType.ORANGE)
  }

  @Test
  fun `the next page offers to move the new one`() = runTest {
    val readingBookmarksDao = FakeReadingBookmarksDao(pageBookmark(10, ReadingBookmarkType.TEAL))
    val tracker = ReadingBookmarkTracker(readingBookmarksDao, appCoroutineScope)
    val presenter = ReadingBookmarkPresenter(readingBookmarksDao, tracker, quranSettings, appCoroutineScope)

    presenter.addReadingBookmark(ReadingBookmarkType.RED, "Tafsir", ReadingBookmarkTarget.Page(42))
    waitForRealDispatch()

    val suggested = tracker.current().suggested(ReadingBookmarkTarget.Page(43), tracker.session.value)
    assertThat(suggested.slot).isEqualTo(ReadingBookmarkType.RED)
  }

  @Test
  fun `leaving the reader takes the message away`() = runTest {
    val screen = RecordingScreen()
    val presenter = presenter(FakeReadingBookmarksDao(pageBookmark(10)))
    presenter.bind(screen)
    testDispatcher.scheduler.advanceUntilIdle()
    presenter.placeReadingBookmark(ReadingBookmarkType.ORANGE, ReadingBookmarkTarget.Page(42))
    assertThat(screen.dismissCount).isEqualTo(0)

    presenter.unbind(screen)

    assertThat(screen.dismissCount).isEqualTo(1)
  }

  @Test
  fun `the list opens on the bound screen only`() {
    val screen = RecordingScreen()
    val presenter = presenter(FakeReadingBookmarksDao())
    val target = ReadingBookmarkTarget.Page(77)

    presenter.showReadingBookmarks(target)
    presenter.bind(screen)
    presenter.showReadingBookmarks(target)
    presenter.unbind(screen)
    presenter.showReadingBookmarks(target)

    assertThat(screen.sheets).containsExactly(target)
  }

  private class RecordingScreen : ReadingBookmarkPresenter.Screen {
    val changes = mutableListOf<ReadingBookmarkChange>()
    val tips = mutableListOf<ReadingBookmarkTip?>()
    val isOnlyOne = mutableListOf<Boolean>()
    val undoActions = mutableListOf<() -> Unit>()
    val dismissActions = mutableListOf<() -> Unit>()
    val sheets = mutableListOf<ReadingBookmarkTarget>()
    var dismissCount = 0

    override fun showReadingBookmarkChangedToast(
      change: ReadingBookmarkChange,
      tip: ReadingBookmarkTip?,
      isOnlyOne: Boolean,
      onUndo: () -> Unit,
      onDismiss: () -> Unit
    ) {
      changes += change
      tips += tip
      this.isOnlyOne += isOnlyOne
      undoActions += onUndo
      dismissActions += onDismiss
    }

    override fun dismissReadingBookmarkChangedToast() {
      dismissCount++
    }

    override fun showReadingBookmarkSheet(target: ReadingBookmarkTarget) {
      sheets += target
    }
  }
}
