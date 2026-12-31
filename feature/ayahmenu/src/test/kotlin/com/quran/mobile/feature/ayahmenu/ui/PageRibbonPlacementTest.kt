package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.page.common.ribbon.PageRibbonSpace
import org.junit.Test

class PageRibbonPlacementTest {
  // sizes measured on real pages

  @Test fun `a tall phone has room above the labels`() {
    val images = place(margin = 20, labelStart = 16, labelTop = 52, textTop = 100)
    val lines = place(margin = 6, labelStart = 11, labelTop = 46, textTop = 87)

    assertThat(listOf(images, lines).map { it.labelShift }).containsExactly(0.dp, 0.dp)
    assertThat(listOf(images, lines).map { it.foldGap }).containsExactly(14.dp, 14.dp)
    assertThat(images.length).isEqualTo(50.dp)
    assertThat(lines.length).isEqualTo(44.dp)
  }

  @Test fun `without a cutout, the label moves over and the ribbon ends above the text`() {
    val images = place(margin = 20, labelStart = 17, labelTop = 0, textTop = 43)
    val lines = place(margin = 6, labelStart = 11, labelTop = 0, textTop = 37)

    assertThat(images.labelShift).isEqualTo(11.dp)
    assertThat(lines.labelShift).isEqualTo(17.dp)
    assertThat(images.length).isEqualTo(36.dp)
    assertThat(lines.length).isEqualTo(34.dp)
    assertThat(lines.touchSize.height).isEqualTo(37.dp)
  }

  @Test fun `a wide margin fits a long ribbon beside the text`() {
    val twoPages = place(margin = 98, labelStart = 98, labelTop = 2, textTop = 23, hasFacingPage = true)
    val landscapeImages = place(margin = 91, labelStart = 91, labelTop = 0, textTop = 40)
    val landscapeLines = place(margin = 28, labelStart = 38, labelTop = 8, textTop = 60)

    val all = listOf(twoPages, landscapeImages, landscapeLines)
    assertThat(all.map { it.length }.distinct()).containsExactly(120.dp)
    assertThat(all.map { it.labelShift }.distinct()).containsExactly(0.dp)
    assertThat(all.map { it.foldGap }).containsExactly(6.dp, 14.dp, 8.dp).inOrder()
    assertThat(landscapeLines.touchSize.width).isEqualTo(28.dp)
  }

  @Test fun `labels that are far enough away or centered stay in place`() {
    assertThat(place(margin = 0, labelStart = 52, labelTop = 0, textTop = 37).labelShift).isEqualTo(0.dp)
    assertThat(place(margin = 0, labelStart = null, labelTop = 0, textTop = 40).labelShift).isEqualTo(0.dp)
  }

  @Test fun `on a very tall screen, the touch area ends with the ribbon`() {
    val tall = place(margin = 5, labelStart = 9, labelTop = 158, textTop = 190)
    assertThat(tall.length).isEqualTo(72.dp)
    assertThat(tall.touchSize.height).isEqualTo(78.dp)
  }

  @Test fun `with hidden labels, the ribbon still ends above the text`() {
    assertThat(place(margin = 6, labelStart = null, labelTop = 46, textTop = 46).length).isEqualTo(43.dp)
  }

  @Test fun `the ribbon moves past a camera in its corner`() {
    val corner = IntRect(0, 0, 50, 50)
    val images = place(margin = 20, labelStart = 16, labelTop = 50, textTop = 100, camera = corner)
    assertThat(images.foldGap).isEqualTo(54.dp)
    assertThat(images.length).isEqualTo(48.dp)
    assertThat(images.labelShift).isEqualTo(0.dp)
    assertThat(images.touchSize.width).isEqualTo(86.dp)

    // shorter rather than beside the label, as on a Pixel 4a
    val lines = place(margin = 6, labelStart = 11, labelTop = 32, textTop = 73, camera = corner)
    assertThat(lines.foldGap).isEqualTo(54.dp)
    assertThat(lines.length).isEqualTo(30.dp)
    assertThat(lines.labelShift).isEqualTo(0.dp)
  }

  @Test fun `a camera is only in the way on the page that has the fold on its side`() {
    val onLeft = IntRect(0, 0, 50, 50)
    val onRight = IntRect(361, 0, 411, 50)
    fun foldGap(camera: IntRect, isFoldOnLeft: Boolean) =
      place(
        margin = 20, labelStart = 16, labelTop = 52, textTop = 100,
        camera = camera.fromFold(isFoldOnLeft, pageWidth = 411)
      ).foldGap

    assertThat(foldGap(onLeft, isFoldOnLeft = true)).isEqualTo(54.dp)
    assertThat(foldGap(onLeft, isFoldOnLeft = false)).isEqualTo(14.dp)
    assertThat(foldGap(onRight, isFoldOnLeft = true)).isEqualTo(14.dp)
    assertThat(foldGap(onRight, isFoldOnLeft = false)).isEqualTo(54.dp)
  }

  @Test fun `a camera elsewhere changes nothing`() {
    val center = IntRect(180, 0, 230, 50)
    val below = IntRect(0, 180, 50, 230)
    for (camera in listOf(center, below)) {
      assertThat(place(margin = 20, labelStart = 16, labelTop = 52, textTop = 100, camera = camera))
        .isEqualTo(place(margin = 20, labelStart = 16, labelTop = 52, textTop = 100))
    }
  }

  @Test fun `beside the text, the ribbon only moves past a camera when it still fits`() {
    val corner = IntRect(0, 0, 50, 50)
    val narrow = place(margin = 28, labelStart = 38, labelTop = 8, textTop = 60, camera = corner)
    assertThat(narrow).isEqualTo(place(margin = 28, labelStart = 38, labelTop = 8, textTop = 60))
    val wide = place(margin = 91, labelStart = 91, labelTop = 0, textTop = 40, camera = corner)
    assertThat(wide.foldGap).isEqualTo(54.dp)
    assertThat(wide.length).isEqualTo(120.dp)
  }

  private fun place(
    margin: Int,
    labelStart: Int?,
    labelTop: Int,
    textTop: Int,
    hasFacingPage: Boolean = false,
    camera: IntRect? = null
  ) = pageRibbonPlacement(
    PageRibbonSpace(true, hasFacingPage, margin, labelStart, labelTop, textTop), listOfNotNull(camera), Density(1f)
  )
}
