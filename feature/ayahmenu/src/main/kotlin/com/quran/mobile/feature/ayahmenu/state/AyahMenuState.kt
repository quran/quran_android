package com.quran.mobile.feature.ayahmenu.state

import android.content.Context
import androidx.compose.runtime.Immutable
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.isAt
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.selection.SelectionIndicator
import com.quran.shared.persistence.model.ReadingBookmarkSession
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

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
    val isFavorite: Boolean = false,
    val otherCollectionCount: Int? = null,
    val noteCount: Int = 0,
    val isSharingEnabled: Boolean = true,
    val isRecitationEnabled: Boolean = false,
    val locationResolver: (Context, ReadingBookmark) -> String? = { _, _ -> null },
    val eventSink: (AyahMenuEvent) -> Unit = {}
  ) : AyahMenuState
}

@Immutable
data class AyahMenuReadingBookmarks(
  val suggested: ReadingBookmark,
  val isSuggestedHere: Boolean,
  val others: ImmutableList<ReadingBookmark>,
  val canAddSecond: Boolean = false
) {
  val isOnlyOne: Boolean get() = others.isEmpty()
  val areAllInUse: Boolean get() = others.size + 1 == ReadingBookmarkType.entries.size
}

internal fun readingBookmarksFor(
  target: ReadingBookmarkTarget,
  bookmarks: ReadingBookmarks,
  session: ReadingBookmarkSession
): AyahMenuReadingBookmarks {
  val suggested = bookmarks.suggested(target, session)
  val others = bookmarks.inUseWith(suggested.slot, session).filterNot { it.slot == suggested.slot }.toImmutableList()
  return AyahMenuReadingBookmarks(
    suggested = suggested,
    isSuggestedHere = suggested.isAt(target),
    others = others,
    // an empty one that isn't in use yet comes first
    canAddSecond = others.isEmpty() && suggested.slot !in bookmarks.slotsToAdd
  )
}

sealed interface AyahMenuEvent {
  data object Play : AyahMenuEvent
  data object ShowTranslation : AyahMenuEvent
  data object ShowMutashabihat : AyahMenuEvent
  data object Copy : AyahMenuEvent
  data object ShareLink : AyahMenuEvent
  data object ShareText : AyahMenuEvent
  data object Recite : AyahMenuEvent
  data class SetHighlight(val color: HighlightColor) : AyahMenuEvent
  data object ClearHighlight : AyahMenuEvent
  data object PlaceReadingBookmark : AyahMenuEvent
  data object ClearReadingBookmark : AyahMenuEvent
  data object AddReadingBookmark : AyahMenuEvent
  data object ShowOtherReadingBookmarks : AyahMenuEvent
  data object AddToFavorites : AyahMenuEvent
  data object RemoveFromFavorites : AyahMenuEvent
  data object ShowCollections : AyahMenuEvent
  data object AddNote : AyahMenuEvent
  data object ShowNotes : AyahMenuEvent
}
