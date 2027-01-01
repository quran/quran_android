package com.quran.labs.androidquran.extra.feature.linebyline.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import com.quran.labs.androidquran.common.ui.core.HighlightOutline
import com.quran.labs.androidquran.common.ui.core.addHighlightOutlines
import com.quran.labs.androidquran.extra.feature.linebyline.model.HighlightType
import com.quran.mobile.linebyline.data.dao.AyahHighlight

private const val DefaultLineCount = 15

@Composable
fun Highlight(
  highlights: List<AyahHighlight>,
  highlightType: HighlightType,
  lineRatio: Float,
  color: Color
) {
  val path = remember { Path() }
  Canvas(modifier = Modifier.fillMaxSize()) {
    val lineRects = computeLineRects(
      highlights = highlights,
      width = size.width,
      height = size.height,
      lineRatio = lineRatio
    )
    if (lineRects.isEmpty()) return@Canvas

    val (insetX, insetY) = if (highlightType == HighlightType.AudioWord) {
      HighlightOutline.WordInsetHorizontal.toPx() to HighlightOutline.WordInsetVertical.toPx()
    } else {
      HighlightOutline.VerseInsetHorizontal.toPx() to HighlightOutline.VerseInsetVertical.toPx()
    }

    val outlines = HighlightOutline.outlines(
      lineRects = lineRects,
      insetX = insetX,
      insetY = insetY
    )
    if (outlines.isEmpty()) return@Canvas

    path.reset()
    path.addHighlightOutlines(outlines)
    drawPath(path = path, color = color)
  }
}

internal fun computeLineRects(
  highlights: List<AyahHighlight>,
  width: Float,
  height: Float,
  lineRatio: Float,
  lineCount: Int = DefaultLineCount
): List<Rect> {
  if (highlights.isEmpty() || width <= 0f || height <= 0f) return emptyList()

  // QuranLineLayout places each child and QuranLine offsets the bitmap inside the child so the
  // rendered bitmap for lineId always lands at y = (height - lineHeight) / (lineCount - 1) * lineId
  // regardless of allowOverlapOfLines. Center each contiguous highlight slot on that bitmap.
  val lineHeight = width * lineRatio
  val lastLineIndex = (lineCount - 1).coerceAtLeast(1).toFloat()
  val slotHeight = (height - lineHeight) / lastLineIndex
  if (slotHeight <= 0f) return emptyList()
  val yStart = (lineHeight - slotHeight) / 2f

  return highlights
    .groupBy { it.lineId }
    .toSortedMap()
    .mapNotNull { (lineId, lineSpans) ->
      val minLeft = lineSpans.minOf { it.left }
      val maxRight = lineSpans.maxOf { it.right }
      if (maxRight <= minLeft) return@mapNotNull null

      val x = minLeft * width
      val right = maxRight * width
      val y = yStart + slotHeight * lineId
      Rect(
        left = x,
        top = y,
        right = right,
        bottom = y + slotHeight
      )
    }
}
