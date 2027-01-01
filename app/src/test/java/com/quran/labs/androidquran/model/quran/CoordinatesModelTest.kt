package com.quran.labs.androidquran.model.quran

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.core.graphics.drawable.toDrawable
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.AyahGlyph.WordGlyph
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.util.ImageAyahUtils
import com.quran.labs.androidquran.view.HighlightingImageView
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.coordinates.GlyphCoords
import com.quran.page.common.data.coordinates.PageGlyphsCoords
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class CoordinatesModelTest {

  @Test
  fun normalizePageAyahBoundsExpandsGapsToMidpointsAndAlignsFullLineMarginsWithoutSlivers() {
    // 5 full-width lines modeled after Shemerly (5-15px vertical gaps + 10-20px margin jitter)
    val raw = mapOf(
      "2:1" to listOf(
        AyahBounds(1, 1, 500, 53, 1155, 163)
      ),
      "2:2" to listOf(
        AyahBounds(1, 2, 40, 53, 500, 163),
        AyahBounds(2, 1, 300, 174, 1163, 284)
      ),
      "2:3" to listOf(
        AyahBounds(2, 2, 32, 174, 300, 284),
        AyahBounds(3, 1, 33, 297, 1158, 407),
        AyahBounds(4, 1, 38, 412, 1159, 522)
      ),
      "2:4" to listOf(
        AyahBounds(5, 1, 42, 533, 1161, 643)
      )
    )

    val (normalized, unexpandedLines) = CoordinatesModel.normalizePageAyahBounds(raw, pageWidth = 1200)

    // 2:2 spans two partial lines: must stay 2 clean per-line rects (no thin middleBounds sliver)
    val ayah2 = normalized.getValue("2:2")
    assertThat(ayah2).hasSize(2)
    assertThat(ayah2[0].bounds.bottom).isWithin(0.01f).of(ayah2[1].bounds.top)
    assertThat(ayah2[0].bounds.bottom).isWithin(0.01f).of(168.5f)
    // Outer left edge of line 1 snaps to pageMinX (32); mid-line split at 500 stays untouched
    assertThat(ayah2[0].bounds.left).isWithin(0.01f).of(32f)
    assertThat(ayah2[0].bounds.right).isWithin(0.01f).of(500f)
    // Outer right edge of line 2 snaps to pageMaxX (1163); mid-line split at 300 stays untouched
    assertThat(ayah2[1].bounds.left).isWithin(0.01f).of(300f)
    assertThat(ayah2[1].bounds.right).isWithin(0.01f).of(1163f)

    // 2:3 spans lines 2, 3, 4: all consecutive lines touch seamlessly
    val ayah3 = normalized.getValue("2:3")
    assertThat(ayah3).hasSize(3)
    assertThat(ayah3[0].bounds.bottom).isWithin(0.01f).of(ayah3[1].bounds.top)
    assertThat(ayah3[1].bounds.bottom).isWithin(0.01f).of(ayah3[2].bounds.top)
    assertThat(ayah3[1].bounds.left).isWithin(0.01f).of(32f)
    assertThat(ayah3[1].bounds.right).isWithin(0.01f).of(1163f)

    // Unexpanded ayahLineCoordinates (used by underlines) preserves exact original line top/bottom
    val underline2 = unexpandedLines.getValue("2:2")
    assertThat(underline2[0].bounds.top).isEqualTo(53f)
    assertThat(underline2[0].bounds.bottom).isEqualTo(163f)
    assertThat(underline2[1].bounds.top).isEqualTo(174f)
    assertThat(underline2[1].bounds.bottom).isEqualTo(284f)
  }

  @Test
  fun normalizePageAyahBoundsDoesNotStretchCenteredOpeningPageLines() {
    // Modeled after Al-Fatiha (narrow centered lines of varying width)
    val raw = mapOf(
      "1:1" to listOf(AyahBounds(1, 1, 500, 300, 1420, 450)),
      "1:2" to listOf(AyahBounds(2, 1, 440, 470, 1480, 620)),
      "1:3" to listOf(AyahBounds(3, 1, 600, 640, 1320, 790)),
      "1:4" to listOf(AyahBounds(4, 1, 620, 810, 1300, 960)),
      "1:5" to listOf(AyahBounds(5, 1, 400, 980, 1520, 1130))
    )

    val (normalized, _) = CoordinatesModel.normalizePageAyahBounds(raw, pageWidth = 1920)

    assertThat(normalized.getValue("1:3").single().bounds.left).isEqualTo(600f)
    assertThat(normalized.getValue("1:3").single().bounds.right).isEqualTo(1320f)
    assertThat(normalized.getValue("1:1").single().bounds.bottom)
      .isWithin(0.01f).of(normalized.getValue("1:2").single().bounds.top)
  }

  @Test
  fun normalizePageAyahBoundsDoesNotBridgeAcrossSuraHeaderGap() {
    val raw = mapOf(
      "113:5" to listOf(AyahBounds(4, 1, 100, 400, 1100, 500)),
      // Line 5 is a sura header (absent), line 6 starts at y=650
      "114:1" to listOf(AyahBounds(6, 1, 100, 650, 1100, 750)),
      // Consecutive line number with a large gap (> 0.75 * lineHeight) also stays unbridged
      "114:2" to listOf(AyahBounds(7, 1, 100, 860, 1100, 960))
    )

    val (normalized, _) = CoordinatesModel.normalizePageAyahBounds(raw, pageWidth = 1200)

    assertThat(normalized.getValue("113:5").single().bounds.bottom).isEqualTo(500f)
    assertThat(normalized.getValue("114:1").single().bounds.top).isEqualTo(650f)
    assertThat(normalized.getValue("114:1").single().bounds.bottom).isEqualTo(750f)
    assertThat(normalized.getValue("114:2").single().bounds.top).isEqualTo(860f)
  }

  @Test
  fun pageGlyphsCoordsAlignsFullWidthMarginsAndRespectsBackgroundAndUnderlineModes() {
    val glyphs = listOf(
      glyph(line = 1, sura = 2, ayah = 1, pos = 1, rect = RectF(144f, 45f, 1784f, 219f)),
      glyph(line = 2, sura = 2, ayah = 2, pos = 1, rect = RectF(143f, 245f, 1789f, 411f)),
      glyph(line = 3, sura = 2, ayah = 2, pos = 2, rect = RectF(500f, 430f, 1781f, 595f)),
      glyph(line = 3, sura = 2, ayah = 3, pos = 1, rect = RectF(146f, 430f, 500f, 595f)),
      glyph(line = 4, sura = 2, ayah = 3, pos = 2, rect = RectF(141f, 620f, 1785f, 785f)),
      glyph(line = 5, sura = 2, ayah = 4, pos = 1, rect = RectF(145f, 810f, 1782f, 975f))
    )
    val coords = PageGlyphsCoords(page = 3, glyphCoords = glyphs)

    // HIGHLIGHT / UNDERLAY mode: expandVertically = true, expandHorizontally = false
    val ayah2 = coords.getBounds("2:2", expandVertically = true, expandHorizontally = false)!!
    assertThat(ayah2).hasSize(2)
    assertThat(ayah2[0].bottom).isWithin(0.01f).of(ayah2[1].top)
    // Outer edges snap to pageMinX (141) / pageMaxX (1789), mid-line split (500) stays untouched
    assertThat(ayah2[0].left).isWithin(0.01f).of(141f)
    assertThat(ayah2[0].right).isWithin(0.01f).of(1789f)
    assertThat(ayah2[1].left).isWithin(0.01f).of(500f)
    assertThat(ayah2[1].right).isWithin(0.01f).of(1789f)

    // UNDERLINE mode: expandVertically = false, expandHorizontally = false -> stays unexpanded
    val underline2 = coords.getBounds("2:2", expandVertically = false, expandHorizontally = false)!!
    assertThat(underline2[0].top).isEqualTo(245f)
    assertThat(underline2[0].bottom).isEqualTo(411f)
    assertThat(underline2[0].left).isEqualTo(143f)
  }

  @Test
  fun hitTestPrioritizesLineContainingTouchVerticallyWhenExpandedLinesTouch() {
    // Reproduces Madani 1260 page 1 press at (310, 385): horizontally left of centered text,
    // vertically inside 1:2 while touching 1:1 at the shared midpoint y = 370.
    val raw = linkedMapOf(
      "1:1" to listOf(AyahBounds(1, 1, 400, 220, 860, 360)),
      "1:2" to listOf(AyahBounds(2, 1, 350, 380, 910, 500))
    )
    val (normalized, _) = CoordinatesModel.normalizePageAyahBounds(raw, pageWidth = 1260)

    val context = RuntimeEnvironment.getApplication()
    val imageView = HighlightingImageView(context).apply {
      setPadding(0, 0, 0, 0)
      val bitmap = Bitmap.createBitmap(1260, 2000, Bitmap.Config.ARGB_8888)
      setImageDrawable(bitmap.toDrawable(resources))
    }

    val hit = ImageAyahUtils.getAyahFromCoordinates(normalized, imageView, 310f, 385f)
    assertThat(hit).isEqualTo(SuraAyah(1, 2))
  }

  @Test
  fun hitTestDoesNotTruncateSubPixelVerticalDistanceOrTieAtHalfOpenBoundary() {
    // Reproduces Madani 1260 page 445 press at (40, 1740): 36:82 ends at y=1739.5, 36:83 starts at 1739.5.
    val coords = linkedMapOf(
      "36:82" to listOf(AyahBounds(14, 1, RectF(100f, 1620f, 1160f, 1739.5f))),
      "36:83" to listOf(AyahBounds(15, 1, RectF(100f, 1739.5f, 1160f, 1860f)))
    )

    val context = RuntimeEnvironment.getApplication()
    val imageView = HighlightingImageView(context).apply {
      setPadding(0, 0, 0, 0)
      val bitmap = Bitmap.createBitmap(1260, 2000, Bitmap.Config.ARGB_8888)
      setImageDrawable(bitmap.toDrawable(resources))
    }

    assertThat(ImageAyahUtils.getAyahFromCoordinates(coords, imageView, 40f, 1740f))
      .isEqualTo(SuraAyah(36, 83))
    // Exact shared midpoint also resolves to the row containing [top, bottom)
    assertThat(ImageAyahUtils.getAyahFromCoordinates(coords, imageView, 40f, 1739.5f))
      .isEqualTo(SuraAyah(36, 83))
  }

  private fun glyph(
    line: Int,
    sura: Int,
    ayah: Int,
    pos: Int,
    rect: RectF
  ): GlyphCoords {
    return GlyphCoords(
      glyph = WordGlyph(SuraAyah(sura, ayah), pos, pos),
      line = line,
      bounds = rect
    )
  }
}
