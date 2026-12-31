package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkIcon
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkOutlineIcon
import com.quran.mobile.feature.ayahmenu.R
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState

@Composable
internal fun PageBookmarkButton(state: PageBookmarkState, label: String, modifier: Modifier = Modifier) {
  when (state) {
    PageBookmarkState.Loading -> IconButton(onClick = {}, enabled = false, modifier = modifier) {
      Icon(BookmarkOutlineIcon, contentDescription = label)
    }
    is PageBookmarkState.Loaded -> LoadedButton(state, label, modifier)
  }
}

@Composable
private fun LoadedButton(state: PageBookmarkState.Loaded, label: String, modifier: Modifier) {
  // turning the page closes the card
  var isOpen by remember(state.target) { mutableStateOf(false) }
  val bookmark = state.bookmarks.suggested
  val isHere = state.bookmarks.isSuggestedHere
  val name = ReadingBookmarkSlots.displayName(bookmark.slot, bookmark.name)
  val description = if (isHere) {
    "$name, ${stringResource(R.string.ayahmenu_reading_bookmark_on_this_page)}"
  } else {
    name
  }

  val action = when {
    !state.bookmarks.isOnlyOne -> null
    isHere -> stringResource(R.string.ayahmenu_reading_bookmark_clear)
    bookmark is EmptyReadingBookmark -> stringResource(R.string.ayahmenu_reading_bookmark_set)
    else -> stringResource(R.string.ayahmenu_reading_bookmark_move)
  }

  Box(modifier = modifier) {
    IconButton(
      onClick = {
        when {
          !state.bookmarks.isOnlyOne -> isOpen = true
          isHere -> state.eventSink(PageBookmarkEvent.Clear)
          else -> state.eventSink(PageBookmarkEvent.Place)
        }
      },
      modifier = Modifier.semantics {
        stateDescription = description
        onClick(label = action, action = null)
      }
    ) {
      Icon(
        imageVector = if (isHere) BookmarkIcon else BookmarkOutlineIcon,
        contentDescription = label,
        tint = colorResource(ReadingBookmarkSlots[bookmark.slot].colorResourceId)
      )
    }
    if (isOpen) {
      PageBookmarkCard(
        state = state.copy(eventSink = { event ->
          isOpen = false
          state.eventSink(event)
        }),
        onDismiss = { isOpen = false }
      )
    }
  }
}

@Composable
internal fun PageBookmarkCard(state: PageBookmarkState.Loaded, onDismiss: () -> Unit) {
  val margin = with(LocalDensity.current) { 8.dp.roundToPx() }
  Popup(
    popupPositionProvider = remember(margin) { BelowAnchor(margin) },
    onDismissRequest = onDismiss,
    properties = PopupProperties(focusable = true)
  ) {
    Surface(
      shape = RoundedCornerShape(12.dp),
      shadowElevation = 3.dp,
      modifier = Modifier.width(320.dp)
    ) {
      Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(8.dp)) {
        AyahMenuReadingBookmarkRows(
          bookmarks = state.bookmarks,
          hereLabel = R.string.ayahmenu_reading_bookmark_on_this_page,
          locationResolver = state.locationResolver,
          onPlace = { state.eventSink(PageBookmarkEvent.Place) },
          onClear = { state.eventSink(PageBookmarkEvent.Clear) },
          onShowOthers = { state.eventSink(PageBookmarkEvent.ShowOthers) }
        )
      }
    }
  }
}

internal class BelowAnchor(private val margin: Int) : PopupPositionProvider {
  override fun calculatePosition(
    anchorBounds: IntRect,
    windowSize: IntSize,
    layoutDirection: LayoutDirection,
    popupContentSize: IntSize
  ): IntOffset {
    val lastX = (windowSize.width - popupContentSize.width - margin).coerceAtLeast(margin)
    return IntOffset(
      x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(margin, lastX),
      y = anchorBounds.bottom
    )
  }
}
