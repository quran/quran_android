package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AyahMenuActionsTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<AyahMenuEvent>()

  private fun state(
    end: SuraAyah = SuraAyah(1, 1),
    isSharingEnabled: Boolean = true,
    isRecitationEnabled: Boolean = false
  ) = AyahMenuState.Visible(
    start = SuraAyah(1, 1),
    end = end,
    position = SelectionIndicator.None,
    isSharingEnabled = isSharingEnabled,
    isRecitationEnabled = isRecitationEnabled,
    eventSink = { events += it }
  )

  private fun show(width: Int, fontScale: Float = 1f, content: @Composable () -> Unit) {
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        QuranTheme {
          Surface { Box(Modifier.width(width.dp)) { content() } }
        }
      }
    }
  }

  private fun leftOf(text: String) =
    compose.onNodeWithText(text).getUnclippedBoundsInRoot().left

  @Test
  fun `wide menu shows four columns side by side`() {
    show(width = 304) { AyahMenuActions(state(), onShare = {}) }
    listOf("Play", "Translation", "Copy", "Share").forEach {
      compose.onNodeWithText(it).assertExists().assertHeightIsAtLeast(64.dp)
    }
    assertThat(leftOf("Play")).isNotEqualTo(leftOf("Translation"))
  }

  @Test
  fun `narrower menu drops copy and keeps three columns`() {
    show(width = 240) { AyahMenuActions(state(), onShare = {}) }
    compose.onNodeWithText("Copy").assertDoesNotExist()
    compose.onNodeWithText("Share").assertExists()
    assertThat(leftOf("Play")).isNotEqualTo(leftOf("Translation"))
  }

  @Test
  fun `very narrow menu falls back to rows`() {
    show(width = 120) { AyahMenuActions(state(), onShare = {}) }
    compose.onNodeWithText("Copy").assertDoesNotExist()
    compose.onNodeWithText("Translation").assertHeightIsAtLeast(48.dp)
    assertThat(leftOf("Play")).isEqualTo(leftOf("Translation"))
    assertThat(leftOf("Play")).isEqualTo(leftOf("Share"))
  }

  @Test
  fun `large text drops copy`() {
    show(width = 304, fontScale = 1.3f) { AyahMenuActions(state(), onShare = {}) }
    compose.onNodeWithText("Copy").assertDoesNotExist()
  }

  @Test
  fun `hidden sharing leaves out copy and share`() {
    show(width = 304) { AyahMenuActions(state(isSharingEnabled = false), onShare = {}) }
    compose.onNodeWithText("Play").assertExists()
    compose.onNodeWithText("Translation").assertExists()
    compose.onNodeWithText("Copy").assertDoesNotExist()
    compose.onNodeWithText("Share").assertDoesNotExist()
  }

  @Test
  fun `recite row is hidden when recitation is disabled`() {
    show(width = 304) { AyahMenuActions(state(), onShare = {}) }
    compose.onNodeWithText("Recite from here").assertDoesNotExist()
  }

  @Test
  fun `recite row sends its event`() {
    show(width = 304) { AyahMenuActions(state(isRecitationEnabled = true), onShare = {}) }
    compose.onNodeWithText("Recite from here").assertHeightIsAtLeast(48.dp).performClick()
    assertThat(events).containsExactly(AyahMenuEvent.Recite)
  }

  @Test
  fun `similar ayat row sends its event`() {
    show(width = 304) { AyahMenuActions(state(), onShare = {}) }
    compose.onNodeWithText("Similar ayat").assertHeightIsAtLeast(48.dp).performClick()
    assertThat(events).containsExactly(AyahMenuEvent.ShowMutashabihat)
  }

  @Test
  fun `similar ayat row is hidden for a range of ayat`() {
    show(width = 304) { AyahMenuActions(state(end = SuraAyah(1, 2)), onShare = {}) }
    compose.onNodeWithText("Similar ayat").assertDoesNotExist()
  }

  @Test
  fun `buttons send their events and share calls onShare`() {
    var shared = 0
    show(width = 304) { AyahMenuActions(state(), onShare = { shared++ }) }
    compose.onNodeWithText("Play").performClick()
    compose.onNodeWithText("Translation").performClick()
    compose.onNodeWithText("Copy").performClick()
    compose.onNodeWithText("Share").performClick()
    assertThat(events).containsExactly(
      AyahMenuEvent.Play, AyahMenuEvent.ShowTranslation, AyahMenuEvent.Copy
    ).inOrder()
    assertThat(shared).isEqualTo(1)
  }

  @Test
  fun `rows layout sends the same events`() {
    var shared = 0
    show(width = 120) { AyahMenuActions(state(), onShare = { shared++ }) }
    compose.onNodeWithText("Play").performClick()
    compose.onNodeWithText("Translation").performClick()
    compose.onNodeWithText("Share").performClick()
    assertThat(events).containsExactly(AyahMenuEvent.Play, AyahMenuEvent.ShowTranslation).inOrder()
    assertThat(shared).isEqualTo(1)
  }

  @Test
  fun `share options go back and send share and copy events`() {
    var back = 0
    show(width = 304) { AyahMenuShareOptions(state(), onBack = { back++ }) }
    compose.onNodeWithText("Share").performClick()
    compose.onNodeWithText("Share link").performClick()
    compose.onNodeWithText("Share text").performClick()
    compose.onNodeWithText("Copy").performClick()
    assertThat(back).isEqualTo(1)
    assertThat(events).containsExactly(
      AyahMenuEvent.ShareLink, AyahMenuEvent.ShareText, AyahMenuEvent.Copy
    ).inOrder()
  }
}
