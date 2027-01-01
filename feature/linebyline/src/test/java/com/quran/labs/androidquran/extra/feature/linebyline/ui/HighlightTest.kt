package com.quran.labs.androidquran.extra.feature.linebyline.ui

import android.graphics.Region
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.common.ui.core.HighlightOutline
import com.quran.labs.androidquran.common.ui.core.addHighlightOutlines
import com.quran.labs.androidquran.common.ui.core.addRoundedPolygon
import com.quran.mobile.linebyline.data.dao.AyahHighlight
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class HighlightTest {

  @Test
  fun pathFollowsStepBetweenLinesAndRoundsOuterAndInnerCorners() {
    val outlines = HighlightOutline.outlines(
      lineRects = listOf(
        Rect(0f, 0f, 300f, 50f),
        Rect(100f, 50f, 400f, 100f)
      ),
      insetX = 1f,
      insetY = 1f
    )
    val path = Path().apply { addHighlightOutlines(outlines) }
    val region = Region().apply {
      setPath(path.asAndroidPath(), Region(0, 0, 500, 200))
    }

    assertThat(region.contains(200, 50)).isTrue()
    assertThat(region.contains(350, 25)).isFalse()
    assertThat(region.contains(50, 75)).isFalse()
    // Outer top-left corner at (1, 1) with radius 10 is rounded away
    assertThat(region.contains(2, 2)).isFalse()
    // Concave inner corner at (299, 50) fills inward toward (300, 49)
    assertThat(region.contains(300, 49)).isTrue()
  }

  @Test
  fun wordUsesWordInset() {
    val outlines = HighlightOutline.outlines(
      lineRects = listOf(Rect(0f, 0f, 60f, 50f)),
      insetX = 1.5f,
      insetY = 3f
    )
    val path = Path().apply { addHighlightOutlines(outlines) }
    val bounds = path.getBounds()

    assertThat(bounds.left).isWithin(0.01f).of(1.5f)
    assertThat(bounds.top).isWithin(0.01f).of(3f)
    assertThat(bounds.right).isWithin(0.01f).of(58.5f)
    assertThat(bounds.bottom).isWithin(0.01f).of(47f)
  }

  @Test
  fun computeLineRectsMergesSpansOnSameLineAndTouchesConsecutiveLines() {
    val highlights = listOf(
      ayahHighlight(lineId = 2, left = 0.5f, right = 1.0f, ayah = 1),
      ayahHighlight(lineId = 2, left = 0.0f, right = 0.5f, ayah = 2),
      ayahHighlight(lineId = 3, left = 0.3f, right = 1.0f, ayah = 2)
    )

    val rects = computeLineRects(
      highlights = highlights,
      width = 1000f,
      height = 1600f,
      lineRatio = 174f / 1080f
    )

    assertThat(rects).hasSize(2)
    assertThat(rects[0].left).isWithin(0.01f).of(0f)
    assertThat(rects[0].right).isWithin(0.01f).of(1000f)
    assertThat(rects[1].left).isWithin(0.01f).of(300f)
    assertThat(rects[1].right).isWithin(0.01f).of(1000f)
    assertThat(rects[0].bottom).isWithin(0.01f).of(rects[1].top)
  }

  @Test
  fun computeLineRectsCentersFirstAndLastLinesOnRenderedNaskhBitmapsAtNonNativeAspectRatio() {
    val highlights = listOf(
      ayahHighlight(lineId = 0, left = 0.2f, right = 1.0f),
      ayahHighlight(lineId = 1, left = 0.0f, right = 1.0f),
      ayahHighlight(lineId = 14, left = 0.0f, right = 0.8f)
    )

    val rects = computeLineRects(
      highlights = highlights,
      width = 1342f,
      height = 2469f,
      lineRatio = 148f / 1342f
    )

    assertThat(rects).hasSize(3)
    // First bitmap is drawn at y=0..148 (center 74), last at y=2321..2469 (center 2395).
    assertThat(rects[0].center.y).isWithin(0.01f).of(74f)
    assertThat(rects[2].center.y).isWithin(0.01f).of(2395f)
    // Consecutive lines still touch seamlessly for multi-line highlight merging.
    assertThat(rects[0].bottom).isWithin(0.01f).of(rects[1].top)
    // Lines ending at right = 1.0 stay aligned at exact page width with no ceil drift.
    assertThat(rects[0].right).isEqualTo(1342f)
    assertThat(rects[1].right).isEqualTo(1342f)
  }

  @Test
  fun pathDoesNotProtrudePastPageEdgeOnNearlyAlignedDriftingEdges() {
    val outlines = HighlightOutline.outlines(
      lineRects = listOf(
        Rect(200f, 0f, 1080f, 132f),
        Rect(0f, 132f, 1080.3815f, 264f),
        Rect(0f, 264f, 1080.5917f, 396f)
      ),
      insetX = 3f,
      insetY = 3f
    )
    val path = Path().apply { addHighlightOutlines(outlines) }
    val bounds = path.getBounds()

    assertThat(bounds.right).isAtMost(1080.5917f - 3f + 0.01f)
    assertThat(bounds.left).isAtLeast(3f - 0.01f)
  }

  @Test
  fun addRoundedPolygonHandlesNearlyCollinearJointWithoutProtrusion() {
    val path = Path().apply {
      addRoundedPolygon(
        corners = listOf(
          Offset(0f, 0f),
          Offset(1077f, 0f),
          Offset(1077.5917f, 264f),
          Offset(1077.5917f, 396f),
          Offset(0f, 396f)
        ),
        cornerRadius = 26f
      )
    }
    val bounds = path.getBounds()

    assertThat(bounds.right).isAtMost(1077.6f)
  }

  private fun ayahHighlight(
    lineId: Int,
    left: Float,
    right: Float,
    ayah: Int = 1
  ) = AyahHighlight(
    ayahId = ayah,
    page = 1,
    sura = 2,
    ayah = ayah,
    lineId = lineId,
    left = left,
    right = right
  )
}
