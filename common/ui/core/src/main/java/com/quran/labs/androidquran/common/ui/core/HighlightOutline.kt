package com.quran.labs.androidquran.common.ui.core

import android.graphics.RectF
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan
import android.graphics.Path as AndroidPath

/**
 * Computes rounded rectilinear outlines for multi-line Quran ayah and word highlights.
 *
 * Consecutive line rectangles that touch vertically and overlap horizontally enough to fit both
 * inner/outer corners are merged into a single clockwise polygon outline; disconnected or barely
 * overlapping rectangles remain separate outlines.
 */
data class HighlightOutline(
  val corners: List<Offset>,
  val cornerRadius: Float
) {
  companion object {
    /** Keeps neighboring verses in different colors visibly apart. */
    val VerseInsetHorizontal = 1.dp
    val VerseInsetVertical = 1.dp

    /** Keeps a word highlight visually nested inside the verse highlight it may sit on. */
    val WordInsetHorizontal = 1.5.dp
    val WordInsetVertical = 3.dp

    /** Corner radius relative to the shortest line height in the highlight. */
    const val CornerRadiusRatio = 0.2f

    private const val Tolerance = 0.5f
    private const val PointCloseTolerance = 0.01f

    fun outlines(
      lineRects: List<Rect>,
      insetX: Float,
      insetY: Float
    ): List<HighlightOutline> {
      val rects = lineRects
        .filter { !it.isEmpty }
        .sortedBy { it.top }
      val lineHeight = rects.minOfOrNull { it.height } ?: return emptyList()

      val cornerRadius = lineHeight * CornerRadiusRatio
      val minimumOverlap = 2f * (cornerRadius + insetX)
      return connectedGroups(rects, minimumOverlap).mapNotNull { group ->
        val corners = cornersOf(group, insetX, insetY)
        if (corners.size >= 3) {
          HighlightOutline(corners = corners, cornerRadius = cornerRadius)
        } else {
          null
        }
      }
    }

    /** Joins consecutive lines only when they touch vertically and overlap enough to fit both corners. */
    private fun connectedGroups(rects: List<Rect>, minimumOverlap: Float): List<List<Rect>> {
      val groups = mutableListOf<MutableList<Rect>>()
      for (rect in rects) {
        val previous = groups.lastOrNull()?.lastOrNull()
        if (previous != null &&
          abs(previous.bottom - rect.top) <= Tolerance &&
          min(previous.right, rect.right) - max(previous.left, rect.left) >= minimumOverlap
        ) {
          groups.last().add(rect)
        } else {
          groups.add(mutableListOf(rect))
        }
      }
      return groups
    }

    private data class Row(val left: Float, val right: Float, val top: Float, val bottom: Float)

    /** Walks down the right side and back up the left side of the stacked lines, clockwise. */
    private fun cornersOf(group: List<Rect>, insetX: Float, insetY: Float): List<Offset> {
      val rows = snapNearlyAlignedEdges(
        group.mapIndexed { index, rect ->
          val effectiveInsetX = if (rect.width > 2f * insetX) insetX else 0f
          val effectiveInsetY = if (rect.height > 2f * insetY) insetY else 0f
          val top = if (index == 0) rect.top + effectiveInsetY else rect.top
          val bottom = if (index == group.lastIndex) rect.bottom - effectiveInsetY else rect.bottom
          Row(
            left = rect.left + effectiveInsetX,
            right = rect.right - effectiveInsetX,
            top = top,
            bottom = bottom
          )
        }
      )

      val points = mutableListOf(
        Offset(rows[0].left, rows[0].top),
        Offset(rows[0].right, rows[0].top)
      )
      for (index in rows.indices) {
        val bottom = if (index == rows.lastIndex) rows[index].bottom else rows[index + 1].top
        points.add(Offset(rows[index].right, bottom))
        if (index < rows.lastIndex) {
          points.add(Offset(rows[index + 1].right, bottom))
        }
      }
      for (index in rows.indices.reversed()) {
        val bottom = if (index == rows.lastIndex) rows[index].bottom else rows[index + 1].top
        points.add(Offset(rows[index].left, bottom))
        points.add(Offset(rows[index].left, rows[index].top))
      }
      return removeRedundantCorners(points)
    }

    /**
     * Snaps consecutive row edges that differ by less than [Tolerance] so collinear edges collapse
     * cleanly in pairs while larger steps remain exact 90-degree turns.
     */
    private fun snapNearlyAlignedEdges(rows: List<Row>): List<Row> {
      if (rows.size <= 1) return rows
      val snapped = ArrayList<Row>(rows.size)
      snapped.add(rows[0])
      for (index in 1 until rows.size) {
        val previous = snapped[index - 1]
        val current = rows[index]
        val left = if (abs(current.left - previous.left) < Tolerance) previous.left else current.left
        val right = if (abs(current.right - previous.right) < Tolerance) previous.right else current.right
        snapped.add(current.copy(left = left, right = right))
      }
      return snapped
    }

    /** Drops repeated points and points in the middle of a straight edge. */
    private fun removeRedundantCorners(points: List<Offset>): List<Offset> {
      val result = mutableListOf<Offset>()
      for (point in points) {
        val last = result.lastOrNull()
        if (last == null || !last.isCloseTo(point)) {
          result.add(point)
        }
      }
      while (result.size > 1 && result.first().isCloseTo(result.last())) {
        result.removeAt(result.lastIndex)
      }

      var index = 0
      while (result.size > 3 && index < result.size) {
        val previous = result[(index - 1 + result.size) % result.size]
        val current = result[index]
        val next = result[(index + 1) % result.size]
        val isVertical =
          abs(previous.x - current.x) < PointCloseTolerance &&
            abs(current.x - next.x) < PointCloseTolerance
        val isHorizontal =
          abs(previous.y - current.y) < PointCloseTolerance &&
            abs(current.y - next.y) < PointCloseTolerance
        if (isVertical || isHorizontal) {
          result.removeAt(index)
          index = 0
        } else {
          index++
        }
      }
      return result
    }

    private fun Offset.isCloseTo(other: Offset): Boolean {
      return abs(x - other.x) < PointCloseTolerance && abs(y - other.y) < PointCloseTolerance
    }
  }
}

/** Appends all [outlines] to this Compose [Path] as rounded rectilinear polygons. */
fun Path.addHighlightOutlines(outlines: List<HighlightOutline>) {
  for (outline in outlines) {
    addRoundedPolygon(outline.corners, outline.cornerRadius)
  }
}

/**
 * Appends a closed polygon with every convex and concave corner rounded by a tangent circular arc
 * whose tangent length is clamped to half of each adjacent edge.
 */
fun Path.addRoundedPolygon(corners: List<Offset>, cornerRadius: Float) {
  forEachRoundedSegment(
    corners = corners,
    cornerRadius = cornerRadius,
    onMoveTo = { x, y -> moveTo(x, y) },
    onLineTo = { x, y -> lineTo(x, y) },
    onArcTo = { left, top, right, bottom, startAngle, sweepAngle ->
      arcTo(
        rect = Rect(left = left, top = top, right = right, bottom = bottom),
        startAngleDegrees = startAngle,
        sweepAngleDegrees = sweepAngle,
        forceMoveTo = false
      )
    },
    onClose = { close() }
  )
}

/** Appends all [outlines] to this Android [AndroidPath] as rounded rectilinear polygons. */
fun AndroidPath.addHighlightOutlines(
  outlines: List<HighlightOutline>,
  oval: RectF = RectF()
) {
  for (outline in outlines) {
    addRoundedPolygon(outline.corners, outline.cornerRadius, oval)
  }
}

/**
 * Appends a closed polygon with every convex and concave corner rounded by a tangent circular arc
 * whose tangent length is clamped to half of each adjacent edge.
 */
fun AndroidPath.addRoundedPolygon(
  corners: List<Offset>,
  cornerRadius: Float,
  oval: RectF = RectF()
) {
  forEachRoundedSegment(
    corners = corners,
    cornerRadius = cornerRadius,
    onMoveTo = { x, y -> moveTo(x, y) },
    onLineTo = { x, y -> lineTo(x, y) },
    onArcTo = { left, top, right, bottom, startAngle, sweepAngle ->
      oval.set(left, top, right, bottom)
      arcTo(oval, startAngle, sweepAngle, false)
    },
    onClose = { close() }
  )
}

private inline fun forEachRoundedSegment(
  corners: List<Offset>,
  cornerRadius: Float,
  onMoveTo: (x: Float, y: Float) -> Unit,
  onLineTo: (x: Float, y: Float) -> Unit,
  onArcTo: (
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    startAngleDegrees: Float,
    sweepAngleDegrees: Float
  ) -> Unit,
  onClose: () -> Unit
) {
  if (corners.size < 3) return

  val count = corners.size
  val start = midpoint(corners[count - 1], corners[0])
  onMoveTo(start.x, start.y)

  for (index in corners.indices) {
    val previous = corners[(index - 1 + count) % count]
    val corner = corners[index]
    val next = corners[(index + 1) % count]

    val inDx = corner.x - previous.x
    val inDy = corner.y - previous.y
    val inLength = hypot(inDx, inDy)

    val outDx = next.x - corner.x
    val outDy = next.y - corner.y
    val outLength = hypot(outDx, outDy)

    if (cornerRadius <= 0f || inLength == 0f || outLength == 0f) {
      onLineTo(corner.x, corner.y)
      continue
    }

    val uInX = inDx / inLength
    val uInY = inDy / inLength
    val uOutX = outDx / outLength
    val uOutY = outDy / outLength

    val dot = (uInX * uOutX + uInY * uOutY).coerceIn(-1f, 1f)
    val cross = uInX * uOutY - uInY * uOutX
    val theta = atan2(cross.toDouble(), dot.toDouble())
    val absTheta = abs(theta)
    if (absTheta < 1e-4 || abs(absTheta - PI) < 1e-4) {
      onLineTo(corner.x, corner.y)
      continue
    }

    val tanHalfTheta = tan(absTheta / 2.0).toFloat()
    val maxTangent = min(inLength / 2f, outLength / 2f)
    val tangent = min(cornerRadius * tanHalfTheta, maxTangent)
    val radius = tangent / tanHalfTheta
    if (radius <= 0f || tangent <= 0f) {
      onLineTo(corner.x, corner.y)
      continue
    }

    val startX = corner.x - uInX * tangent
    val startY = corner.y - uInY * tangent

    // Unit normal perpendicular to uIn pointing toward the center of the turn.
    val normalX = if (theta > 0.0) -uInY else uInY
    val normalY = if (theta > 0.0) uInX else -uInX

    val centerX = startX + normalX * radius
    val centerY = startY + normalY * radius

    // Vector from center to the arc's start point is -normal * radius.
    val startAngle = Math.toDegrees(atan2((-normalY).toDouble(), (-normalX).toDouble())).toFloat()
    val sweepAngle = Math.toDegrees(theta).toFloat()

    onArcTo(
      centerX - radius,
      centerY - radius,
      centerX + radius,
      centerY + radius,
      startAngle,
      sweepAngle
    )
  }

  onClose()
}

private fun midpoint(a: Offset, b: Offset): Offset {
  return Offset((a.x + b.x) / 2f, (a.y + b.y) / 2f)
}
