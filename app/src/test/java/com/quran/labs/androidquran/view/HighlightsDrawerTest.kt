package com.quran.labs.androidquran.view

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Region
import android.widget.ImageView
import androidx.compose.ui.geometry.Rect
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.AyahGlyph.WordGlyph
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.highlight.HighlightType
import com.quran.data.model.highlight.HighlightType.Mode.BACKGROUND
import com.quran.data.model.highlight.HighlightType.Mode.COLOR
import com.quran.data.model.highlight.HighlightType.Mode.HIDE
import com.quran.data.model.highlight.HighlightType.Mode.HIGHLIGHT
import com.quran.data.model.highlight.HighlightType.Mode.UNDERLAY
import com.quran.data.model.highlight.HighlightType.Mode.UNDERLINE
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.helpers.AyahHighlight
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.SingleAyahHighlight
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.TransitionAyahHighlight
import com.quran.labs.androidquran.ui.helpers.HighlightAnimationConfig
import com.quran.labs.androidquran.ui.helpers.HighlightAnimationTypeEvaluator
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import com.quran.page.common.data.coordinates.GlyphCoords
import com.quran.page.common.data.coordinates.PageGlyphsCoords
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.SortedMap
import java.util.TreeMap

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class HighlightsDrawerTest {

  private class RecordingCanvas : Canvas() {
    val drawnPaths = mutableListOf<Path>()
    val drawnRoundRects = mutableListOf<Triple<RectF, Float, Float>>()
    val drawnRects = mutableListOf<RectF>()
    val clippedOutRects = mutableListOf<RectF>()
    val clippedRects = mutableListOf<RectF>()

    override fun drawPath(path: Path, paint: Paint) {
      drawnPaths.add(Path(path))
    }

    override fun drawRoundRect(rect: RectF, rx: Float, ry: Float, paint: Paint) {
      drawnRoundRects.add(Triple(RectF(rect), rx, ry))
    }

    override fun drawRect(rect: RectF, paint: Paint) {
      drawnRects.add(RectF(rect))
    }

    override fun clipOutRect(rect: RectF): Boolean {
      clippedOutRects.add(RectF(rect))
      return true
    }

    override fun clipRect(rect: RectF): Boolean {
      clippedRects.add(RectF(rect))
      return true
    }
  }

  private fun createImageView(): ImageView {
    return ImageView(RuntimeEnvironment.getApplication()).apply {
      resources.displayMetrics.density = 1f
    }
  }

  private fun pageCoordinates() = PageCoordinates(1, RectF(0f, 0f, 500f, 500f), emptyList(), emptyList())

  @Test
  fun underlayAndHighlightDrawSingleRoundedPathWithOuterAndInnerCorners() {
    val ayah = SingleAyahHighlight("2:1")
    val bounds = listOf(
      AyahBounds(1, 1, 0, 0, 300, 50),
      AyahBounds(2, 1, 100, 50, 400, 100)
    )
    val coords = AyahCoordinates(1, mapOf("2:1" to bounds), glyphCoordinates = null)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes[HighlightColor.YELLOW], setOf(ayah))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah to bounds) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(UNDERLAY)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnRects).isEmpty()
    assertThat(canvas.drawnPaths).hasSize(1)

    val region = Region().apply {
      setPath(canvas.drawnPaths.single(), Region(0, 0, 500, 200))
    }
    assertThat(region.contains(200, 50)).isTrue()
    assertThat(region.contains(350, 25)).isFalse()
    assertThat(region.contains(50, 75)).isFalse()
    // Outer corner at (1, 1) is rounded away; concave inner corner at (299, 50) fills inward
    assertThat(region.contains(2, 2)).isFalse()
    assertThat(region.contains(300, 49)).isTrue()
  }

  @Test
  fun wordHighlightUsesWordInset() {
    val word = SingleAyahHighlight(2, 1, 1)
    val glyphsCoords = PageGlyphsCoords(
      page = 1,
      glyphCoords = listOf(
        GlyphCoords(WordGlyph(SuraAyah(2, 1), 1, 1), line = 1, bounds = RectF(0f, 0f, 60f, 50f))
      )
    )
    val coords = AyahCoordinates(1, emptyMap(), glyphCoordinates = glyphsCoords)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes.AUDIO.copy(isTransitionAnimated = false), setOf(word))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { emptyMap() },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(HIGHLIGHT)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).hasSize(1)
    val bounds = RectF()
    canvas.drawnPaths.single().computeBounds(bounds, true)
    assertThat(bounds.left).isWithin(0.05f).of(1.5f)
    assertThat(bounds.top).isWithin(0.05f).of(3f)
    assertThat(bounds.right).isWithin(0.05f).of(58.5f)
    assertThat(bounds.bottom).isWithin(0.05f).of(47f)
  }

  @Test
  fun multiAyahSelectionMergesContiguousRangeIntoSingleOutline() {
    val ayah1 = SingleAyahHighlight("2:1")
    val ayah2 = SingleAyahHighlight("2:2")
    val b1 = listOf(AyahBounds(1, 1, 200, 0, 400, 50))
    val b2 = listOf(
      AyahBounds(1, 2, 0, 0, 195, 50),
      AyahBounds(2, 1, 100, 50, 400, 100)
    )
    val coords = AyahCoordinates(1, mapOf("2:1" to b1, "2:2" to b2), glyphCoordinates = null)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes.SELECTION, linkedSetOf(ayah1, ayah2))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah1 to b1, ayah2 to b2) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(HIGHLIGHT)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).hasSize(1)
    val region = Region().apply {
      setPath(canvas.drawnPaths.single(), Region(0, 0, 500, 200))
    }
    // Same-line gap between ayah1 and ayah2 is bridged into one continuous selection highlight
    assertThat(region.contains(198, 25)).isTrue()
    assertThat(region.contains(250, 50)).isTrue()
  }

  @Test
  fun adjacentAssignedColorHighlightsStaySeparateWithInsetGap() {
    val ayah1 = SingleAyahHighlight("2:1")
    val ayah2 = SingleAyahHighlight("2:2")
    val b1 = listOf(AyahBounds(1, 1, 200, 0, 400, 50))
    val b2 = listOf(AyahBounds(1, 2, 0, 0, 200, 50))
    val coords = AyahCoordinates(1, mapOf("2:1" to b1, "2:2" to b2), glyphCoordinates = null)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes[HighlightColor.YELLOW], setOf(ayah1))
      put(HighlightTypes[HighlightColor.GREEN], setOf(ayah2))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah1 to b1, ayah2 to b2) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(UNDERLAY)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).hasSize(2)
    val bounds1 = RectF().also { canvas.drawnPaths[0].computeBounds(it, true) }
    val bounds2 = RectF().also { canvas.drawnPaths[1].computeBounds(it, true) }
    assertThat(bounds1.left).isWithin(0.05f).of(201f)
    assertThat(bounds2.right).isWithin(0.05f).of(199f)
  }

  @Test
  fun underlineDrawsRoundedPillWithoutMutatingSourceBounds() {
    val ayah = SingleAyahHighlight("2:1")
    val lineBound = AyahBounds(1, 1, 50, 100, 350, 150)
    val coords = AyahCoordinates(
      page = 1,
      ayahCoordinates = mapOf("2:1" to listOf(lineBound)),
      glyphCoordinates = null,
      ayahLineCoordinates = mapOf("2:1" to listOf(lineBound)),
      underlineRaiseRatio = 0.1f
    )
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes[ReadingBookmarkType.TEAL], setOf(ayah))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah to listOf(lineBound)) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(UNDERLINE)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnRoundRects).hasSize(1)
    val (rect, rx, ry) = canvas.drawnRoundRects.single()
    assertThat(rect.height()).isWithin(0.01f).of(3f)
    assertThat(rx).isWithin(0.01f).of(1.5f)
    assertThat(ry).isWithin(0.01f).of(1.5f)
    // Source bounds must remain unchanged
    assertThat(lineBound.bounds.top).isEqualTo(100f)
    assertThat(lineBound.bounds.bottom).isEqualTo(150f)
  }

  @Test
  fun hideAndColorModesContinueUsingPlainRectClipping() {
    val ayah1 = SingleAyahHighlight("2:1")
    val ayah2 = SingleAyahHighlight("2:2")
    val b1 = listOf(AyahBounds(1, 1, 0, 0, 200, 50))
    val b2 = listOf(AyahBounds(1, 2, 200, 0, 400, 50))
    val coords = AyahCoordinates(1, mapOf("2:1" to b1, "2:2" to b2), glyphCoordinates = null)
    val hideType = HighlightType(100, R.color.selection_highlight, HIDE)
    val colorType = HighlightType(101, R.color.selection_highlight, COLOR)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(hideType, setOf(ayah1))
      put(colorType, setOf(ayah2))
    }

    var superDrawCalls = 0
    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah1 to b1, ayah2 to b2) },
      currentHighlights = { highlights },
      superOnDraw = { superDrawCalls++ },
      highlightTypesFilter = arrayOf(HIDE, COLOR)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).isEmpty()
    assertThat(canvas.clippedOutRects).hasSize(2)
    assertThat(canvas.clippedRects).hasSize(1)
    assertThat(superDrawCalls).isEqualTo(1)
  }

  @Test
  fun mergeRowRectsMergesTouchingTransitionSplitsWithoutMergingSeparatedPieces() {
    val split = listOf(
      Rect(0f, 0f, 150f, 50f),
      Rect(150f, 0f, 300f, 50f),
      Rect(350f, 0f, 400f, 50f)
    )

    val touchingOnly = HighlightsDrawer.mergeRowRects(split, mergeAllOnRow = false)
    assertThat(touchingOnly).containsExactly(
      Rect(0f, 0f, 300f, 50f),
      Rect(350f, 0f, 400f, 50f)
    ).inOrder()

    val allOnRow = HighlightsDrawer.mergeRowRects(split, mergeAllOnRow = true)
    assertThat(allOnRow).containsExactly(Rect(0f, 0f, 400f, 50f))
  }

  @Test
  fun backgroundModeDrawsFullCoverageRectWithoutInsetOrRounding() {
    val ayah = SingleAyahHighlight("2:1")
    val bounds = listOf(AyahBounds(1, 1, 0, 0, 400, 50))
    val coords = AyahCoordinates(1, mapOf("2:1" to bounds), glyphCoordinates = null)
    val backgroundType = HighlightType(102, R.color.selection_highlight, BACKGROUND)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(backgroundType, setOf(ayah))
    }

    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(ayah to bounds) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(BACKGROUND)
    )

    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).isEmpty()
    assertThat(canvas.drawnRects).containsExactly(RectF(0f, 0f, 400f, 50f))
  }

  @Test
  fun audioTransitionFromFiveLineAyahToOneLineAyahPreservesAllSourceLinesAtFractionZero() {
    val source = SingleAyahHighlight("3:195")
    val destination = SingleAyahHighlight("3:196")
    val transition = TransitionAyahHighlight(source, destination)
    val sourceBounds = mutableListOf(
      AyahBounds(1, 1, 0, 0, 400, 50),
      AyahBounds(2, 1, 0, 50, 400, 100),
      AyahBounds(3, 1, 0, 100, 400, 150),
      AyahBounds(4, 1, 0, 150, 400, 200),
      AyahBounds(5, 1, 0, 200, 400, 250)
    )
    val destinationBounds = mutableListOf(
      AyahBounds(6, 1, 0, 250, 400, 300)
    )

    val evaluator = HighlightAnimationConfig.Audio.typeEvaluator as HighlightAnimationTypeEvaluator
    val atStart = evaluator.evaluate(0f, sourceBounds, destinationBounds)
    val atEnd = evaluator.evaluate(1f, sourceBounds, destinationBounds)

    // All 5 source lines remain intact at fraction 0
    assertThat(atStart).hasSize(5)
    assertThat(atStart.minOf { it.bounds.top }).isEqualTo(0f)
    assertThat(atStart.maxOf { it.bounds.bottom }).isEqualTo(250f)

    // At fraction 1, the 5 split pieces re-merge into one clean rounded pill covering 3:196
    val coords = AyahCoordinates(76, emptyMap(), glyphCoordinates = null)
    val highlights: SortedMap<HighlightType, Set<AyahHighlight>> = TreeMap<HighlightType, Set<AyahHighlight>>().apply {
      put(HighlightTypes.AUDIO, setOf(transition))
    }
    val drawer = HighlightsDrawer(
      ayahCoordinates = { coords },
      highlightCoordinates = { mapOf(transition to atEnd) },
      currentHighlights = { highlights },
      superOnDraw = {},
      highlightTypesFilter = arrayOf(HIGHLIGHT)
    )
    val canvas = RecordingCanvas()
    drawer.draw(pageCoordinates(), canvas, createImageView())

    assertThat(canvas.drawnPaths).hasSize(1)
    val drawnBounds = RectF().also { canvas.drawnPaths.single().computeBounds(it, true) }
    assertThat(drawnBounds.left).isWithin(0.05f).of(1f)
    assertThat(drawnBounds.top).isWithin(0.05f).of(251f)
    assertThat(drawnBounds.right).isWithin(0.05f).of(399f)
    assertThat(drawnBounds.bottom).isWithin(0.05f).of(299f)
  }
}
