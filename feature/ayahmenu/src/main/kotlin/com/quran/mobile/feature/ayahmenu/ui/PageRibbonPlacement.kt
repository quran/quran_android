package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntRect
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

/** [cameras] are where the screen has them, in pixels from the fold and from the top of the page. */
internal fun pageRibbonPlacement(
  space: PageRibbonSpace,
  cameras: List<IntRect>,
  density: Density
): PageRibbonPlacement = with(density) {
  val placement = place(
    space,
    // a phone's rounded corner would cut a ribbon right at the edge
    foldGap = if (space.hasFacingPage) 6.dp else 14.dp,
    narrowFoldGap = 4.dp,
    minLengthAboveLabels = 36.dp
  )
  val camera = cameras.firstOrNull {
    it.top.toDp() < placement.length &&
        it.left.toDp() < placement.foldGap + PageRibbonWidth && it.right.toDp() > placement.foldGap
  } ?: return placement

  val pastCamera = camera.right.toDp() + 4.dp
  place(space, foldGap = pastCamera, narrowFoldGap = pastCamera, minLengthAboveLabels = 24.dp)
    // the margin beside the text may end before that
    .takeIf { it.foldGap >= pastCamera } ?: placement
}

/** Turns a place on the page into one measured from its fold. */
internal fun IntRect.fromFold(isFoldOnLeft: Boolean, pageWidth: Int): IntRect =
  if (isFoldOnLeft) this else IntRect(pageWidth - right, top, pageWidth - left, bottom)

private fun Density.place(
  space: PageRibbonSpace,
  foldGap: Dp,
  narrowFoldGap: Dp,
  minLengthAboveLabels: Dp
): PageRibbonPlacement {
  val margin = space.margin.toDp()
  val labelTop = space.labelTop.toDp()
  val textTop = space.textTop.toDp()
  fun touchWidth(gap: Dp) = max(TouchSize, gap + PageRibbonWidth + 16.dp)

  return when {
    // beside the text
    margin >= PageRibbonWidth + 10.dp -> PageRibbonPlacement(
      foldGap = min(foldGap, margin - PageRibbonWidth - 4.dp),
      length = 120.dp,
      tipLength = 14.dp,
      touchSize = DpSize(min(touchWidth(foldGap), margin), 126.dp)
    )
    // above the labels
    labelTop >= minLengthAboveLabels + 2.dp -> {
      val length = min(min(labelTop - 2.dp, textTop - 3.dp), 72.dp)
      PageRibbonPlacement(
        foldGap = foldGap,
        length = length,
        tipLength = TipLength,
        touchSize = DpSize(touchWidth(foldGap), min(max(TouchSize, length + 6.dp), textTop))
      )
    }
    // beside the label, which moves over
    else -> PageRibbonPlacement(
      foldGap = narrowFoldGap,
      length = (textTop - 3.dp).coerceIn(20.dp, 36.dp),
      tipLength = TipLength,
      touchSize = DpSize(touchWidth(narrowFoldGap), min(TouchSize, textTop)),
      labelShift = space.labelStart
        ?.let { (narrowFoldGap + PageRibbonWidth + 8.dp - it.toDp()).coerceAtLeast(0.dp) }
        ?: 0.dp
    )
  }
}
