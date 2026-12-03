package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.model.selection.SelectionIndicator.SelectedItemPosition
import com.quran.data.model.selection.SelectionIndicator.SelectedPointPosition
import com.quran.data.model.selection.SelectionRectangle
import org.junit.Test

class AyahMenuOffsetTest {
  private val safeArea = IntRect(18, 32, 300, 320)
  private val menu = IntSize(100, 80)

  @Test
  fun `places below even when there is more room above`() {
    val point = SelectedPointPosition(140f, 230f, xScroll = 10f, yScroll = 6f)
    assertThat(ayahMenuOffset(point, safeArea, menu, 4)).isEqualTo(IntOffset(100, 240))
  }

  @Test
  fun `uses both line rectangles and their scroll offsets`() {
    val first = SelectionRectangle(160f, 30f, 240f, 50f)
    val last = SelectionRectangle(40f, 70f, 190f, 90f)
    val lines = SelectedItemPosition(first, last, xScroll = -10f, yScroll = 20f)
    assertThat(ayahMenuOffset(lines, safeArea, menu, 4)).isEqualTo(IntOffset(80, 114))
    assertThat(ayahMenuOffset(lines.copy(yScroll = 180f), safeArea, menu, 4)).isEqualTo(IntOffset(80, 126))
  }

  @Test
  fun `pins to the edge with more room when both sides would overlap`() {
    val tall = IntSize(100, 200)
    assertThat(ayahMenuOffset(SelectedPointPosition(0f, 170f), safeArea, tall, 4))
      .isEqualTo(IntOffset(18, 120))
    assertThat(ayahMenuOffset(SelectedPointPosition(350f, 190f), safeArea, tall, 4))
      .isEqualTo(IntOffset(200, 32))
  }

  @Test
  fun `leaves the screen with the selection`() {
    assertThat(ayahMenuOffset(SelectedPointPosition(120f, 100f, yScroll = -300f), safeArea, menu, 4))
      .isEqualTo(IntOffset(70, -196))
    assertThat(ayahMenuOffset(SelectedPointPosition(120f, 100f, yScroll = 400f), safeArea, menu, 4))
      .isEqualTo(IntOffset(70, 416))
    assertThat(ayahMenuOffset(SelectedPointPosition(120f, 100f, xScroll = -400f), safeArea, menu, 4))
      .isEqualTo(IntOffset(-330, 104))
  }

  @Test
  fun `indicators without coordinates have no placement`() {
    assertThat(ayahMenuOffset(SelectionIndicator.None, safeArea, menu, 4)).isNull()
    assertThat(ayahMenuOffset(SelectionIndicator.ScrollOnly, safeArea, menu, 4)).isNull()
  }
}
