package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.SelectionIndicator
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w427dp-h952dp")
class AyahMenuTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<AyahMenuEvent>()
  private val state = mutableStateOf(menuFor(SuraAyah(2, 33)))

  private fun menuFor(ayah: SuraAyah) = AyahMenuState.Visible(
    start = ayah,
    end = ayah,
    position = SelectionIndicator.None,
    eventSink = { events += it }
  )

  @Test
  fun `the notes row offers to add a note or opens the counted notes`() {
    state.value = state.value.copy(collectionCount = 0)
    compose.setContent { AyahMenu(state.value) }

    compose.onNodeWithText("Add note").assertIsDisplayed().assertTextEquals("Add note").performClick()
    compose.onNodeWithText("Notes").assertDoesNotExist()

    state.value = state.value.copy(end = SuraAyah(2, 35), collectionCount = null, noteCount = 2)
    compose.onNodeWithText("Add note").assertDoesNotExist()
    compose.onNodeWithText("Notes").assertIsDisplayed().assertTextEquals("Notes", "2").performClick()
    compose.runOnIdle {
      assertThat(events).containsExactly(AyahMenuEvent.AddNote, AyahMenuEvent.ShowNotes).inOrder()
    }
  }

  @Test
  fun `share opens its options and back returns to the menu`() {
    compose.setContent { AyahMenu(state.value) }

    compose.onNodeWithText("Share").performClick()
    compose.onNodeWithText("Share text").assertIsDisplayed()
    compose.onNodeWithText("Play").assertDoesNotExist()

    compose.onNodeWithText("Share").performClick()
    compose.onNodeWithText("Play").assertIsDisplayed()
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test
  fun `selecting another ayah leaves the share options`() {
    compose.setContent { AyahMenu(state.value) }
    compose.onNodeWithText("Share").performClick()

    state.value = menuFor(SuraAyah(2, 34))

    compose.onNodeWithText("Play").assertIsDisplayed()
  }
}
