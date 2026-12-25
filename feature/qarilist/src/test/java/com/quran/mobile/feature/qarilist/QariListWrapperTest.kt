package com.quran.mobile.feature.qarilist

import android.content.Context
import android.content.ContextWrapper
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.audio.Qari
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.mobile.feature.qarilist.di.QariListWrapperInjector
import com.quran.mobile.feature.qarilist.fakes.FakePageProvider
import com.quran.mobile.feature.qarilist.fakes.FakeQariDownloadInfoSource
import com.quran.mobile.feature.qarilist.presenter.QariListPresenter
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class QariListWrapperTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var readerBackPresses = 0
  private var dismissals = 0

  @Before fun setup() {
    compose.runOnUiThread {
      compose.activity.onBackPressedDispatcher.addCallback(compose.activity) { readerBackPresses++ }
    }
  }

  @Test fun `back closes the list and the next back reaches the reader`() {
    showQariList()
    compose.mainClock.advanceTimeBy(1_000)
    compose.onNodeWithText("Select a Qari").assertIsDisplayed()

    pressBack()
    compose.onNodeWithText("Select a Qari").assertDoesNotExist()
    assertThat(dismissals).isEqualTo(1)
    assertThat(readerBackPresses).isEqualTo(0)

    pressBack()
    assertThat(readerBackPresses).isEqualTo(1)
  }

  @Test fun `back while the list is opening still closes it`() {
    compose.mainClock.autoAdvance = false
    showQariList()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(150)
    assertThat(dismissals).isEqualTo(0)

    pressBack()
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertThat(dismissals).isEqualTo(1)

    pressBack()
    assertThat(readerBackPresses).isEqualTo(1)
  }

  @Test fun `the close button closes the list`() {
    showQariList()
    compose.mainClock.advanceTimeBy(1_000)

    compose.onNodeWithContentDescription("Dismiss").performClick()
    compose.waitForIdle()
    assertThat(dismissals).isEqualTo(1)

    pressBack()
    assertThat(readerBackPresses).isEqualTo(1)
  }

  @Test fun `a touch while the list closes still closes it once`() {
    showQariList()
    compose.mainClock.advanceTimeBy(1_000)

    compose.mainClock.autoAdvance = false
    compose.onNodeWithContentDescription("Dismiss").performClick()
    compose.mainClock.advanceTimeBy(64)
    compose.onNodeWithText("Select a Qari").performTouchInput { click() }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    compose.onNodeWithText("Select a Qari").assertDoesNotExist()
    assertThat(dismissals).isEqualTo(1)
    pressBack()
    assertThat(readerBackPresses).isEqualTo(1)
  }

  @Test fun `a swipe while the list opens does not leave it hidden over the reader`() {
    compose.mainClock.autoAdvance = false
    showQariList()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(150)
    compose.onNodeWithText("Select a Qari").performTouchInput { swipeDown() }
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    compose.onNodeWithText("Select a Qari").assertIsDisplayed()
    assertThat(dismissals).isEqualTo(0)
    pressBack()
    assertThat(dismissals).isEqualTo(1)
    pressBack()
    assertThat(readerBackPresses).isEqualTo(1)
  }

  private fun pressBack() {
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    if (compose.mainClock.autoAdvance) compose.waitForIdle()
  }

  private fun showQariList() {
    compose.runOnUiThread {
      val overlay = FrameLayout(compose.activity)
      compose.activity.setContentView(overlay)
      overlay.addView(
        QariListWrapper(InjectingContext(compose.activity), SuraAyah(1, 1), SuraAyah(1, 7)) {
          dismissals++
          overlay.removeAllViews()
        }
      )
    }
  }

  private class InjectingContext(base: Context) : ContextWrapper(base), QariListWrapperInjector {
    override fun injectQariListWrapper(qariListWrapper: QariListWrapper) {
      val qari = Qari(id = 1, nameResource = 0, url = "", path = "", hasGaplessAlternative = false)
      qariListWrapper.qariListPresenter = QariListPresenter(FakeQariDownloadInfoSource())
      qariListWrapper.currentQariManager =
        CurrentQariManager(baseContext, QariUtil(FakePageProvider(listOf(qari))))
    }
  }
}
