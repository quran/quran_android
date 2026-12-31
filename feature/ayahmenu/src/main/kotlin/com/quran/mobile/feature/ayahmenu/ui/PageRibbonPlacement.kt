package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.coerceIn
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import androidx.compose.ui.unit.min
import com.quran.page.common.ribbon.PageRibbonSpace

internal data class PageRibbonPlacement(
  val foldGap: Dp,
  val length: Dp,
  val tipLength: Dp,
  val touchSize: DpSize,
  val labelShift: Dp = 0.dp
)

internal val PageRibbonWidth = 16.dp
private val TouchSize = 48.dp
private val TipLength = 7.dp

internal fun pageRibbonPlacement(space: PageRibbonSpace, density: Density): PageRibbonPlacement = with(density) {
  val margin = space.margin.toDp()
  val labelTop = space.labelTop.toDp()
  val textTop = space.textTop.toDp()
  // a phone's rounded corner would cut a ribbon right at the edge
  val foldGap = if (space.hasFacingPage) 6.dp else 14.dp

  when {
    // beside the text
    margin >= PageRibbonWidth + 10.dp -> PageRibbonPlacement(
      foldGap = min(foldGap, margin - PageRibbonWidth - 4.dp),
      length = 120.dp,
      tipLength = 14.dp,
      touchSize = DpSize(min(TouchSize, margin), 126.dp)
    )
    // above the labels
    labelTop >= 38.dp -> PageRibbonPlacement(
      foldGap = foldGap,
      length = min(min(labelTop - 2.dp, textTop - 3.dp), 72.dp),
      tipLength = TipLength,
      touchSize = DpSize(TouchSize, min(max(TouchSize, labelTop + 4.dp), textTop))
    )
    // beside the label, which moves over
    else -> PageRibbonPlacement(
      foldGap = 4.dp,
      length = (textTop - 3.dp).coerceIn(20.dp, 36.dp),
      tipLength = TipLength,
      touchSize = DpSize(TouchSize, min(TouchSize, textTop)),
      labelShift = space.labelStart
        ?.let { (4.dp + PageRibbonWidth + 8.dp - it.toDp()).coerceAtLeast(0.dp) }
        ?: 0.dp
    )
  }
}
