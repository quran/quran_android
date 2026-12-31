package com.quran.mobile.feature.ayahmenu.ui

import android.graphics.Rect
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.mobile.feature.ayahmenu.R
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import com.quran.page.common.ribbon.PageRibbonSpace
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.roundToInt
import kotlin.time.Instant

/** Follows the toolbar's rule: a tap clears the only bookmark, or opens the card when there are several. */
@Composable
internal fun PageRibbon(
  state: PageBookmarkState.Loaded,
  space: PageRibbonSpace,
  isNightMode: Boolean,
  onMoveLabel: (Int) -> Unit,
  modifier: Modifier = Modifier,
  cameras: List<IntRect> = emptyList()
) {
  val density = LocalDensity.current
  val placement = remember(space, cameras, density) { pageRibbonPlacement(space, cameras, density) }
  val bookmarks = state.bookmarksHere
  val isHere = bookmarks.isNotEmpty()

  // keeps its colors while it slides away
  var drawn by remember { mutableStateOf(bookmarks) }
  if (isHere) drawn = bookmarks
  val visible by animateFloatAsState(if (isHere) 1f else 0f, tween(durationMillis = 250), label = "ribbon")

  val labelShift = if (isHere || visible > 0f) with(density) { placement.labelShift.toPx().roundToInt() } else 0
  LaunchedEffect(labelShift) { onMoveLabel(labelShift) }

  var isOpen by remember(isHere) { mutableStateOf(false) }
  val view = LocalView.current
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()

  val colors = drawn.map {
    val slot = ReadingBookmarkSlots[it.slot]
    colorResource(if (isNightMode) slot.nightPageColorResourceId else slot.pageColorResourceId)
  }

  CompositionLocalProvider(LocalViewConfiguration provides rememberExactTouchBounds()) {
    Box(modifier = modifier.fillMaxSize()) {
      Box(
        modifier = Modifier
          // playback can turn the page while the card is open
          .onGloballyPositioned { if (isOpen && !view.getGlobalVisibleRect(Rect())) isOpen = false }
          .align(if (space.isFoldOnLeft) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
          .size(placement.touchSize)
          .then(
            if (isHere) {
              Modifier.ribbonButton(state, interactionSource) {
                if (state.bookmarks.isOnlyOne) state.eventSink(PageBookmarkEvent.Clear) else isOpen = true
              }
            } else {
              Modifier
            }
          )
      ) {
        val x = if (space.isFoldOnLeft) placement.foldGap else -placement.foldGap
        Canvas(
          modifier = Modifier
            .align(if (space.isFoldOnLeft) AbsoluteAlignment.TopLeft else AbsoluteAlignment.TopRight)
            .absoluteOffset(x = x)
            .size(PageRibbonWidth, placement.length)
            .graphicsLayer {
              translationY = (visible - 1f) * (placement.length + 4.dp).toPx()
              alpha = if (isPressed) 0.6f else 1f
            }
        ) {
          drawRibbon(colors, placement.tipLength.toPx())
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
  }
}

@Composable
private fun Modifier.ribbonButton(
  state: PageBookmarkState.Loaded,
  interactionSource: MutableInteractionSource,
  onClick: () -> Unit
): Modifier {
  val names = state.bookmarksHere
    .map { ReadingBookmarkSlots.accessibilityName(it.slot, it.name) }
    .joinToString()
  val here = stringResource(R.string.ayahmenu_reading_bookmark_on_this_page)
  return this
    // a drag that starts here isn't a tap
    .draggable(rememberDraggableState {}, Orientation.Vertical)
    .clickable(
      interactionSource = interactionSource,
      indication = null,
      onClickLabel = if (state.bookmarks.isOnlyOne) stringResource(R.string.ayahmenu_reading_bookmark_clear) else null,
      role = Role.Button,
      onClick = onClick
    )
    .semantics {
      contentDescription = names
      stateDescription = here
    }
}

/** The first color is in front, and each other one shows as a tip below it. */
private fun DrawScope.drawRibbon(colors: List<Color>, tipLength: Float) {
  val tip = minOf(tipLength, size.height / (colors.size + 1))
  translate(top = 1.dp.toPx()) { drawPath(ribbonPath(size), Color.Black.copy(alpha = 0.2f)) }
  for (index in colors.indices.reversed()) {
    val length = size.height - (colors.lastIndex - index) * tip
    drawPath(ribbonPath(Size(size.width, length)), colors[index])
  }
}

private fun ribbonPath(size: Size) = Path().apply {
  lineTo(size.width, 0f)
  lineTo(size.width, size.height)
  lineTo(size.width / 2, size.height - size.width * 0.3f)
  lineTo(0f, size.height)
  close()
}

@Preview(widthDp = 411, heightDp = 160, showBackground = true)
@Composable
private fun PageRibbonPreview() {
  PageRibbonPreview(listOf(ReadingBookmarkType.TEAL), isFoldOnLeft = true, isNightMode = false)
}

@Preview(widthDp = 411, heightDp = 160, showBackground = true, backgroundColor = 0xFF000000)
@Composable
private fun ThreePageRibbonsPreview() {
  PageRibbonPreview(ReadingBookmarkType.entries, isFoldOnLeft = false, isNightMode = true)
}

@Composable
private fun PageRibbonPreview(slots: List<ReadingBookmarkType>, isFoldOnLeft: Boolean, isNightMode: Boolean) {
  val bookmarks = slots.map { PageReadingBookmark(it, 77, Instant.fromEpochMilliseconds(0)) }
  QuranTheme {
    PageRibbon(
      state = PageBookmarkState.Loaded(
        target = ReadingBookmarkTarget.Page(77),
        bookmarks = AyahMenuReadingBookmarks(bookmarks.first(), true, bookmarks.drop(1).toImmutableList()),
        bookmarksHere = bookmarks.toImmutableList(),
        locationResolver = { _, _ -> null },
        eventSink = {}
      ),
      space = with(LocalDensity.current) {
        PageRibbonSpace(
          isFoldOnLeft = isFoldOnLeft,
          hasFacingPage = false,
          margin = 6.dp.roundToPx(),
          labelStart = 11.dp.roundToPx(),
          labelTop = 46.dp.roundToPx(),
          textTop = 86.dp.roundToPx()
        )
      },
      isNightMode = isNightMode,
      onMoveLabel = {}
    )
  }
}
