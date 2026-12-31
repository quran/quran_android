package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class PageBookmarkButtonTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<PageBookmarkEvent>()
  private val state = mutableStateOf<PageBookmarkState>(PageBookmarkState.Loading)
  private val ribbon get() = compose.onNodeWithContentDescription("Bookmarks")

  @Test
  fun `the ribbon waits for the bookmarks, then opens a card without changing anything`() {
    compose.setContent { PageBookmarkButton(state.value, "Bookmarks") }
    ribbon.assertIsNotEnabled()

    compose.runOnIdle { state.value = loaded(page = 50) }
    ribbon.assert(hasState("Teal")).performClick()

    compose.onNodeWithText("Move here").assertExists()
    compose.onNodeWithText("Page 42", useUnmergedTree = true).assertExists()
    compose.onNodeWithText("Other reading bookmarks").assertExists()
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test
  fun `each choice acts once and closes the card`() {
    state.value = loaded(page = 50)
    compose.setContent { PageBookmarkButton(state.value, "Bookmarks") }
    ribbon.performClick()
    compose.onNodeWithText("Move here").performClick()
    compose.onNodeWithText("Move here").assertDoesNotExist()

    compose.runOnIdle { state.value = loaded(page = 42) }
    ribbon.assert(hasState("Teal, On this page")).performClick()
    compose.onNodeWithText("On this page").assertExists()
    compose.onNodeWithText("Clear").performClick()
    compose.onNodeWithText("Clear").assertDoesNotExist()

    ribbon.performClick()
    compose.onNodeWithText("Other reading bookmarks").performClick()
    compose.onNodeWithText("Other reading bookmarks").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(events)
        .containsExactly(PageBookmarkEvent.Place, PageBookmarkEvent.Clear, PageBookmarkEvent.ShowOthers)
        .inOrder()
    }
  }

  @Test
  fun `turning the page closes the card`() {
    state.value = loaded(page = 50)
    compose.setContent { PageBookmarkButton(state.value, "Bookmarks") }
    ribbon.performClick()
    compose.onNodeWithText("Move here").assertExists()

    compose.runOnIdle { state.value = loaded(page = 51) }
    compose.onNodeWithText("Move here").assertDoesNotExist()
  }

  @Test
  fun `the card opens below the ribbon and stays on screen`() {
    val position = BelowAnchor(margin = 8)
    val card = IntSize(320, 110)
    fun at(left: Int, width: Int) = position.calculatePosition(
      IntRect(left, 24, left + 48, 72), IntSize(width, 800), LayoutDirection.Ltr, card
    )
    assertThat(at(left = 280, width = 400)).isEqualTo(IntOffset(72, 72))
    assertThat(at(left = 0, width = 400)).isEqualTo(IntOffset(8, 72))
    assertThat(at(left = 500, width = 1000)).isEqualTo(IntOffset(364, 72))
    assertThat(at(left = 0, width = 300)).isEqualTo(IntOffset(8, 72))
  }

  @Test
  fun `the only bookmark moves or clears in one tap`() {
    state.value = loaded(page = 50, hasOther = false)
    compose.setContent { PageBookmarkButton(state.value, "Bookmarks") }
    ribbon.performClick()
    compose.onNodeWithText("Move here").assertDoesNotExist()

    compose.runOnIdle { state.value = loaded(page = 42, hasOther = false) }
    ribbon.performClick()
    compose.onNodeWithText("Clear").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(events).containsExactly(PageBookmarkEvent.Place, PageBookmarkEvent.Clear).inOrder()
    }
  }

  @Test
  fun `a screen reader hears what a tap does, unless it opens the card`() {
    val actions = mutableListOf<String?>()
    state.value = loaded(page = 50, hasOther = false)
    compose.setContent { PageBookmarkButton(state.value, "Bookmarks") }
    for (next in listOf(loaded(page = 50, hasOther = false), loaded(page = 42, hasOther = false), loaded(page = 42))) {
      compose.runOnIdle { state.value = next }
      actions += ribbon.fetchSemanticsNode().config[SemanticsActions.OnClick].label
    }
    assertThat(actions).containsExactly("Move here", "Clear", null).inOrder()
  }

  private fun loaded(page: Int, hasOther: Boolean = true) = PageBookmarkState.Loaded(
    target = ReadingBookmarkTarget.Page(page),
    bookmarks = AyahMenuReadingBookmarks(
      suggested = PageReadingBookmark(ReadingBookmarkType.TEAL, 42, Instant.fromEpochSeconds(1)),
      isSuggestedHere = page == 42,
      others = if (hasOther) {
        persistentListOf(EmptyReadingBookmark(ReadingBookmarkType.ORANGE, Instant.fromEpochSeconds(1)))
      } else {
        persistentListOf()
      }
    ),
    bookmarksHere = persistentListOf(),
    locationResolver = { _, _ -> "Page 42" },
    eventSink = { events += it }
  )

  private fun hasState(description: String) =
    SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, description)
}
