package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.feature.ayahmenu.R
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class AyahMenuRowsTest {
  @get:Rule val compose = createComposeRule()

  private val timestamp = Instant.fromEpochMilliseconds(0)
  private val placed = AyahReadingBookmark(ReadingBookmarkType.ORANGE, 2, 255, timestamp)
  private val location = "Surah Al-Baqarah, Ayah 255"
  private val events = mutableListOf<AyahMenuEvent>()

  @Test
  fun `an unused pin shows Set here and tapping its name places it`() {
    showBookmarks(EmptyReadingBookmark(ReadingBookmarkType.ORANGE, timestamp))
    val name = compose.onNodeWithText("Orange", useUnmergedTree = true)
      .assertContentDescriptionEquals("Reading bookmark: Orange")
      .getUnclippedBoundsInRoot()
    val action = compose.onNodeWithText("Set here", useUnmergedTree = true).getUnclippedBoundsInRoot()
    assertThat(action.bottom > name.top && name.bottom > action.top).isTrue()

    compose.onNodeWithText("Orange").performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.PlaceReadingBookmark) }
  }

  @Test
  fun `a pin elsewhere shows Move here and tapping it places the pin`() {
    showBookmarks(placed.copy(name = "Morning"))

    compose.onNodeWithText("Morning").assertExists()
    compose.onNodeWithText(location, useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Move here").performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.PlaceReadingBookmark) }
  }

  @Test
  fun `only the Clear button clears a pin on this page`() {
    showBookmarks(placed, isHere = true)

    compose.onNodeWithText("Orange")
      .assert(hasText("On this page"))
      .assertContentDescriptionEquals("Reading bookmark: Orange")
      .assertHasNoClickAction()
      .performTouchInput { click() }
    compose.runOnIdle { assertThat(events).isEmpty() }
    compose.onNodeWithText(location).assertDoesNotExist()

    val clear = compose.onNodeWithText("Clear")
    val bounds = clear.getUnclippedBoundsInRoot()
    assertThat((bounds.right - bounds.left).value).isAtLeast(48f)
    assertThat((bounds.bottom - bounds.top).value).isAtLeast(48f)
    clear.performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.ClearReadingBookmark) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `at 1_3x the action moves below a long name and still places the pin`() {
    val name = "Evening recitation and review"
    showBookmarks(placed.copy(name = name), fontScale = 1.3f)

    val label = compose.onNodeWithText(name, useUnmergedTree = true).getUnclippedBoundsInRoot()
    val action = compose.onNodeWithText("Move here", useUnmergedTree = true).getUnclippedBoundsInRoot()
    assertThat(action.top >= label.bottom).isTrue()

    compose.onNodeWithText("Move here").performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.PlaceReadingBookmark) }
  }

  @Test
  fun `other bookmarks opens the other reading bookmarks`() {
    showBookmarks(placed)

    compose.onNodeWithText("Other reading bookmarks").performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.ShowOtherReadingBookmarks) }
  }

  @Test
  @Config(qualifiers = "ar-rEG-ldrtl")
  fun `the tag counts collections in the local numerals and opens them`() {
    val count = mutableIntStateOf(0)
    compose.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        FavoritesRow(isFavorite = false, count = count.intValue)
      }
    }
    val tag = compose.onNodeWithContentDescription("المجموعات").getUnclippedBoundsInRoot()
    val label = compose.onNodeWithText("أضف إلى المفضلة").getUnclippedBoundsInRoot()
    assertThat(tag.right <= label.left).isTrue()

    compose.runOnIdle { count.intValue = 3 }
    val counted = compose.onNodeWithContentDescription("المجموعات, ٣").performClick().getUnclippedBoundsInRoot()
    assertThat(counted.right - counted.left).isGreaterThan(tag.right - tag.left)
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.ShowCollections) }
  }

  @Test
  fun `the Favorites row says what a tap does, whatever other collections have the ayah`() {
    val isFavorite = mutableStateOf(false)
    compose.setContent { FavoritesRow(isFavorite.value, count = 2) }

    compose.onNodeWithText("Add to Favorites").assertTextEquals("Add to Favorites").performClick()

    compose.runOnIdle { isFavorite.value = true }
    compose.onNodeWithText("Remove from Favorites").assertTextEquals("Remove from Favorites").performClick()
    compose.runOnIdle {
      assertThat(events)
        .containsExactly(AyahMenuEvent.AddToFavorites, AyahMenuEvent.RemoveFromFavorites).inOrder()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `the star is filled only for a favorite, whatever other collections have the ayah`() {
    val isFavorite = mutableStateOf(false)
    compose.setContent { FavoritesRow(isFavorite.value, count = 2) }
    assertThat(isStarFilled()).isFalse()

    compose.runOnIdle { isFavorite.value = true }
    assertThat(isStarFilled()).isTrue()
  }

  private fun isStarFilled(): Boolean {
    val pixels = compose.onRoot().captureToImage().toPixelMap()
    val starCenter = with(compose.density) { pixels[20.dp.roundToPx(), 24.dp.roundToPx()] }
    return starCenter != pixels[0, 0]
  }

  @Test
  fun `a press does nothing if the ayah becomes a favorite before the finger lifts`() {
    val isFavorite = mutableStateOf(false)
    compose.setContent { FavoritesRow(isFavorite.value, count = 0) }

    compose.onRoot().performTouchInput { down(centerLeft + Offset(40f, 0f)) }
    compose.runOnIdle { isFavorite.value = true }
    compose.onRoot().performTouchInput { up() }
    compose.runOnIdle { assertThat(events).isEmpty() }

    compose.onNodeWithText("Remove from Favorites").performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.RemoveFromFavorites) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun `at 2x the tag stays beside a wrapped label`() {
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
        Column(modifier = Modifier.width(320.dp).padding(8.dp)) {
          FavoritesRow(isFavorite = true, count = 12)
        }
      }
    }

    val label = compose.onNodeWithText("Remove from Favorites", useUnmergedTree = true).getUnclippedBoundsInRoot()
    val tag = compose.onNodeWithContentDescription("Collections, 12").getUnclippedBoundsInRoot()
    assertThat((label.bottom - label.top).value).isAtLeast(2 * 32f)
    assertThat(tag.right.value).isAtMost(312f)
    assertThat(label.right <= tag.left).isTrue()
  }

  @Test
  fun `the tag has a full size touch target`() {
    compose.setContent {
      Column(modifier = Modifier.width(320.dp).padding(8.dp)) {
        FavoritesRow(isFavorite = false, count = 0)
      }
    }
    compose.onNodeWithContentDescription("Collections")
      .assertTouchWidthIsEqualTo(48.dp)
      .assertTouchHeightIsEqualTo(48.dp)
  }

  @Composable
  private fun FavoritesRow(isFavorite: Boolean, count: Int) {
    AyahMenuFavoritesRow(
      isFavorite = isFavorite,
      otherCollectionCount = count,
      onAdd = { events += AyahMenuEvent.AddToFavorites },
      onRemove = { events += AyahMenuEvent.RemoveFromFavorites },
      onShowCollections = { events += AyahMenuEvent.ShowCollections }
    )
  }

  @Test
  fun `the reading bookmark row sets, moves or removes the suggested one by name`() {
    val unused = EmptyReadingBookmark(ReadingBookmarkType.ORANGE, timestamp)
    val other = EmptyReadingBookmark(ReadingBookmarkType.TEAL, timestamp)
    val bookmarks = mutableStateOf(AyahMenuReadingBookmarks(unused, isSuggestedHere = false, persistentListOf(other)))
    showReadingBookmarkRow(bookmarks)
    val row = compose.onNodeWithText("Reading bookmark")

    row.assertTextEquals("Reading bookmark", "Set \u2068Orange\u2069 here").performClick()

    compose.runOnIdle { bookmarks.value = bookmarks.value.copy(suggested = placed.copy(name = "Morning")) }
    row.assertTextEquals("Reading bookmark", "Move \u2068Morning\u2069 here").performClick()

    compose.runOnIdle { bookmarks.value = bookmarks.value.copy(isSuggestedHere = true) }
    row.assertTextEquals("Reading bookmark", "Remove \u2068Morning\u2069").performClick()
    compose.runOnIdle {
      assertThat(events).containsExactly(
        AyahMenuEvent.PlaceReadingBookmark, AyahMenuEvent.PlaceReadingBookmark, AyahMenuEvent.ClearReadingBookmark
      ).inOrder()
    }
  }

  @Test
  fun `the only reading bookmark says where it moves from instead of its name`() {
    val unused = EmptyReadingBookmark(ReadingBookmarkType.ORANGE, timestamp)
    val bookmarks = mutableStateOf(AyahMenuReadingBookmarks(unused, isSuggestedHere = false, persistentListOf()))
    showReadingBookmarkRow(bookmarks)
    val row = compose.onNodeWithText("Reading bookmark")

    row.assertTextEquals("Reading bookmark", "Set here")
    compose.onNodeWithContentDescription("Other reading bookmarks").assertDoesNotExist()

    compose.runOnIdle { bookmarks.value = bookmarks.value.copy(suggested = placed) }
    row.assertTextEquals("Reading bookmark", "Move here from \u2068$location\u2069").performClick()

    compose.runOnIdle { bookmarks.value = bookmarks.value.copy(isSuggestedHere = true) }
    row.assertTextEquals("Reading bookmark", "Clear").performClick()
    compose.runOnIdle {
      assertThat(events)
        .containsExactly(AyahMenuEvent.PlaceReadingBookmark, AyahMenuEvent.ClearReadingBookmark).inOrder()
    }
  }

  @Test
  fun `the only reading bookmark has a button for adding a second one once it is in use`() {
    val unused = EmptyReadingBookmark(ReadingBookmarkType.TEAL, timestamp)
    val bookmarks = mutableStateOf(AyahMenuReadingBookmarks(unused, isSuggestedHere = false, persistentListOf()))
    showReadingBookmarkRow(bookmarks)
    compose.onNodeWithContentDescription("New reading bookmark").assertDoesNotExist()

    compose.runOnIdle { bookmarks.value = bookmarks.value.copy(suggested = placed, canAddSecond = true) }
    compose.onNodeWithContentDescription("New reading bookmark")
      .assertTouchWidthIsEqualTo(48.dp)
      .assertTouchHeightIsEqualTo(48.dp)
      .performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.AddReadingBookmark) }
  }

  @Test
  fun `the card explains how to keep more once all three are in use`() {
    val bookmarks = mutableStateOf(
      AyahMenuReadingBookmarks(
        placed, isSuggestedHere = false, persistentListOf(EmptyReadingBookmark(ReadingBookmarkType.TEAL, timestamp))
      )
    )
    compose.setContent { CardRows(bookmarks.value) }
    compose.onNodeWithText("Need more?", substring = true).assertDoesNotExist()

    compose.runOnIdle {
      bookmarks.value = bookmarks.value.copy(
        others = persistentListOf(
          EmptyReadingBookmark(ReadingBookmarkType.TEAL, timestamp), EmptyReadingBookmark(ReadingBookmarkType.RED, timestamp)
        )
      )
    }
    compose.onNodeWithText("Need more?", substring = true).assertExists()
  }

  @Test
  fun `the ribbons open the other reading bookmarks`() {
    val others = persistentListOf(
      EmptyReadingBookmark(ReadingBookmarkType.TEAL, timestamp), EmptyReadingBookmark(ReadingBookmarkType.RED, timestamp)
    )
    showReadingBookmarkRow(mutableStateOf(AyahMenuReadingBookmarks(placed, isSuggestedHere = false, others)))

    compose.onNodeWithContentDescription("Other reading bookmarks")
      .assertTouchHeightIsEqualTo(48.dp)
      .performClick()
    compose.runOnIdle { assertThat(events).containsExactly(AyahMenuEvent.ShowOtherReadingBookmarks) }
  }

  private fun showReadingBookmarkRow(bookmarks: State<AyahMenuReadingBookmarks>) {
    compose.setContent {
      Column(modifier = Modifier.width(320.dp).padding(8.dp)) {
        AyahMenuReadingBookmarkRow(
          bookmarks = bookmarks.value,
          ayah = SuraAyah(1, 1),
          locationResolver = { _, _ -> location },
          onPlace = { events += AyahMenuEvent.PlaceReadingBookmark },
          onClear = { events += AyahMenuEvent.ClearReadingBookmark },
          onAdd = { events += AyahMenuEvent.AddReadingBookmark },
          onShowOthers = { events += AyahMenuEvent.ShowOtherReadingBookmarks }
        )
      }
    }
  }

  private fun showBookmarks(suggested: ReadingBookmark, isHere: Boolean = false, fontScale: Float = 1f) {
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
        Column(modifier = Modifier.width(320.dp).padding(8.dp)) {
          CardRows(AyahMenuReadingBookmarks(suggested, isHere, persistentListOf()))
        }
      }
    }
  }

  @Composable
  private fun CardRows(bookmarks: AyahMenuReadingBookmarks) {
    AyahMenuReadingBookmarkRows(
      bookmarks = bookmarks,
      hereLabel = R.string.ayahmenu_reading_bookmark_on_this_page,
      locationResolver = { _, _ -> location },
      onPlace = { events += AyahMenuEvent.PlaceReadingBookmark },
      onClear = { events += AyahMenuEvent.ClearReadingBookmark },
      onShowOthers = { events += AyahMenuEvent.ShowOtherReadingBookmarks }
    )
  }
}
