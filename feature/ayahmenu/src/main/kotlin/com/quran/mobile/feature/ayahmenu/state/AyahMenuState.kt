package com.quran.mobile.feature.ayahmenu.state

import androidx.compose.runtime.Immutable
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.selection.SelectionIndicator
import kotlinx.collections.immutable.ImmutableList

@Immutable
sealed interface AyahMenuState {
  data object Hidden : AyahMenuState

  data class Visible(
    val start: SuraAyah,
    val end: SuraAyah,
    val position: SelectionIndicator,
    val highlight: HighlightColor? = null,
    val hasMixedHighlights: Boolean = false,
    val readingBookmarks: AyahMenuReadingBookmarks? = null,
    val collectionCount: Int? = null,
    val isSharingEnabled: Boolean = true,
    val isRecitationEnabled: Boolean = false,
    val eventSink: (AyahMenuEvent) -> Unit = {}
  ) : AyahMenuState
}

@Immutable
data class AyahMenuReadingBookmarks(
  val suggested: ReadingBookmark,
  val isSuggestedHere: Boolean,
  val others: ImmutableList<ReadingBookmark>
)

sealed interface AyahMenuEvent {
  data object Play : AyahMenuEvent
  data object ShowTranslation : AyahMenuEvent
  data object Copy : AyahMenuEvent
  data object ShareLink : AyahMenuEvent
  data object ShareText : AyahMenuEvent
  data object Recite : AyahMenuEvent
  data class SetHighlight(val color: HighlightColor) : AyahMenuEvent
  data object ClearHighlight : AyahMenuEvent
  data object PlaceReadingBookmark : AyahMenuEvent
  data object ClearReadingBookmark : AyahMenuEvent
  data object ShowOtherReadingBookmarks : AyahMenuEvent
  data object ShowCollections : AyahMenuEvent
}
