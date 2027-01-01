package com.quran.labs.androidquran.common.ui.core

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class HighlightOutlineTest {

  @Test
  fun singleLineIsOneRoundedRectangleInsetByVerseInset() {
    val outlines = outlines(listOf(Rect(100f, 0f, 300f, 50f)))

    assertThat(outlines).containsExactly(
      HighlightOutline(
        corners = listOf(
          Offset(101f, 1f),
          Offset(299f, 1f),
          Offset(299f, 49f),
          Offset(101f, 49f)
        ),
        cornerRadius = 10f
      )
    )
  }

  @Test
  fun verseStartingMidLineJoinsNextLineIntoOneOutline() {
    val outlines = outlines(
      listOf(
        Rect(0f, 0f, 300f, 50f),
        Rect(100f, 50f, 400f, 100f)
      )
    )

    assertThat(outlines.map { it.corners }).containsExactly(
      listOf(
        Offset(1f, 1f),
        Offset(299f, 1f),
        Offset(299f, 50f),
        Offset(399f, 50f),
        Offset(399f, 99f),
        Offset(101f, 99f),
        Offset(101f, 50f),
        Offset(1f, 50f)
      )
    )
  }

  @Test
  fun fullMiddleLineKeepsOnlyStepCorners() {
    val outlines = outlines(
      listOf(
        Rect(0f, 0f, 300f, 50f),
        Rect(0f, 50f, 400f, 100f),
        Rect(100f, 100f, 400f, 150f)
      )
    )

    assertThat(outlines.map { it.corners }).containsExactly(
      listOf(
        Offset(1f, 1f),
        Offset(299f, 1f),
        Offset(299f, 50f),
        Offset(399f, 50f),
        Offset(399f, 149f),
        Offset(101f, 149f),
        Offset(101f, 100f),
        Offset(1f, 100f)
      )
    )
  }

  @Test
  fun linesThatDoNotOverlapStaySeparate() {
    val outlines = outlines(
      listOf(
        Rect(0f, 0f, 100f, 50f),
        Rect(200f, 50f, 400f, 100f)
      )
    )

    assertThat(outlines.map { it.corners.size }).containsExactly(4, 4)
  }

  @Test
  fun linesOverlappingLessThanTwoCornersStaySeparate() {
    val outlines = outlines(
      listOf(
        Rect(0f, 0f, 110f, 50f),
        Rect(100f, 50f, 400f, 100f)
      )
    )

    assertThat(outlines.map { it.corners.size }).containsExactly(4, 4)
  }

  @Test
  fun linesThatDoNotTouchVerticallyStaySeparate() {
    val outlines = outlines(
      listOf(
        Rect(0f, 0f, 400f, 50f),
        Rect(0f, 70f, 400f, 120f)
      )
    )

    assertThat(outlines.map { it.corners.size }).containsExactly(4, 4)
  }

  @Test
  fun linesAreOrderedTopToBottom() {
    val lines = listOf(
      Rect(100f, 50f, 400f, 100f),
      Rect(0f, 0f, 300f, 50f)
    )

    assertThat(outlines(lines)).isEqualTo(outlines(lines.reversed()))
  }

  @Test
  fun centeredLinesSteppingInwardOnBothSidesMergeCleanly() {
    val outlines = outlines(
      listOf(
        Rect(50f, 0f, 350f, 50f),
        Rect(100f, 50f, 300f, 100f)
      )
    )

    assertThat(outlines.map { it.corners }).containsExactly(
      listOf(
        Offset(51f, 1f),
        Offset(349f, 1f),
        Offset(349f, 50f),
        Offset(299f, 50f),
        Offset(299f, 99f),
        Offset(101f, 99f),
        Offset(101f, 50f),
        Offset(51f, 50f)
      )
    )
  }

  @Test
  fun narrowRectDoesNotInvertWhenSmallerThanInset() {
    val outlines = HighlightOutline.outlines(
      lineRects = listOf(Rect(10f, 0f, 12f, 50f)),
      insetX = 3f,
      insetY = 1f
    )

    assertThat(outlines).hasSize(1)
    val corners = outlines.single().corners
    assertThat(corners.minOf { it.x }).isEqualTo(10f)
    assertThat(corners.maxOf { it.x }).isEqualTo(12f)
  }

  @Test
  fun emptyRectsAreIgnored() {
    val outlines = outlines(listOf(Rect.Zero, Rect(10f, 10f, 10f, 50f)))
    assertThat(outlines).isEmpty()
  }

  @Test
  fun nearlyAlignedDriftingEdgesPreserveAxisAlignedRightAngles() {
    // Reproduces Naskh selection drift where consecutive lines end at 1080, 1080.3815, 1080.5917.
    val outlines = HighlightOutline.outlines(
      lineRects = listOf(
        Rect(200f, 0f, 1080f, 132f),
        Rect(0f, 132f, 1080.3815f, 264f),
        Rect(0f, 264f, 1080.5917f, 396f)
      ),
      insetX = 3f,
      insetY = 3f
    )

    assertThat(outlines).hasSize(1)
    val corners = outlines.single().corners
    for (index in corners.indices) {
      val current = corners[index]
      val next = corners[(index + 1) % corners.size]
      val isAxisAligned = current.x == next.x || current.y == next.y
      assertThat(isAxisAligned).isTrue()
    }
    assertThat(corners.maxOf { it.x }).isAtMost(1080.5917f - 3f)
  }

  private fun outlines(lineRects: List<Rect>): List<HighlightOutline> {
    return HighlightOutline.outlines(lineRects = lineRects, insetX = 1f, insetY = 1f)
  }
}
