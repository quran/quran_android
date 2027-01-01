package com.quran.labs.androidquran.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Region
import android.os.Build
import android.util.TypedValue
import android.util.TypedValue.COMPLEX_UNIT_DIP
import android.widget.ImageView
import androidx.compose.ui.geometry.Rect
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.quran.data.model.highlight.HighlightType
import com.quran.data.model.highlight.HighlightType.Mode.BACKGROUND
import com.quran.data.model.highlight.HighlightType.Mode.COLOR
import com.quran.data.model.highlight.HighlightType.Mode.HIDE
import com.quran.data.model.highlight.HighlightType.Mode.HIGHLIGHT
import com.quran.data.model.highlight.HighlightType.Mode.UNDERLAY
import com.quran.data.model.highlight.HighlightType.Mode.UNDERLINE
import com.quran.labs.androidquran.common.ui.core.HighlightOutline
import com.quran.labs.androidquran.common.ui.core.addHighlightOutlines
import com.quran.labs.androidquran.ui.helpers.AyahHighlight
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.SingleAyahHighlight
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.TransitionAyahHighlight
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import com.quran.page.common.draw.ImageDrawHelper
import java.util.SortedMap
import kotlin.math.abs
import kotlin.math.max

class HighlightsDrawer(
  private val ayahCoordinates: () -> AyahCoordinates?,
  private val highlightCoordinates: () -> Map<AyahHighlight, List<AyahBounds>>?,
  private val currentHighlights: () -> SortedMap<HighlightType, Set<AyahHighlight>>?,
  private val superOnDraw: (Canvas) -> Unit,
  private val isNightMode: () -> Boolean = { false },
  private vararg val highlightTypesFilter: HighlightType.Mode = HighlightType.Mode.entries.toTypedArray(),
) : ImageDrawHelper {

  // cached objects for onDraw
  private val scaledRect = RectF()
  private val underlineBounds = RectF()
  private val ovalRect = RectF()
  private val highlightPath = Path()
  private val mappedRects = mutableListOf<Rect>()
  private val alreadyHighlighted = mutableMapOf<HighlightType.Mode, MutableSet<AyahHighlight>>()

  // Singleton object so we can share the cache across all pages
  private object PaintCache {
    private val cache =
      mutableMapOf<Triple<HighlightType.Mode, /* @ColorRes */ Int, Boolean>, Paint>()

    fun getPaintForHighlightType(
      context: Context,
      type: HighlightType,
      isNightMode: Boolean
    ): Paint {
      val colorResId = if (isNightMode) type.nightColorResId else type.colorResId
      return cache.getOrPut(Triple(type.mode, colorResId, isNightMode)) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
          val color = ContextCompat.getColor(context, colorResId)
          when (type.mode) {
            COLOR -> this.colorFilter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_ATOP)
            UNDERLAY -> this.color = if (isNightMode) {
              ColorUtils.setAlphaComponent(color, NIGHT_UNDERLAY_ALPHA)
            } else {
              color
            }
            else -> this.color = color
          }
        }
      }
    }
  }

  private fun alreadyHighlightedContains(
    highlightType: HighlightType,
    highlight: AyahHighlight
  ): Boolean {
    val alreadyHighlighted = alreadyHighlighted.getOrElse(highlightType.mode) { emptySet() }
    if (highlight in alreadyHighlighted) {
      return true
    }
    if (highlight.isTransition()) {
      val transitionHighlight = highlight as TransitionAyahHighlight
      // if x -> y, either x or y is already highlighted, then we don't show the highlight
      return transitionHighlight.source in alreadyHighlighted
          || transitionHighlight.destination in alreadyHighlighted
    }
    return false
  }

  override fun draw(pageCoordinates: PageCoordinates, canvas: Canvas, image: ImageView) {
    val highlightCoordinates = highlightCoordinates() ?: return
    val glyphsCoords = ayahCoordinates()?.glyphCoordinates
    val ayahLineCoords = ayahCoordinates()?.ayahLineCoordinates
    val underlineRaiseRatio = ayahCoordinates()?.underlineRaiseRatio ?: 0f
    val currentHighlights = currentHighlights() ?: return

    alreadyHighlighted.clear()

    val density = image.resources.displayMetrics.density
    val verseInsetX = HighlightOutline.VerseInsetHorizontal.value * density
    val verseInsetY = HighlightOutline.VerseInsetVertical.value * density
    val wordInsetX = HighlightOutline.WordInsetHorizontal.value * density
    val wordInsetY = HighlightOutline.WordInsetVertical.value * density

    val filteredHighlights = currentHighlights.filterKeys { it.mode in highlightTypesFilter }

    for ((highlightType, highlights) in filteredHighlights) {
      val paint = PaintCache.getPaintForHighlightType(image.context, highlightType, isNightMode())

      // Merge multi-ayah drag selections into a single continuous rounded highlight.
      if (highlightType == HighlightTypes.SELECTION && highlights.size > 1) {
        mappedRects.clear()
        val drawn = mutableListOf<AyahHighlight>()
        for (highlight in highlights) {
          if (alreadyHighlightedContains(highlightType, highlight)) continue
          val ranges = rangesFor(highlight, highlightType, glyphsCoords, ayahLineCoords, highlightCoordinates)
          if (!ranges.isNullOrEmpty()) {
            appendMappedRects(ranges, image, mappedRects)
            drawn.add(highlight)
          }
        }
        if (mappedRects.isNotEmpty()) {
          val merged = mergeRowRects(mappedRects, mergeAllOnRow = drawn.size == highlights.size)
          drawRoundedRects(canvas, merged, verseInsetX, verseInsetY, paint)
          alreadyHighlighted.getOrPut(highlightType.mode) { mutableSetOf() }.addAll(drawn)
        }
        continue
      }

      for (highlight in highlights) {
        if (alreadyHighlightedContains(highlightType, highlight)) continue

        val rangesToDraw =
          rangesFor(highlight, highlightType, glyphsCoords, ayahLineCoords, highlightCoordinates)

        if (!rangesToDraw.isNullOrEmpty()) {
          when (highlightType.mode) {
            HIDE -> {
              for (bounds in rangesToDraw) {
                mapBounds(bounds, image, scaledRect)
                // Clip out the bounds to be hidden so they don't get drawn
                clipOutRect(canvas, scaledRect)
              }
            }

            COLOR -> {
              for (bounds in rangesToDraw) {
                mapBounds(bounds, image, scaledRect)
                // 1. save previously applied clips, and clip to just the bounds we want to colorize
                canvas.save()
                canvas.clipRect(scaledRect)
                // 2. save previously applied color filter, and draw this clipped part with the color we want
                val appliedFilter = image.colorFilter
                image.colorFilter = paint.colorFilter
                superOnDraw(canvas)
                // 3. restore state (previously applied color filter + previous canvas clips)
                image.colorFilter = appliedFilter
                canvas.restore()
                // 4. clip out the bounds we just colorized so it doesn't get drawn again
                clipOutRect(canvas, scaledRect)
              }
            }

            UNDERLINE -> {
              val underlineThickness = TypedValue.applyDimension(
                COMPLEX_UNIT_DIP, UNDERLINE_THICKNESS_DIPS, image.resources.displayMetrics
              )
              for (bounds in rangesToDraw) {
                underlineBounds.set(bounds)
                underlineBounds.top = underlineBounds.bottom - underlineBounds.height() * underlineRaiseRatio
                underlineBounds.bottom = underlineBounds.top + underlineThickness
                mapBounds(underlineBounds, image, scaledRect)
                val radius = scaledRect.height() / 2f
                canvas.drawRoundRect(scaledRect, radius, radius, paint)
              }
            }

            BACKGROUND -> {
              for (bounds in rangesToDraw) {
                mapBounds(bounds, image, scaledRect)
                canvas.drawRect(scaledRect, paint)
              }
            }

            UNDERLAY, HIGHLIGHT -> {
              mappedRects.clear()
              appendMappedRects(rangesToDraw, image, mappedRects)
              val merged = mergeRowRects(mappedRects, mergeAllOnRow = false)
              val isWord = highlight.isWordHighlight()
              val insetX = if (isWord) wordInsetX else verseInsetX
              val insetY = if (isWord) wordInsetY else verseInsetY
              drawRoundedRects(canvas, merged, insetX, insetY, paint)
            }
          }

          alreadyHighlighted.getOrPut(highlightType.mode) { mutableSetOf() }.add(highlight)
        }
      }
    }
  }

  private fun rangesFor(
    highlight: AyahHighlight,
    highlightType: HighlightType,
    glyphsCoords: com.quran.page.common.data.coordinates.PageGlyphsCoords?,
    ayahLineCoords: Map<String, List<AyahBounds>>?,
    highlightCoordinates: Map<AyahHighlight, List<AyahBounds>>
  ): List<RectF>? {
    val isUnderline = highlightType.mode == UNDERLINE
    return glyphsCoords?.takeIf { !highlightType.isTransitionAnimated }
      ?.getBounds(highlight.key, !isUnderline, highlightType.mode == BACKGROUND)
      ?: ayahLineCoords?.get(highlight.key)?.takeIf { isUnderline }?.map { it.bounds }
      ?: highlightCoordinates[highlight]?.map { it.bounds }
  }

  private fun mapBounds(bounds: RectF, image: ImageView, out: RectF) {
    image.imageMatrix.mapRect(out, bounds)
    out.offset(image.paddingLeft.toFloat(), image.paddingTop.toFloat())
  }

  private fun appendMappedRects(
    ranges: List<RectF>,
    image: ImageView,
    out: MutableList<Rect>
  ) {
    for (bounds in ranges) {
      mapBounds(bounds, image, scaledRect)
      if (!scaledRect.isEmpty) {
        out.add(Rect(scaledRect.left, scaledRect.top, scaledRect.right, scaledRect.bottom))
      }
    }
  }

  private fun drawRoundedRects(
    canvas: Canvas,
    rects: List<Rect>,
    insetX: Float,
    insetY: Float,
    paint: Paint
  ) {
    val outlines = HighlightOutline.outlines(rects, insetX = insetX, insetY = insetY)
    if (outlines.isEmpty()) return
    highlightPath.rewind()
    highlightPath.addHighlightOutlines(outlines, ovalRect)
    canvas.drawPath(highlightPath, paint)
  }

  private fun AyahHighlight.isWordHighlight(): Boolean {
    return this is SingleAyahHighlight && key.count { it == ':' } == 2
  }

  private fun clipOutRect(canvas: Canvas, rect: RectF) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      canvas.clipOutRect(rect)
    } else {
      canvas.clipRect(rect, Region.Op.DIFFERENCE)
    }
  }

  companion object {
    private const val UNDERLINE_THICKNESS_DIPS = 3f // dp
    private const val NIGHT_UNDERLAY_ALPHA = 0x66
    private const val ROW_ALIGNMENT_TOLERANCE = 0.5f

    /**
     * Merges rectangles that share the same horizontal row. When [mergeAllOnRow] is true (e.g., for
     * contiguous multi-ayah selections), all spans on the row become one continuous span; otherwise
     * only horizontally touching/overlapping spans (such as split transition rects) are merged.
     */
    internal fun mergeRowRects(rects: List<Rect>, mergeAllOnRow: Boolean): List<Rect> {
      if (rects.size <= 1) return rects
      val sorted = rects.sortedWith(compareBy<Rect>({ it.top }, { it.left }))
      val rows = mutableListOf<MutableList<Rect>>()
      for (rect in sorted) {
        val row = rows.lastOrNull()
        val anchor = row?.firstOrNull()
        if (anchor != null &&
          abs(anchor.top - rect.top) <= ROW_ALIGNMENT_TOLERANCE &&
          abs(anchor.bottom - rect.bottom) <= ROW_ALIGNMENT_TOLERANCE
        ) {
          row.add(rect)
        } else {
          rows.add(mutableListOf(rect))
        }
      }

      val result = ArrayList<Rect>(rows.size)
      for (row in rows) {
        if (row.size == 1) {
          result.add(row[0])
          continue
        }
        val top = row.minOf { it.top }
        val bottom = row.maxOf { it.bottom }
        if (mergeAllOnRow) {
          result.add(Rect(row.minOf { it.left }, top, row.maxOf { it.right }, bottom))
        } else {
          var currentLeft = row[0].left
          var currentRight = row[0].right
          for (i in 1 until row.size) {
            val next = row[i]
            if (next.left <= currentRight + ROW_ALIGNMENT_TOLERANCE) {
              currentRight = max(currentRight, next.right)
            } else {
              result.add(Rect(currentLeft, top, currentRight, bottom))
              currentLeft = next.left
              currentRight = next.right
            }
          }
          result.add(Rect(currentLeft, top, currentRight, bottom))
        }
      }
      return result
    }
  }
}
