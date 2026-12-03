package com.quran.reading.common

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.source.QuranDataSource
import org.junit.Test

class ReadingEventPresenterTest {
  private val presenter = ReadingEventPresenter(QuranInfo(FakeQuranDataSource))

  @Test
  fun panelAyahDoesNotSelect() {
    presenter.setDetailsPanelAyah(SuraAyah(2, 6))

    assertThat(presenter.detailsPanelAyahFlow.value).isEqualTo(SuraAyah(2, 6))
    assertThat(presenter.currentAyahSelection()).isEqualTo(AyahSelection.None)
  }

  @Test
  fun closingThePanelClearsThePanelAyah() {
    presenter.setDetailsPanelAyah(SuraAyah(2, 6))
    presenter.onPanelOpened()

    presenter.onPanelClosed()

    assertThat(presenter.detailsPanelAyahFlow.value).isNull()
  }

  @Test
  fun nextAyahFromFallbackWithoutSelection() {
    presenter.selectNextAyah(fallback = SuraAyah(1, 7))

    assertThat(presenter.currentAyahSelection())
      .isEqualTo(AyahSelection.Ayah(SuraAyah(2, 1), SelectionIndicator.None))
  }

  @Test
  fun previousAyahFromFallbackWithoutSelection() {
    presenter.selectPreviousAyah(fallback = SuraAyah(2, 1))

    assertThat(presenter.currentAyahSelection())
      .isEqualTo(AyahSelection.Ayah(SuraAyah(1, 7), SelectionIndicator.None))
  }

  @Test
  fun nextAyahDefaultsToSelectionEnd() {
    presenter.onAyahSelection(
      AyahSelection.AyahRange(SuraAyah(2, 3), SuraAyah(2, 5), SelectionIndicator.None)
    )

    presenter.selectNextAyah()

    assertThat(presenter.currentAyahSelection())
      .isEqualTo(AyahSelection.Ayah(SuraAyah(2, 6), SelectionIndicator.None))
  }

  @Test
  fun selectionWinsOverFallback() {
    presenter.onAyahSelection(AyahSelection.Ayah(SuraAyah(2, 63)))

    presenter.selectNextAyah(fallback = SuraAyah(2, 62))

    assertThat(presenter.currentAyahSelection())
      .isEqualTo(AyahSelection.Ayah(SuraAyah(2, 64), SelectionIndicator.None))
  }

  @Test
  fun rapidNextTapsWithStaleFallbackAdvanceEachTime() {
    val shownAyah = SuraAyah(2, 62)

    presenter.selectNextAyah(fallback = shownAyah)
    presenter.selectNextAyah(fallback = shownAyah)

    assertThat(presenter.currentAyahSelection())
      .isEqualTo(AyahSelection.Ayah(SuraAyah(2, 64), SelectionIndicator.None))
  }

  @Test
  fun noSelectionAndNoAyahDoesNothing() {
    presenter.selectNextAyah()
    presenter.selectPreviousAyah()

    assertThat(presenter.currentAyahSelection()).isEqualTo(AyahSelection.None)
  }

  private object FakeQuranDataSource : QuranDataSource {
    override val numberOfPages = 2
    override val pageForSuraArray = intArrayOf(1, 2)
    override val suraForPageArray = intArrayOf(1, 2)
    override val ayahForPageArray = intArrayOf(1, 1)
    override val pageForJuzArray = intArrayOf(1)
    override val juzDisplayPageArrayOverride = emptyMap<Int, Int>()
    override val numberOfAyahsForSuraArray = intArrayOf(7, 286)
    override val isMakkiBySuraArray = booleanArrayOf(true, false)
    override val quarterStartByPage = intArrayOf(1, 2)
    override val quartersArray = arrayOf(SuraAyah(1, 1))
    override val manzilPageArray = arrayOf(1)
    override val haveSidelines = false
    override val pagesToSkip = 0
  }
}
