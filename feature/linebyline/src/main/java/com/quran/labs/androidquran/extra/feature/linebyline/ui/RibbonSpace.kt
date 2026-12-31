package com.quran.labs.androidquran.extra.feature.linebyline.ui

import androidx.compose.ui.geometry.Rect
import com.quran.page.common.ribbon.PageRibbonSpace
import kotlin.math.roundToInt

// as shares of the width of the lines, measured on every 1441 page
private const val LineSideMarginRatio = 0.016f
private const val OverlappingLineTopMarginRatio = 0.02f

/** [labels] and [lines] are in pixels on the page. */
internal fun pageRibbonSpace(
  labels: Rect?,
  lines: Rect,
  pageWidth: Int,
  isFoldOnLeft: Boolean,
  hasFacingPage: Boolean,
  hasMargin: Boolean,
  doLinesOverlap: Boolean
): PageRibbonSpace {
  fun fromFold(bounds: Rect) = if (isFoldOnLeft) bounds.left else pageWidth - bounds.right

  val textTop = lines.top + if (doLinesOverlap) lines.width * OverlappingLineTopMarginRatio else 0f
  return PageRibbonSpace(
    isFoldOnLeft = isFoldOnLeft,
    hasFacingPage = hasFacingPage,
    margin = if (hasMargin) (fromFold(lines) + lines.width * LineSideMarginRatio).roundToInt() else 0,
    labelStart = labels?.let { fromFold(it).roundToInt() },
    labelTop = (labels?.top ?: textTop).roundToInt(),
    textTop = textTop.roundToInt()
  )
}
