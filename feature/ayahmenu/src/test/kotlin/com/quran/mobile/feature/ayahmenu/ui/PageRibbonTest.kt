package com.quran.mobile.feature.ayahmenu.ui

import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertLeftPositionInRootIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.click
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkEvent
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import com.quran.page.common.ribbon.PageRibbonSpace
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PageRibbonTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<PageBookmarkEvent>()
  private val labelShifts = mutableListOf<Int>()
  private val state = mutableStateOf(loaded(teal(77)))
  private val space = mutableStateOf(noCutout)

  @Test fun `a tap on the only bookmark clears it`() {
    show()
    val ribbon = compose.onNodeWithContentDescription("Reading bookmark: Teal")
    val semantics = ribbon.fetchSemanticsNode().config
    assertThat(semantics[SemanticsProperties.StateDescription]).isEqualTo("On this page")
    assertThat(semantics[SemanticsActions.OnClick].label).isEqualTo("Clear")

    ribbon.performClick()
    compose.runOnIdle { assertThat(events).containsExactly(PageBookmarkEvent.Clear) }
  }

  @Test fun `a tap opens the card when there are several`() {
    state.value = loaded(teal(77), orange(77))
    show()
    val ribbon = compose.onNodeWithContentDescription("Reading bookmark: Teal, Reading bookmark: Orange")
    assertThat(ribbon.fetchSemanticsNode().config[SemanticsActions.OnClick].label).isNull()

    ribbon.performClick()
    compose.runOnIdle { assertThat(events).isEmpty() }
    compose.onNodeWithText("Clear").performClick()
    compose.onNodeWithText("Clear").assertDoesNotExist()

    ribbon.performClick()
    compose.onNodeWithText("Other reading bookmarks").performClick()
    compose.onNodeWithText("Other reading bookmarks").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(events).containsExactly(PageBookmarkEvent.Clear, PageBookmarkEvent.ShowOthers).inOrder()
    }
  }

  @Test fun `dragging along the ribbon isn't a tap`() {
    space.value = landscape
    show()
    compose.onRoot().performTouchInput { swipe(Offset(16f, 100f), Offset(16f, 30f)) }
    compose.runOnIdle { assertThat(events).isEmpty() }

    compose.onRoot().performTouchInput { click(Offset(16f, 100f)) }
    compose.runOnIdle { assertThat(events).containsExactly(PageBookmarkEvent.Clear) }
  }

  @Test fun `the text beside the ribbon keeps its touches`() {
    space.value = landscape
    show()
    compose.onRoot().performTouchInput {
      click(Offset(33f, 110f))
      longClick(Offset(33f, 110f))
    }
    compose.runOnIdle { assertThat(events).isEmpty() }
  }

  @Test fun `the ribbon is drawn with a tip for each extra bookmark, until it's cleared`() {
    state.value = loaded(teal(77), orange(77))
    show()
    // the ribbon is 34 long here, 4 from the fold
    assertThat(colorAt(12, 10)).isEqualTo(TealOnPage)
    assertThat(colorAt(6, 30)).isEqualTo(OrangeOnPage)
    assertThat(colorAt(30, 10)).isNoneOf(TealOnPage, OrangeOnPage)

    compose.runOnIdle { state.value = loaded(EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.DISTANT_PAST)) }
    assertThat(colorAt(12, 10)).isNoneOf(TealOnPage, OrangeOnPage)
  }

  private fun colorAt(x: Int, y: Int): Int = compose.runOnIdle {
    val page = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(android.graphics.Canvas(page))
    page.getPixel(x, y)
  }

  @Test fun `the ribbon only names the bookmarks on its page`() {
    state.value = loaded(teal(77), orange(3), EmptyReadingBookmark(ReadingBookmarkType.RED, Instant.DISTANT_PAST))
    show()
    compose.onNodeWithContentDescription("Reading bookmark: Teal").performClick()
    compose.onNodeWithText("Other reading bookmarks").assertExists()
  }

  @Test fun `the ribbon is beside the fold, whichever side it's on`() {
    show()
    compose.onNodeWithContentDescription("Reading bookmark: Teal").assertLeftPositionInRootIsEqualTo(0.dp)

    compose.runOnIdle { space.value = noCutout.copy(isFoldOnLeft = false) }
    val pageRight = compose.onRoot().getUnclippedBoundsInRoot().right
    val ribbon = compose.onNodeWithContentDescription("Reading bookmark: Teal").getUnclippedBoundsInRoot()
    assertThat(ribbon.right).isEqualTo(pageRight)
  }

  @Test fun `the label goes back once a cleared ribbon has slid away`() {
    show()
    compose.runOnIdle { assertThat(labelShifts).containsExactly(17) }

    compose.mainClock.autoAdvance = false
    Snapshot.withMutableSnapshot {
      state.value = loaded(EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.DISTANT_PAST))
    }
    compose.mainClock.advanceTimeBy(100)
    compose.onNodeWithContentDescription("Reading bookmark: Teal").assertDoesNotExist()
    assertThat(labelShifts).containsExactly(17)

    compose.mainClock.advanceTimeBy(500)
    assertThat(labelShifts).containsExactly(17, 0).inOrder()
  }

  @Test fun `Undo brings the ribbon back`() {
    show()
    compose.runOnIdle { state.value = loaded(EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.DISTANT_PAST)) }
    compose.onNodeWithContentDescription("Reading bookmark: Teal").assertDoesNotExist()
    compose.runOnIdle { state.value = loaded(teal(77)) }
    compose.onNodeWithContentDescription("Reading bookmark: Teal").assertExists()
    compose.runOnIdle { assertThat(labelShifts).containsExactly(17, 0, 17).inOrder() }
  }

  private lateinit var view: View

  private fun show() = compose.setContent {
    view = LocalView.current
    PageRibbon(state.value, space.value, isNightMode = false, onMoveLabel = { labelShifts += it })
  }

  private fun loaded(suggested: ReadingBookmark, vararg others: ReadingBookmark) = PageBookmarkState.Loaded(
    target = ReadingBookmarkTarget.Page(77),
    bookmarks = AyahMenuReadingBookmarks(
      suggested, suggested is PageReadingBookmark, others.toList().toImmutableList()
    ),
    bookmarksHere = (listOf(suggested) + others)
      .filter { it is PageReadingBookmark && it.page == 77 }
      .toImmutableList(),
    locationResolver = { _, _ -> "Page 77" },
    eventSink = { events += it }
  )

  private fun teal(page: Int) = PageReadingBookmark(ReadingBookmarkType.TEAL, page, Instant.DISTANT_PAST)
  private fun orange(page: Int) = PageReadingBookmark(ReadingBookmarkType.ORANGE, page, Instant.DISTANT_PAST)

  private companion object {
    const val TealOnPage = 0xFF00897B.toInt()
    const val OrangeOnPage = 0xFFEF6C00.toInt()
    val landscape = PageRibbonSpace(
      isFoldOnLeft = true, hasFacingPage = false, margin = 28, labelStart = 38, labelTop = 8, textTop = 60
    )
    val noCutout = PageRibbonSpace(
      isFoldOnLeft = true, hasFacingPage = false, margin = 6, labelStart = 11, labelTop = 0, textTop = 37
    )
  }
}
