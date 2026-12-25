package com.quran.mobile.feature.ayahmenu.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.core.SuggestedReadingBookmark
import com.quran.data.core.suggestedBookmarkFor
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.NotesDao
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.isAt
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.model.selection.endSuraAyah
import com.quran.data.model.selection.selectionIndicator
import com.quran.data.model.selection.startSuraAyah
import com.quran.mobile.feature.ayahmenu.AyahMenuAction
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import com.quran.mobile.feature.ayahmenu.state.readingBookmarksFor
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.readingBookmarkLocation
import com.quran.reading.common.ReadingEventPresenter
import com.quran.recitation.presenter.RecitationPresenter
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

@AssistedInject
class AyahMenuPresenter(
  @Assisted private val isSharingEnabled: Boolean,
  @Assisted private val onAction: (AyahMenuAction) -> Unit,
  private val readingEventPresenter: ReadingEventPresenter,
  private val highlightsDao: HighlightsDao,
  private val readingBookmarksDao: ReadingBookmarksDao,
  private val bookmarksDao: BookmarksDao,
  private val notesDao: NotesDao,
  private val suggestedReadingBookmark: SuggestedReadingBookmark,
  private val readingBookmarkUpdater: ReadingBookmarkUpdater,
  private val recitationPresenter: RecitationPresenter,
  private val quranInfo: QuranInfo,
  quranNaming: QuranNaming,
  private val appCoroutineScope: AppCoroutineScope
) {
  @AssistedFactory
  fun interface Factory {
    fun create(isSharingEnabled: Boolean, onAction: (AyahMenuAction) -> Unit): AyahMenuPresenter
  }

  private val writes = Mutex()
  private val locationResolver = quranNaming::readingBookmarkLocation

  @Composable
  fun present(): AyahMenuState {
    val selection by readingEventPresenter.ayahSelectionFlow.collectAsState()
    val highlights = remember { highlightsDao.highlightsFlow() }.collectAsState(null)
    val readingBookmarks = remember { readingBookmarksDao.readingBookmarksFlow() }.collectAsState(null)
    val collections = remember { bookmarksDao.collectionsWithBookmarksFlow() }.collectAsState(null)
    val notes = remember { notesDao.notesFlow() }.collectAsState(null)
    val suggestedType by suggestedReadingBookmark.bookmarkType.collectAsState()
    // recitation is only set up when it's on as the reader opens
    val isRecitationReady = remember { recitationPresenter.isRecitationEnabledFlow().value }
    val isRecitationEnabled by remember { recitationPresenter.isRecitationEnabledFlow() }.collectAsState()
    val eventSink: (AyahMenuEvent) -> Unit = remember {
      { event -> handleEvent(event, readingBookmarks.value, collections.value) }
    }

    val isPanelOpen by readingEventPresenter.detailsPanelFlow.collectAsState(false)
    if (isPanelOpen) return AyahMenuState.Hidden

    val position = selection.menuPosition() ?: return AyahMenuState.Hidden
    val start = selection.startSuraAyah() ?: return AyahMenuState.Hidden
    val end = selection.endSuraAyah() ?: return AyahMenuState.Hidden
    val loadedHighlights = highlights.value ?: return AyahMenuState.Hidden
    val loadedNotes = notes.value ?: return AyahMenuState.Hidden
    val ayat = remember(start, end) { ayatBetween(start, end).toSet() }
    val colors = remember(ayat, loadedHighlights) {
      val highlighted = loadedHighlights.filter { it.suraAyah in ayat }
      val colors = highlighted.mapTo(mutableSetOf<HighlightColor?>()) { it.color }
      if (highlighted.size < ayat.size) colors + null else colors
    }
    val visible = AyahMenuState.Visible(
      start = start,
      end = end,
      position = position,
      highlight = colors.singleOrNull(),
      hasMixedHighlights = colors.size > 1,
      noteCount = remember(start, end, loadedNotes) {
        loadedNotes.count { it.overlaps(start, end) }
      },
      isSharingEnabled = isSharingEnabled,
      isRecitationEnabled = isRecitationReady && isRecitationEnabled,
      locationResolver = locationResolver,
      eventSink = eventSink
    )
    if (start != end) return visible

    val loadedBookmarks = readingBookmarks.value ?: return AyahMenuState.Hidden
    val loadedCollections = collections.value ?: return AyahMenuState.Hidden
    return visible.copy(
      isFavorite = remember(start, loadedCollections) {
        loadedCollections.favorites()?.bookmarks.orEmpty()
          .any { it.sura == start.sura && it.ayah == start.ayah }
      },
      readingBookmarks = remember(start, loadedBookmarks, suggestedType) {
        readingBookmarksFor(ReadingBookmarkTarget.Ayah(start), loadedBookmarks, suggestedType)
      },
      otherCollectionCount = remember(start, loadedCollections) {
        loadedCollections.count { collection ->
          !collection.readingCollection.isDefault &&
            collection.bookmarks.any { it.sura == start.sura && it.ayah == start.ayah }
        }
      }
    )
  }

  private fun handleEvent(
    event: AyahMenuEvent,
    bookmarks: List<ReadingBookmark>?,
    collections: List<ReadingCollectionBookmarks>?
  ) {
    val selection = readingEventPresenter.currentAyahSelection()
    selection.menuPosition() ?: return
    val start = selection.startSuraAyah() ?: return
    val end = selection.endSuraAyah() ?: return
    val ayah = start.takeIf { it == end }

    when (event) {
      AyahMenuEvent.Play -> onAction(AyahMenuAction.Play(start, end))
      AyahMenuEvent.ShowTranslation -> onAction(AyahMenuAction.ShowTranslation)
      AyahMenuEvent.Copy -> onAction(AyahMenuAction.Copy(start, end))
      AyahMenuEvent.ShareLink -> onAction(AyahMenuAction.ShareLink(start, end))
      AyahMenuEvent.ShareText -> onAction(AyahMenuAction.ShareText(start, end))
      AyahMenuEvent.Recite -> onAction(AyahMenuAction.Recite)
      AyahMenuEvent.ShowOtherReadingBookmarks -> if (ayah != null) {
        onAction(AyahMenuAction.ShowReadingBookmarks(ayah))
      }
      AyahMenuEvent.AddToFavorites, AyahMenuEvent.RemoveFromFavorites -> {
        if (ayah == null) return
        val favorites = collections?.favorites() ?: return
        val isMember = event == AyahMenuEvent.AddToFavorites
        enqueue {
          bookmarksDao.setAyahBookmarkInCollection(ayah, favorites.readingCollection.id, isMember)
        }
        readingEventPresenter.onAyahSelection(AyahSelection.None)
      }
      AyahMenuEvent.ShowCollections -> if (ayah != null) {
        onAction(AyahMenuAction.ShowCollections(ayah))
      }
      AyahMenuEvent.AddNote -> onAction(AyahMenuAction.AddNote(start, end))
      AyahMenuEvent.ShowNotes -> onAction(AyahMenuAction.ShowNotes(start, end))
      is AyahMenuEvent.SetHighlight -> enqueue {
        ayatBetween(start, end).forEach { highlightsDao.setHighlight(it, event.color) }
      }
      AyahMenuEvent.ClearHighlight -> enqueue {
        ayatBetween(start, end).forEach { highlightsDao.clearHighlight(it) }
      }
      AyahMenuEvent.PlaceReadingBookmark, AyahMenuEvent.ClearReadingBookmark -> {
        if (ayah == null || bookmarks == null) return
        val target = ReadingBookmarkTarget.Ayah(ayah)
        val suggested = suggestedBookmarkFor(target, bookmarks, suggestedReadingBookmark.bookmarkType.value)
        if (event == AyahMenuEvent.PlaceReadingBookmark) {
          readingBookmarkUpdater.placeReadingBookmark(suggested.slot, target)
        } else {
          if (!suggested.isAt(target)) return
          readingBookmarkUpdater.clearReadingBookmark(suggested.slot)
        }
        readingEventPresenter.onAyahSelection(AyahSelection.None)
      }
    }
  }

  private fun enqueue(write: suspend () -> Unit) {
    appCoroutineScope.launch(Dispatchers.Main.immediate) {
      writes.withLock {
        try {
          write()
        } catch (exception: CancellationException) {
          throw exception
        } catch (_: Exception) {
          // storage can be full
        }
      }
    }
  }

  private fun List<ReadingCollectionBookmarks>.favorites() = find { it.readingCollection.isDefault }

  private fun ayatBetween(start: SuraAyah, end: SuraAyah): Sequence<SuraAyah> =
    generateSequence(start) { it.next(quranInfo) }.takeWhile { it <= end }

  private fun AyahSelection.menuPosition(): SelectionIndicator? = when (val position = selectionIndicator()) {
    SelectionIndicator.None, SelectionIndicator.ScrollOnly -> null
    else -> position
  }
}
