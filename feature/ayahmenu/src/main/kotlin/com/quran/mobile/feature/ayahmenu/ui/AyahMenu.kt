package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.androidquran.common.ui.core.HighlightSwatches
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import kotlinx.collections.immutable.persistentListOf
import kotlin.time.Instant

@Composable
internal fun AyahMenu(state: AyahMenuState.Visible, modifier: Modifier = Modifier) {
  var isSharing by remember(state.start, state.end) { mutableStateOf(false) }
  Surface(
    shape = RoundedCornerShape(12.dp),
    shadowElevation = 3.dp,
    modifier = modifier.width(320.dp)
  ) {
    Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
      if (isSharing) {
        AyahMenuShareOptions(state, onBack = { isSharing = false })
      } else {
        AyahMenuActions(state, onShare = { isSharing = true })
        MenuDivider()
        HighlightSwatches(
          highlight = state.highlight,
          onSelect = { state.eventSink(AyahMenuEvent.SetHighlight(it)) },
          onClear = { state.eventSink(AyahMenuEvent.ClearHighlight) },
          showNoneLabel = false,
          isNoneSelected = state.highlight == null && !state.hasMixedHighlights
        )
        MenuDivider()
        state.otherCollectionCount?.let { count ->
          AyahMenuBookmarkRow(
            isBookmarked = state.isBookmarked,
            isFavorite = state.isFavorite,
            otherCollectionCount = count,
            onAdd = { state.eventSink(AyahMenuEvent.AddToFavorites) },
            onRemove = { state.eventSink(AyahMenuEvent.RemoveFromFavorites) },
            onShowCollections = { state.eventSink(AyahMenuEvent.ShowCollections) }
          )
        }
        state.readingBookmarks?.let { bookmarks ->
          AyahMenuReadingBookmarkRow(
            bookmarks = bookmarks,
            ayah = state.start,
            locationResolver = state.locationResolver,
            onPlace = { state.eventSink(AyahMenuEvent.PlaceReadingBookmark) },
            onClear = { state.eventSink(AyahMenuEvent.ClearReadingBookmark) },
            onShowOthers = { state.eventSink(AyahMenuEvent.ShowOtherReadingBookmarks) }
          )
        }
        if (state.otherCollectionCount != null || state.readingBookmarks != null) MenuDivider()
        AyahMenuNotesRow(
          count = state.noteCount,
          onAdd = { state.eventSink(AyahMenuEvent.AddNote) },
          onShow = { state.eventSink(AyahMenuEvent.ShowNotes) }
        )
      }
    }
  }
}

@Composable
private fun MenuDivider() {
  HorizontalDivider(
    color = MaterialTheme.colorScheme.outlineVariant,
    modifier = Modifier.padding(vertical = 4.dp)
  )
}

@Preview
@Composable
private fun AyahMenuPreview() {
  QuranTheme {
    AyahMenu(
      AyahMenuState.Visible(
        start = SuraAyah(2, 33),
        end = SuraAyah(2, 33),
        position = SelectionIndicator.None,
        highlight = HighlightColor.YELLOW,
        readingBookmarks = AyahMenuReadingBookmarks(
          suggested = AyahReadingBookmark(ReadingBookmarkType.ORANGE, 2, 33, Instant.DISTANT_PAST),
          isSuggestedHere = true,
          others = persistentListOf(
            AyahReadingBookmark(ReadingBookmarkType.TEAL, 3, 1, Instant.DISTANT_PAST),
            EmptyReadingBookmark(ReadingBookmarkType.RED, Instant.DISTANT_PAST)
          )
        ),
        isBookmarked = true,
        isFavorite = true,
        otherCollectionCount = 2,
        noteCount = 1
      )
    )
  }
}
