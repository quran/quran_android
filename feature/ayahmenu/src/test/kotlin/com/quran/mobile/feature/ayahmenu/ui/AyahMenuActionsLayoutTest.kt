package com.quran.mobile.feature.ayahmenu.ui

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AyahMenuActionsLayoutTest {
  private val widths = AyahMenuLabelWidths(play = 30, translation = 60, copy = 30, share = 36)

  @Test
  fun `four columns when every label fits with room between neighbours`() {
    assertThat(chooseAyahMenuActionsLayout(widths, availableWidth = 400, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Full)
  }

  @Test
  fun `drops copy when a label is wider than its column`() {
    val wide = widths.copy(translation = 90)
    assertThat(chooseAyahMenuActionsLayout(wide, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.WithoutCopy)
  }

  @Test
  fun `drops copy when neighbouring labels are closer than the minimum gap`() {
    val tight = widths.copy(play = 70, translation = 79)
    assertThat(chooseAyahMenuActionsLayout(tight, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.WithoutCopy)
  }

  @Test
  fun `gap of exactly the minimum still fits`() {
    val exact = AyahMenuLabelWidths(play = 72, translation = 72, copy = 72, share = 72)
    assertThat(chooseAyahMenuActionsLayout(exact, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Full)
    val over = exact.copy(share = 73)
    assertThat(chooseAyahMenuActionsLayout(over, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.WithoutCopy)
  }

  @Test
  fun `rows when even three columns do not fit`() {
    val huge = widths.copy(translation = 130)
    assertThat(chooseAyahMenuActionsLayout(huge, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Rows)
  }

  @Test
  fun `without sharing only the two buttons are measured`() {
    val noShare = AyahMenuLabelWidths(play = 30, translation = 60, copy = null, share = null)
    assertThat(chooseAyahMenuActionsLayout(noShare, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Full)
    val wide = noShare.copy(translation = 170)
    assertThat(chooseAyahMenuActionsLayout(wide, availableWidth = 320, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Rows)
  }

  @Test
  fun `unbounded width uses the full layout`() {
    assertThat(chooseAyahMenuActionsLayout(widths, availableWidth = Int.MAX_VALUE, minGap = 8))
      .isEqualTo(AyahMenuActionsLayout.Full)
  }
}
