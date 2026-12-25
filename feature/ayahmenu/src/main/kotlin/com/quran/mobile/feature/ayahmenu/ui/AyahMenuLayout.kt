package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.model.selection.SelectionIndicator.SelectedItemPosition
import com.quran.data.model.selection.SelectionIndicator.SelectedPointPosition
import kotlin.math.roundToInt

@Composable
internal fun AyahMenuLayout(
  position: SelectionIndicator,
  modifier: Modifier = Modifier,
  content: @Composable () -> Unit
) {
  val currentPosition = rememberUpdatedState(position)
  val insets = WindowInsets.safeDrawing
  Layout(
    modifier = modifier.fillMaxSize(),
    content = { MenuTouchBounds(content) }
  ) { measurables, constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val margin = 8.dp.roundToPx()
    val left = (insets.getLeft(this, layoutDirection) + margin).coerceAtMost(width)
    val top = (insets.getTop(this) + margin).coerceAtMost(height)
    val safeArea = IntRect(
      left, top,
      (width - insets.getRight(this, layoutDirection) - margin).coerceAtLeast(left),
      (height - insets.getBottom(this) - margin).coerceAtLeast(top)
    )
    val menu = measurables.single().measure(
      Constraints(maxWidth = minOf(320.dp.roundToPx(), safeArea.width), maxHeight = safeArea.height)
    )
    val size = IntSize(menu.width, menu.height)
    val gap = 4.dp.roundToPx()
    layout(width, height) {
      val offset = ayahMenuOffset(currentPosition.value, safeArea, size, gap)
      if (offset != null) menu.place(offset)
    }
  }
}

@Composable
private fun MenuTouchBounds(content: @Composable () -> Unit) {
  val configuration = LocalViewConfiguration.current
  val exactBounds = remember(configuration) {
    object : ViewConfiguration by configuration {
      override val minimumTouchTargetSize = DpSize.Zero
    }
  }
  // Clip expanded button targets at the menu edge, including when the menu itself is small.
  CompositionLocalProvider(LocalViewConfiguration provides exactBounds) {
    Box(Modifier.clipToBounds().pointerInput(Unit) {}) {
      CompositionLocalProvider(LocalViewConfiguration provides configuration, content = content)
    }
  }
}

internal fun ayahMenuOffset(
  position: SelectionIndicator,
  safeArea: IntRect,
  menuSize: IntSize,
  gap: Int
): IntOffset? {
  val centerX: Float
  val xScroll: Float
  val top: Float
  val bottom: Float
  when (position) {
    is SelectedItemPosition -> {
      val first = position.firstItem
      val last = position.lastItem
      centerX = (minOf(first.left, last.left) + maxOf(first.right, last.right)) / 2
      xScroll = position.xScroll
      top = minOf(first.top, last.top) + position.yScroll
      bottom = maxOf(first.bottom, last.bottom) + position.yScroll
    }
    is SelectedPointPosition -> {
      centerX = position.x
      xScroll = position.xScroll
      top = position.y + position.yScroll
      bottom = top
    }
    SelectionIndicator.None, SelectionIndicator.ScrollOnly -> return null
  }

  val below = (bottom + gap).roundToInt()
  val above = (top - gap).roundToInt()
  val roomBelow = safeArea.bottom - below
  val roomAbove = above - safeArea.top
  val x = (centerX - menuSize.width / 2f).roundToInt()
    .coerceIn(safeArea.left, safeArea.right - menuSize.width)
  val y = when {
    roomBelow >= menuSize.height -> below
    roomAbove >= menuSize.height -> above - menuSize.height
    roomBelow >= roomAbove -> safeArea.bottom - menuSize.height
    else -> safeArea.top
  }
  return IntOffset(x + xScroll.roundToInt(), y)
}
