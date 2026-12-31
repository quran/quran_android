package com.quran.labs.androidquran.extra.feature.linebyline.ui

import androidx.compose.ui.geometry.Rect
import com.google.common.truth.Truth.assertThat
import com.quran.page.common.ribbon.PageRibbonSpace
import org.junit.Test

class RibbonSpaceTest {
  private val labels = Rect(110f, 0f, 940f, 80f)
  private val lines = Rect(40f, 80f, 1040f, 1800f)

  @Test fun `distances are from the fold on either side`() {
    val onLeft = space(isFoldOnLeft = true)
    assertThat(onLeft).isEqualTo(
      PageRibbonSpace(
        isFoldOnLeft = true, hasFacingPage = false, margin = 40 + 16, labelStart = 110, labelTop = 0, textTop = 80 + 20
      )
    )
    assertThat(space(isFoldOnLeft = false))
      .isEqualTo(onLeft.copy(isFoldOnLeft = false, margin = 60 + 16, labelStart = 160))
  }

  @Test fun `hidden labels leave their room to the ribbon`() {
    val space = space(labels = null)
    assertThat(space.labelStart).isNull()
    assertThat(space.labelTop).isEqualTo(space.textTop)
  }

  @Test fun `sidelines take the margin, and lines that don't overlap start at the top`() {
    val space = space(hasMargin = false, doLinesOverlap = false)
    assertThat(space.margin).isEqualTo(0)
    assertThat(space.textTop).isEqualTo(80)
  }

  private fun space(
    labels: Rect? = this.labels,
    isFoldOnLeft: Boolean = true,
    hasMargin: Boolean = true,
    doLinesOverlap: Boolean = true
  ) = pageRibbonSpace(
    labels = labels,
    lines = lines,
    pageWidth = 1100,
    isFoldOnLeft = isFoldOnLeft,
    hasFacingPage = false,
    hasMargin = hasMargin,
    doLinesOverlap = doLinesOverlap
  )
}
