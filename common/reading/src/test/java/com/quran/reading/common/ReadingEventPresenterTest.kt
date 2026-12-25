package com.quran.reading.common

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.source.QuranDataSource
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class ReadingEventPresenterTest {
  private val presenter = ReadingEventPresenter(QuranInfo(FakeQuranDataSource))

  @Test
  fun aJumpLastsThreeSecondsFromWhenItsPageIsShown() = runTest {
    backgroundScope.launch { presenter.expireJumps() }
    presenter.onJump(SuraAyah(2, 6))
    advance(5.seconds)
    assertThat(jumpedAyah).isEqualTo(SuraAyah(2, 6))

    presenter.ayahJumpFlow.value?.onShown()
    advance(2_999.milliseconds)
    assertThat(jumpedAyah).isEqualTo(SuraAyah(2, 6))

    advance(1.milliseconds)
    assertThat(jumpedAyah).isNull()
  }

  @Test
  fun aSecondJumpGetsItsOwnThreeSeconds() = runTest {
    backgroundScope.launch { presenter.expireJumps() }
    presenter.onJump(SuraAyah(2, 6))
    val first = presenter.ayahJumpFlow.value
    first?.onShown()
    advance(2.seconds)

    presenter.onJump(SuraAyah(2, 6))
    assertThat(presenter.ayahJumpFlow.value).isNotEqualTo(first)
    presenter.ayahJumpFlow.value?.onShown()
    advance(2.seconds)
    assertThat(jumpedAyah).isEqualTo(SuraAyah(2, 6))

    advance(1.seconds)
    assertThat(jumpedAyah).isNull()
  }

  @Test
  fun aJumpWhosePageNeverLoadsIsDropped() = runTest {
    backgroundScope.launch { presenter.expireJumps() }
    presenter.onJump(SuraAyah(2, 6))
    advance(13.seconds)
    assertThat(jumpedAyah).isNull()
  }

  @Test
  fun aJumpReplacesTheSelectionAndASelectionReplacesTheJump() {
    val selection = AyahSelection.Ayah(SuraAyah(2, 3), SelectionIndicator.None)
    presenter.onAyahSelection(selection)

    presenter.onJump(SuraAyah(2, 6))
    assertThat(presenter.currentAyahSelection()).isEqualTo(AyahSelection.None)
    assertThat(jumpedAyah).isEqualTo(SuraAyah(2, 6))

    presenter.onAyahSelection(selection)
    assertThat(presenter.currentAyahSelection()).isEqualTo(selection)
    assertThat(jumpedAyah).isNull()
  }

  private val jumpedAyah: SuraAyah?
    get() = presenter.ayahJumpFlow.value?.suraAyah

  private fun TestScope.advance(duration: Duration) {
    runCurrent()
    advanceTimeBy(duration)
    runCurrent()
  }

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
