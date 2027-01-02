package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Instant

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
    state.value = state.value.copy(otherCollectionCount = 0)
    compose.setContent { AyahMenu(state.value) }

    compose.onNodeWithText("Add note").assertIsDisplayed().assertTextEquals("Add note").performClick()
    compose.onNodeWithText("Notes").assertDoesNotExist()

    state.value = state.value.copy(end = SuraAyah(2, 35), otherCollectionCount = null, noteCount = 2)
    compose.onNodeWithText("Add note").assertDoesNotExist()
    compose.onNodeWithText("Notes").assertIsDisplayed().assertTextEquals("Notes", "2").performClick()
    compose.runOnIdle {
      assertThat(events).containsExactly(AyahMenuEvent.AddNote, AyahMenuEvent.ShowNotes).inOrder()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `one ayah shows a reading bookmark, then Favorites, then notes`() {
    showSingleAyah()

    val tops = listOf("Reading bookmark", "Add to Favorites", "Add note")
      .map { compose.onNodeWithText(it).getUnclippedBoundsInRoot().top }
    assertThat(tops).isInStrictOrder()
    assertThat(menuHeight()).isWithin(1f).of(299f + 48f)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `several ayat leave no row or extra line behind`() {
    showSingleAyah()
    compose.runOnIdle {
      state.value = state.value.copy(end = SuraAyah(2, 35), otherCollectionCount = null, readingBookmarks = null)
    }

    compose.onNodeWithText("Add to Favorites").assertDoesNotExist()
    compose.onNodeWithText("Reading bookmark").assertDoesNotExist()
    compose.onNodeWithContentDescription("Collections").assertDoesNotExist()
    compose.onNodeWithContentDescription("Other reading bookmarks").assertDoesNotExist()
    // the actions, highlights and note rows with one line between each
    assertThat(menuHeight()).isWithin(1f).of(16f + 64f + 9f + 48f + 9f + 48f)
  }

  @Test
  fun `each part of the reading bookmark and Favorites rows sends its own event`() {
    showSingleAyah()

    compose.onNodeWithText("Reading bookmark").performClick()
    compose.onNodeWithContentDescription("Other reading bookmarks").performClick()
    compose.onNodeWithText("Add to Favorites").performClick()
    compose.onNodeWithContentDescription("Collections").performClick()
    compose.runOnIdle { state.value = state.value.copy(isFavorite = true) }
    compose.onNodeWithText("Remove from Favorites").performClick()
    compose.runOnIdle {
      assertThat(events).containsExactly(
        AyahMenuEvent.PlaceReadingBookmark, AyahMenuEvent.ShowOtherReadingBookmarks, AyahMenuEvent.AddToFavorites,
        AyahMenuEvent.ShowCollections, AyahMenuEvent.RemoveFromFavorites
      ).inOrder()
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

  private fun showSingleAyah() {
    val unplaced = ReadingBookmarkType.entries.associateWith { EmptyReadingBookmark(it, Instant.DISTANT_PAST) }
    state.value = state.value.copy(
      otherCollectionCount = 0,
      readingBookmarks = AyahMenuReadingBookmarks(
        suggested = unplaced.getValue(ReadingBookmarkType.ORANGE),
        isSuggestedHere = false,
        others = (unplaced - ReadingBookmarkType.ORANGE).values.toImmutableList()
      )
    )
    compose.setContent { QuranTheme { AyahMenu(state.value, Modifier.testTag("menu")) } }
  }

  private fun menuHeight(): Float =
    compose.onNodeWithTag("menu").getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }
}
