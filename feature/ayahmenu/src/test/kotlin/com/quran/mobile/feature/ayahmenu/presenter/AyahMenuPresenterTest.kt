package com.quran.mobile.feature.ayahmenu.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahBookmark
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.collection.ReadingCollection
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.test.FakeReadingBookmarksDao
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.feature.ayahmenu.AyahMenuAction
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import com.quran.reading.common.ReadingEventPresenter
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AyahMenuPresenterTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val first = SuraAyah(1, 1)
  private val second = SuraAyah(1, 2)
  private val position = SelectionIndicator.SelectedPointPosition(10f, 20f)
  private val firstSelection = AyahSelection.Ayah(first, position)
  private val secondSelection = AyahSelection.Ayah(second, position)
  private val rangeSelection = AyahSelection.AyahRange(first, second, position)
  private val quranInfo = QuranInfo(FakeQuranDataSource)
  private val selection = ReadingEventPresenter(quranInfo)
  private val highlights = FakeHighlightsDao()
  private val readingBookmarks = FakeReadingBookmarksDao()
  private val collections = FakeBookmarksDao()
  private val notes = FakeNotesDao()
  private val updater = FakeReadingBookmarkUpdater()
  private val recitation = FakeRecitationPresenter()
  private val appScope = AppCoroutineScope()
  private val tracker = ReadingBookmarkTracker(readingBookmarks, appScope)
  private val actions = mutableListOf<AyahMenuAction>()

  @After fun tearDown() {
    appScope.cancel()
  }

  @Test fun `only positioned selections show the menu`() = runTest {
    states(isSharingEnabled = false).test {
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
      selection.onAyahSelection(AyahSelection.Ayah(first, SelectionIndicator.None))
      runCurrent()
      expectNoEvents()

      selection.onAyahSelection(firstSelection)
      val visible = awaitVisible()
      assertThat(visible.start).isEqualTo(first)
      assertThat(visible.end).isEqualTo(first)
      assertThat(visible.position).isEqualTo(position)
      assertThat(visible.isSharingEnabled).isFalse()
      assertThat(visible.isRecitationEnabled).isFalse()

      selection.onAyahSelection(AyahSelection.Ayah(first, SelectionIndicator.None))
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
    }
  }

  @Test fun `recitation is offered only if it was on when the reader opened`() = runTest {
    selectFirst()
    states().test {
      awaitVisible()
      recitation.enabled.value = true
      runCurrent()
      expectNoEvents()
    }
    states().test {
      assertThat(awaitVisible().isRecitationEnabled).isTrue()
      recitation.enabled.value = false
      assertThat(awaitVisible().isRecitationEnabled).isFalse()
    }
  }

  @Test fun `the menu stays hidden while the translation panel is open`() = runTest {
    selection.onPanelOpened()
    selectFirst()

    states().test {
      runCurrent()
      assertThat(expectMostRecentItem()).isEqualTo(AyahMenuState.Hidden)
      selection.onPanelClosed()
      assertThat(awaitItem()).isInstanceOf(AyahMenuState.Visible::class.java)
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `delegated actions use the current selection and leave it open`() = runTest {
    recitation.enabled.value = true
    selectFirst()
    states().test {
      val sink = awaitVisible().eventSink
      selection.onAyahSelection(rangeSelection)
      sink(AyahMenuEvent.Play)
      sink(AyahMenuEvent.ShowTranslation)
      sink(AyahMenuEvent.ShowMutashabihat)
      sink(AyahMenuEvent.Copy)
      sink(AyahMenuEvent.ShareLink)
      sink(AyahMenuEvent.ShareText)
      sink(AyahMenuEvent.Recite)
      sink(AyahMenuEvent.AddNote)
      sink(AyahMenuEvent.ShowNotes)
      assertThat(selection.currentAyahSelection()).isEqualTo(rangeSelection)

      selection.onAyahSelection(secondSelection)
      sink(AyahMenuEvent.ShowOtherReadingBookmarks)
      sink(AyahMenuEvent.AddReadingBookmark)
      sink(AyahMenuEvent.ShowCollections)
      sink(AyahMenuEvent.AddNote)
      sink(AyahMenuEvent.ShowNotes)
      assertThat(selection.currentAyahSelection()).isEqualTo(secondSelection)

      selection.onAyahSelection(AyahSelection.None)
      sink(AyahMenuEvent.Copy)
      assertThat(actions).containsExactly(
        AyahMenuAction.Play(first, second),
        AyahMenuAction.ShowTranslation,
        AyahMenuAction.ShowMutashabihat,
        AyahMenuAction.Copy(first, second),
        AyahMenuAction.ShareLink(first, second),
        AyahMenuAction.ShareText(first, second),
        AyahMenuAction.Recite,
        AyahMenuAction.AddNote(first, second),
        AyahMenuAction.ShowNotes(first, second),
        AyahMenuAction.ShowReadingBookmarks(second),
        AyahMenuAction.AddReadingBookmark(second),
        AyahMenuAction.ShowCollections(second),
        AyahMenuAction.AddNote(second, second),
        AyahMenuAction.ShowNotes(second, second)
      ).inOrder()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `setting and clearing a highlight save it without closing the menu`() = runTest {
    selectFirst()
    states().test {
      val sink = awaitVisible().eventSink
      selection.onAyahSelection(secondSelection)
      sink(AyahMenuEvent.SetHighlight(HighlightColor.BLUE))

      highlights.highlights.first { it.isNotEmpty() }.single().let { highlight ->
        assertThat(highlight.suraAyah).isEqualTo(second)
        assertThat(highlight.color).isEqualTo(HighlightColor.BLUE)
      }
      assertThat(awaitHighlight(HighlightColor.BLUE).start).isEqualTo(second)

      sink(AyahMenuEvent.ClearHighlight)
      awaitHighlight(null)
      assertThat(highlights.highlights.value).isEmpty()
      assertThat(selection.currentAyahSelection()).isEqualTo(secondSelection)
      assertThat(actions).isEmpty()
    }
  }

  @Test fun `a range is highlighted together`() = runTest {
    highlights.highlights.value = listOf(Highlight(first, HighlightColor.BLUE, Instant.DISTANT_PAST))
    selection.onAyahSelection(rangeSelection)

    states().test {
      val mixed = awaitVisible()
      assertThat(mixed.highlight).isNull()
      assertThat(mixed.hasMixedHighlights).isTrue()

      mixed.eventSink(AyahMenuEvent.SetHighlight(HighlightColor.YELLOW))
      awaitHighlight(HighlightColor.YELLOW).eventSink(AyahMenuEvent.ClearHighlight)
      awaitHighlight(null)
      assertThat(highlights.highlights.value).isEmpty()
    }
  }

  @Test fun `a range of one ayah is a single ayah`() = runTest {
    selection.onAyahSelection(AyahSelection.AyahRange(first, first, position))

    states().test {
      val visible = awaitVisible()
      assertThat(visible.readingBookmarks).isNotNull()
      assertThat(visible.otherCollectionCount).isEqualTo(0)

      visible.eventSink(AyahMenuEvent.ShowCollections)
      assertThat(actions).containsExactly(AyahMenuAction.ShowCollections(first))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `a range omits single ayah data and ignores single ayah events`() = runTest {
    readingBookmarks.setReadingBookmarks(pin(first, ReadingBookmarkType.RED, 1))
    collections.collections.value = listOf(collection("default", first, isDefault = true))
    selection.onAyahSelection(rangeSelection)

    states().test {
      val visible = awaitVisible()
      assertThat(visible.start).isEqualTo(first)
      assertThat(visible.end).isEqualTo(second)
      assertThat(visible.readingBookmarks).isNull()
      assertThat(visible.otherCollectionCount).isNull()

      val sink = visible.eventSink
      sink(AyahMenuEvent.PlaceReadingBookmark)
      sink(AyahMenuEvent.ClearReadingBookmark)
      sink(AyahMenuEvent.ShowOtherReadingBookmarks)
      sink(AyahMenuEvent.AddToFavorites)
      sink(AyahMenuEvent.RemoveFromFavorites)
      sink(AyahMenuEvent.ShowCollections)
      assertThat(updater.placements).isEmpty()
      assertThat(updater.clears).isEmpty()
      assertThat(actions).isEmpty()
      assertThat(selection.currentAyahSelection()).isEqualTo(rangeSelection)
      runCurrent()
      expectNoEvents()
      assertThat(collections.writes).isEmpty()
    }
  }

  @Test fun `only the default collection makes an ayah a favorite, and the others are counted`() = runTest {
    val favorites = collection("default", first, isDefault = true)
    val study = collection("Study", first)
    val oldPages = collection("Old Page Bookmarks", first)
    collections.collections.value = emptyList()
    selectFirst()

    states().test {
      assertThat(awaitVisible().savedState()).isEqualTo(false to 0)
      val expected = listOf(
        listOf(favorites) to (true to 0),
        listOf(study) to (false to 1),
        listOf(favorites, study) to (true to 1),
        listOf(oldPages) to (false to 1),
        listOf(favorites, oldPages) to (true to 1),
        listOf(study, oldPages) to (false to 2)
      )
      for ((saved, state) in expected) {
        collections.collections.value = saved
        assertThat(awaitVisible().savedState()).isEqualTo(state)
      }
    }
  }

  @Test fun `bookmarking adds the current ayah to the default collection only and ends selection`() = runTest {
    collections.collections.value = listOf(
      collection("default", isDefault = true), collection("Favorites", second), collection("Duas")
    )
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      selection.onAyahSelection(secondSelection)
      val visible = awaitVisible()
      assertThat(visible.isFavorite).isFalse()
      assertThat(visible.otherCollectionCount).isEqualTo(1)

      sink(AyahMenuEvent.AddToFavorites)
      assertThat(selection.currentAyahSelection()).isEqualTo(AyahSelection.None)
      runCurrent()
      assertThat(expectMostRecentItem()).isEqualTo(AyahMenuState.Hidden)
      assertThat(collections.writes).containsExactly(Triple(second, "default", true))

      selection.onAyahSelection(secondSelection)
      val saved = awaitVisible()
      assertThat(saved.isFavorite).isTrue()
      assertThat(saved.otherCollectionCount).isEqualTo(1)
    }
  }

  @Test fun `removing the bookmark keeps the ayah in its other collections`() = runTest {
    collections.collections.value = listOf(
      collection("default", first, second, isDefault = true), collection("Duas", first)
    )
    selectFirst()

    states().test {
      val visible = awaitVisible()
      assertThat(visible.isFavorite).isTrue()
      assertThat(visible.otherCollectionCount).isEqualTo(1)

      visible.eventSink(AyahMenuEvent.RemoveFromFavorites)
      runCurrent()
      assertThat(expectMostRecentItem()).isEqualTo(AyahMenuState.Hidden)
      assertThat(collections.collections.value).containsExactly(
        collection("default", second, isDefault = true), collection("Duas", first)
      )

      selectFirst()
      assertThat(awaitVisible().savedState()).isEqualTo(false to 1)
    }
  }

  @Test fun `a double tap on the bookmark counts once`() = runTest {
    collections.collections.value = listOf(collection("default", isDefault = true))
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      repeat(2) { sink(AyahMenuEvent.AddToFavorites) }
      runCurrent()
      assertThat(collections.writes).containsExactly(Triple(first, "default", true))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `saves run in the order they were asked for, even when one is slow`() = runTest {
    val slowSave = CompletableDeferred<Unit>()
    collections.collections.value = listOf(collection("default", isDefault = true))
    collections.beforeWrite = {
      collections.beforeWrite = {}
      slowSave.await()
    }
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      for (event in listOf(AyahMenuEvent.AddToFavorites, AyahMenuEvent.RemoveFromFavorites)) {
        selectFirst()
        sink(event)
        runCurrent()
      }
      assertThat(collections.writes).isEmpty()

      slowSave.complete(Unit)
      runCurrent()
      assertThat(collections.writes)
        .containsExactly(Triple(first, "default", true), Triple(first, "default", false)).inOrder()
      assertThat(collections.collections.value).containsExactly(collection("default", isDefault = true))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `saving works again after a failed save`() = runTest {
    collections.collections.value = listOf(collection("default", isDefault = true))
    collections.beforeWrite = {
      collections.beforeWrite = {}
      throw IllegalStateException("disk full")
    }
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      sink(AyahMenuEvent.AddToFavorites)
      runCurrent()
      selectFirst()
      runCurrent()
      assertThat((expectMostRecentItem() as AyahMenuState.Visible).isFavorite).isFalse()

      sink(AyahMenuEvent.AddToFavorites)
      runCurrent()
      assertThat(collections.writes).containsExactly(Triple(first, "default", true))
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test fun `the shared suggestion is kept when it is among the pins here`() = runTest {
    val earlier = pin(first, ReadingBookmarkType.TEAL, 1)
    val recent = pin(first, ReadingBookmarkType.RED, 2)
    readingBookmarks.setReadingBookmarks(earlier, recent)
    tracker.onOpen(Page(1), earlier.slot).join()
    selectFirst()

    states().test {
      val visible = awaitVisible()
      val bookmarks = checkNotNull(visible.readingBookmarks)
      assertThat(bookmarks.suggested).isEqualTo(earlier)
      assertThat(bookmarks.isSuggestedHere).isTrue()
      assertThat(bookmarks.others).containsExactly(recent)

      visible.eventSink(AyahMenuEvent.ClearReadingBookmark)
      assertThat(updater.clears).containsExactly(earlier.slot)
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
    }
  }

  @Test fun `the most recent pin here wins when the shared suggestion is elsewhere`() = runTest {
    val earlier = pin(first, ReadingBookmarkType.TEAL, 1)
    val recent = pin(first, ReadingBookmarkType.RED, 2)
    val elsewhere = pin(second, ReadingBookmarkType.ORANGE, 3)
    readingBookmarks.setReadingBookmarks(earlier, recent, elsewhere)
    tracker.onOpen(Page(1), elsewhere.slot).join()
    selectFirst()

    states().test {
      val visible = awaitVisible()
      val bookmarks = checkNotNull(visible.readingBookmarks)
      assertThat(bookmarks.suggested).isEqualTo(recent)
      assertThat(bookmarks.isSuggestedHere).isTrue()
      assertThat(bookmarks.others).containsExactly(earlier, elsewhere).inOrder()

      visible.eventSink(AyahMenuEvent.ClearReadingBookmark)
      assertThat(updater.clears).containsExactly(recent.slot)
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
    }
  }

  @Test fun `falls back to the shared suggestion when the pin is elsewhere`() = runTest {
    val elsewhere = pin(second, ReadingBookmarkType.RED, 1)
    readingBookmarks.setReadingBookmarks(elsewhere)
    tracker.onOpen(Page(1), elsewhere.slot).join()
    selectFirst()

    states().test {
      val visible = awaitVisible()
      val bookmarks = checkNotNull(visible.readingBookmarks)
      assertThat(bookmarks.suggested).isEqualTo(elsewhere)
      assertThat(bookmarks.isSuggestedHere).isFalse()
      assertThat(bookmarks.isOnlyOne).isTrue()

      visible.eventSink(AyahMenuEvent.ClearReadingBookmark)
      assertThat(updater.clears).isEmpty()
      assertThat(selection.currentAyahSelection()).isEqualTo(firstSelection)
    }
  }

  @Test fun `offers an empty suggested slot when no pins are placed`() = runTest {
    selectFirst()
    states().test {
      val visible = awaitVisible()
      val bookmarks = checkNotNull(visible.readingBookmarks)
      assertThat(bookmarks.suggested).isEqualTo(emptyPin(ReadingBookmarkType.TEAL))
      assertThat(bookmarks.isSuggestedHere).isFalse()
      assertThat(bookmarks.canAddSecond).isFalse()
      assertThat(visible.otherCollectionCount).isEqualTo(0)
    }
  }

  @Test fun `a second reading bookmark is offered only while exactly one is in use`() = runTest {
    val teal = pin(second, ReadingBookmarkType.TEAL, 1)
    readingBookmarks.setReadingBookmarks(teal)
    selectFirst()
    states().test {
      assertThat(checkNotNull(awaitVisible().readingBookmarks).canAddSecond).isTrue()

      readingBookmarks.setReadingBookmarks(teal, pin(second, ReadingBookmarkType.RED, 2))
      assertThat(checkNotNull(awaitVisible().readingBookmarks).canAddSecond).isFalse()
    }
  }

  @Test fun `placing a pin updates the current ayah and ends selection`() = runTest {
    val here = pin(first, ReadingBookmarkType.TEAL, 1)
    val elsewhere = pin(SuraAyah(1, 3), ReadingBookmarkType.RED, 2)
    readingBookmarks.setReadingBookmarks(here, elsewhere)
    tracker.onOpen(Page(1), elsewhere.slot).join()
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      selection.onAyahSelection(secondSelection)
      sink(AyahMenuEvent.PlaceReadingBookmark)
      assertThat(updater.placements).containsExactly(elsewhere.slot to ReadingBookmarkTarget.Ayah(second))
      assertThat(updater.fromToolbar).containsExactly(false)
      assertThat(selection.currentAyahSelection()).isEqualTo(AyahSelection.None)
      runCurrent()
      assertThat(expectMostRecentItem()).isEqualTo(AyahMenuState.Hidden)
    }
  }

  @Test fun `clearing a pin clears the pin on the current ayah and ends selection`() = runTest {
    val firstPin = pin(first, ReadingBookmarkType.TEAL, 1)
    val secondPin = pin(second, ReadingBookmarkType.RED, 2)
    readingBookmarks.setReadingBookmarks(firstPin, secondPin)
    tracker.onOpen(Page(1), secondPin.slot).join()
    selectFirst()

    states().test {
      val sink = awaitVisible().eventSink
      selection.onAyahSelection(secondSelection)
      sink(AyahMenuEvent.ClearReadingBookmark)
      assertThat(updater.clears).containsExactly(secondPin.slot)
      assertThat(selection.currentAyahSelection()).isEqualTo(AyahSelection.None)
      runCurrent()
      assertThat(expectMostRecentItem()).isEqualTo(AyahMenuState.Hidden)
    }
  }

  @Test fun `opening and moving immediately show the selected ayah data`() = runTest {
    val firstPin = pin(first, ReadingBookmarkType.TEAL, 1)
    val secondPin = pin(second, ReadingBookmarkType.RED, 2)
    states().test {
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
      readingBookmarks.setReadingBookmarks(firstPin, secondPin)
      highlights.highlights.value = listOf(
        Highlight(first, HighlightColor.BLUE, Instant.DISTANT_PAST),
        Highlight(second, HighlightColor.GREEN, Instant.DISTANT_PAST)
      )
      collections.collections.value = listOf(collection("both", first, second), collection("second", second))
      runCurrent()
      expectNoEvents()

      selectFirst()
      val opened = awaitItem() as AyahMenuState.Visible
      assertThat(opened.highlight).isEqualTo(HighlightColor.BLUE)
      assertThat(opened.readingBookmarks?.suggested).isEqualTo(firstPin)
      assertThat(opened.otherCollectionCount).isEqualTo(1)

      selection.onAyahSelection(secondSelection)
      val moved = awaitItem() as AyahMenuState.Visible
      assertThat(moved.start).isEqualTo(second)
      assertThat(moved.highlight).isEqualTo(HighlightColor.GREEN)
      assertThat(moved.readingBookmarks?.suggested).isEqualTo(secondPin)
      assertThat(moved.otherCollectionCount).isEqualTo(2)
    }
  }

  @Test fun `an initial selection waits for the first collection snapshot`() = runTest {
    collections.collections.value = null
    selectFirst()
    states().test {
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
      runCurrent()
      expectNoEvents()
      collections.collections.value = listOf(collection("first", first))
      assertThat((awaitItem() as AyahMenuState.Visible).otherCollectionCount).isEqualTo(1)
    }
  }

  @Test fun `single ayahs and ranges stay hidden until notes load`() = runTest {
    notes.notes.value = null
    selectFirst()
    states().test {
      assertThat(awaitItem()).isEqualTo(AyahMenuState.Hidden)
      runCurrent()
      expectNoEvents()

      selection.onAyahSelection(rangeSelection)
      runCurrent()
      expectNoEvents()
      notes.notes.value = emptyList()
      assertThat((awaitItem() as AyahMenuState.Visible).noteCount).isEqualTo(0)
    }
  }

  @Test fun `each note counts once when any of its ranges overlaps the selection`() = runTest {
    val third = SuraAyah(1, 3)
    notes.notes.value = listOf(
      note("split", NoteRange(first, first), NoteRange(third, third)),
      note("middle", NoteRange(second, second)),
      note("outside", NoteRange(SuraAyah(1, 4), SuraAyah(1, 5)))
    )
    selectFirst()
    states().test {
      assertThat(awaitVisible().noteCount).isEqualTo(1)
      selection.onAyahSelection(AyahSelection.AyahRange(first, third, position))
      assertThat(awaitVisible().noteCount).isEqualTo(2)
      selection.onAyahSelection(AyahSelection.Ayah(third, position))
      assertThat(awaitVisible().noteCount).isEqualTo(1)

      notes.notes.value = emptyList()
      assertThat(awaitVisible().noteCount).isEqualTo(0)
    }
  }

  @Test fun `a note spanning two suras counts on both sides of the boundary`() = runTest {
    val last = SuraAyah(1, 7)
    val next = SuraAyah(2, 1)
    notes.notes.value = listOf(note("across", NoteRange(SuraAyah(1, 6), SuraAyah(2, 2))))
    selection.onAyahSelection(AyahSelection.Ayah(last, position))
    states().test {
      assertThat(awaitVisible().noteCount).isEqualTo(1)
      selection.onAyahSelection(AyahSelection.AyahRange(last, next, position))
      assertThat(awaitVisible().noteCount).isEqualTo(1)
      selection.onAyahSelection(AyahSelection.Ayah(next, position))
      assertThat(awaitVisible().noteCount).isEqualTo(1)
    }
  }

  private fun states(isSharingEnabled: Boolean = true) = AyahMenuPresenter(
    isSharingEnabled, { actions += it }, selection, highlights, tracker, collections, notes,
    updater, recitation, FakeQuranNaming, quranInfo, appScope
  ).let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }.distinctUntilChanged()
  }

  private fun AyahMenuState.Visible.savedState() = isFavorite to otherCollectionCount

  private fun selectFirst() = selection.onAyahSelection(firstSelection)

  private suspend fun ReceiveTurbine<AyahMenuState>.awaitVisible(): AyahMenuState.Visible {
    val state = awaitItem()
    return (if (state == AyahMenuState.Hidden) awaitItem() else state) as AyahMenuState.Visible
  }

  private suspend fun ReceiveTurbine<AyahMenuState>.awaitHighlight(color: HighlightColor?): AyahMenuState.Visible {
    while (true) {
      val state = awaitVisible()
      if (state.highlight == color && !state.hasMixedHighlights) return state
    }
  }

  private fun pin(ayah: SuraAyah, slot: ReadingBookmarkType, timestamp: Long) =
    AyahReadingBookmark(slot, ayah.sura, ayah.ayah, Instant.fromEpochSeconds(timestamp))

  private fun emptyPin(slot: ReadingBookmarkType) = EmptyReadingBookmark(slot, Instant.DISTANT_PAST)

  private fun note(id: String, vararg ranges: NoteRange) =
    Note(id, "Example note", ranges.toList(), Instant.DISTANT_PAST)

  private fun collection(
    id: String,
    vararg ayat: SuraAyah,
    isDefault: Boolean = false
  ): ReadingCollectionBookmarks {
    val timestamp = Instant.DISTANT_PAST
    return ReadingCollectionBookmarks(
      ReadingCollection(id, id, timestamp, isSystem = isDefault, isDefault = isDefault),
      ayat.map { AyahBookmark(it.sura, it.ayah, timestamp, timestamp) }
    )
  }
}
