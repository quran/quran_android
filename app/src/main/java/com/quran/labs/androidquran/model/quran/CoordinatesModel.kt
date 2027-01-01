package com.quran.labs.androidquran.model.quran

import android.graphics.RectF
import androidx.core.graphics.plus
import com.quran.data.di.ActivityScope
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.data.AyahInfoDatabaseProvider
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import dev.zacsweers.metro.Inject
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlin.math.abs

@ActivityScope
class CoordinatesModel @Inject internal constructor(
  private val ayahInfoDatabaseProvider: AyahInfoDatabaseProvider,
  private val pageProvider: PageProvider
) : CoordinatesModelInterface {
  override fun getPageCoordinates(wantPageBounds: Boolean, vararg pages: Int): Observable<PageCoordinates> {
    val database = ayahInfoDatabaseProvider.getAyahInfoHandler()
      ?: return Observable.error(NoSuchElementException("No AyahInfoDatabaseHandler found!"))

    return Observable.fromArray(*pages.toTypedArray())
      .map { page: Int? ->
        database.getPageInfo(
          page!!, wantPageBounds
        )
      }
      .subscribeOn(Schedulers.computation())
  }

  override fun getAyahCoordinates(vararg pages: Int): Observable<AyahCoordinates> {
    val database = ayahInfoDatabaseProvider.getAyahInfoHandler()
      ?: return Observable.error(NoSuchElementException("No AyahInfoDatabaseHandler found!"))

    return Observable.fromArray(*pages.toTypedArray())
      .map { page: Int? ->
        database.getVersesBoundsForPage(
          page!!
        )
      }
      .map { ayahCoordinates: AyahCoordinates ->
        this.normalizePageAyahs(
          ayahCoordinates
        )
      }
      .subscribeOn(Schedulers.computation())
  }

  private fun normalizePageAyahs(ayahCoordinates: AyahCoordinates): AyahCoordinates {
    val original = ayahCoordinates.ayahCoordinates
    val pageWidth = ayahInfoDatabaseProvider.getPageWidth()
    val (normalizedMap, ayahLineCoordinates) = normalizePageAyahBounds(original, pageWidth)
    return AyahCoordinates(
      ayahCoordinates.page,
      normalizedMap,
      ayahCoordinates.glyphCoordinates,
      ayahLineCoordinates,
      pageProvider.ayahUnderlineRaiseRatio()
    )
  }

  companion object {
    private const val FULL_LINE_WIDTH_RATIO = 0.92f
    private const val FULL_PAGE_WIDTH_RATIO = 0.75f
    private const val MIN_FULL_LINES_FOR_MARGIN_ALIGN = 4
    private const val MAX_VERTICAL_BRIDGE_GAP_RATIO = 0.75f
    private const val MARGIN_SNAP_RATIO = 0.025f
    private const val OUTER_EDGE_TOLERANCE = 2f

    private data class NormalizedLine(
      val rawLeft: Float,
      val rawRight: Float,
      val alignedLeft: Float,
      val alignedRight: Float,
      val top: Float,
      val bottom: Float
    )

    /**
     * Produces two per-line coordinate maps from raw ayah bounds:
     * 1. `first` (highlight coordinates): each line is vertically expanded to meet adjacent lines
     *    at their midpoint (without bridging across sura-header gaps), and outer edges on full-width
     *    pages are snapped to consistent page margins so multi-line rounded highlights join cleanly.
     * 2. `second` (`ayahLineCoordinates`): unexpanded per-line bounds aligned to each line's top and
     *    bottom, preserving exact vertical placement for reading-bookmark underlines.
     */
    internal fun normalizePageAyahBounds(
      original: Map<String, List<AyahBounds>>,
      pageWidth: Int
    ): Pair<Map<String, List<AyahBounds>>, Map<String, List<AyahBounds>>> {
      if (original.isEmpty()) {
        return emptyMap<String, List<AyahBounds>>() to emptyMap()
      }

      val lineBounds = original.values
        .flatten()
        .groupBy { it.line }
        .mapValues { (_, bounds) -> bounds.fold(RectF()) { line, bound -> line + bound.bounds } }
      if (lineBounds.isEmpty()) {
        return original to original
      }

      val ayahLineCoordinates = original.mapValues { (_, bounds) ->
        bounds.map { bound ->
          val line = lineBounds.getValue(bound.line)
          val rect = bound.bounds
          bound.withBounds(RectF(rect.left, line.top, rect.right, line.bottom))
        }
      }

      val normalizedLines = computeNormalizedLines(lineBounds, pageWidth)
      val normalizedHighlights = original.mapValues { (_, bounds) ->
        bounds.map { bound ->
          val line = normalizedLines.getValue(bound.line)
          val rect = bound.bounds
          val left = if (abs(rect.left - line.rawLeft) <= OUTER_EDGE_TOLERANCE) {
            line.alignedLeft
          } else {
            rect.left
          }
          val right = if (abs(rect.right - line.rawRight) <= OUTER_EDGE_TOLERANCE) {
            line.alignedRight
          } else {
            rect.right
          }
          bound.withBounds(RectF(left, line.top, right, line.bottom))
        }
      }

      return normalizedHighlights to ayahLineCoordinates
    }

    private fun computeNormalizedLines(
      lineBounds: Map<Int, RectF>,
      pageWidth: Int
    ): Map<Int, NormalizedLine> {
      val sortedLines = lineBounds.keys.sorted()
      val heights = sortedLines.map { lineBounds.getValue(it).height() }.sorted()
      val medianHeight = heights.getOrNull(heights.size / 2) ?: 0f
      val maxGap = MAX_VERTICAL_BRIDGE_GAP_RATIO * medianHeight

      val widths = sortedLines.map { lineBounds.getValue(it).width() }.sorted()
      val refWidth = widths[((widths.size * 0.8f).toInt()).coerceAtMost(widths.lastIndex)]
      val fullLines = sortedLines.filter { lineBounds.getValue(it).width() >= FULL_LINE_WIDTH_RATIO * refWidth }

      val fallbackWidth =
        lineBounds.values.maxOf { it.right } - lineBounds.values.minOf { it.left }
      val effectivePageWidth = if (pageWidth > 0) pageWidth.toFloat() else fallbackWidth
      val isFullWidthPage =
        fullLines.size >= MIN_FULL_LINES_FOR_MARGIN_ALIGN &&
          refWidth >= FULL_PAGE_WIDTH_RATIO * effectivePageWidth

      val pageMinX = if (isFullWidthPage) fullLines.minOf { lineBounds.getValue(it).left } else 0f
      val pageMaxX = if (isFullWidthPage) fullLines.maxOf { lineBounds.getValue(it).right } else 0f
      val marginSnap = MARGIN_SNAP_RATIO * effectivePageWidth

      val result = HashMap<Int, NormalizedLine>(sortedLines.size)
      for (index in sortedLines.indices) {
        val line = sortedLines[index]
        val current = lineBounds.getValue(line)
        val previousLine = sortedLines.getOrNull(index - 1)
        val nextLine = sortedLines.getOrNull(index + 1)
        val previous = previousLine?.let { lineBounds.getValue(it) }
        val next = nextLine?.let { lineBounds.getValue(it) }

        var top = current.top
        var bottom = current.bottom
        if (previous != null && previousLine == line - 1 && (current.top - previous.bottom) < maxGap) {
          top = previous.bottom + (current.top - previous.bottom) / 2f
        }
        if (next != null && nextLine == line + 1 && (next.top - current.bottom) < maxGap) {
          bottom = current.bottom + (next.top - current.bottom) / 2f
        }
        if (bottom <= top) {
          top = current.top
          bottom = current.bottom
        }

        val alignedLeft = if (isFullWidthPage && abs(current.left - pageMinX) <= marginSnap) {
          pageMinX
        } else {
          current.left
        }
        val alignedRight = if (isFullWidthPage && abs(current.right - pageMaxX) <= marginSnap) {
          pageMaxX
        } else {
          current.right
        }

        result[line] = NormalizedLine(
          rawLeft = current.left,
          rawRight = current.right,
          alignedLeft = alignedLeft,
          alignedRight = alignedRight,
          top = top,
          bottom = bottom
        )
      }
      return result
    }
  }
}
