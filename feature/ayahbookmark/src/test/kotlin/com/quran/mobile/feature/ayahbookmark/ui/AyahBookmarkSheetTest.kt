package com.quran.mobile.feature.ayahbookmark.ui

import android.graphics.Insets
import android.view.WindowInsets
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState.Active
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionItem
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionNameError
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkState
import kotlinx.collections.immutable.toImmutableList
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-w400dp-h800dp-mdpi")
class AyahBookmarkSheetTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<AyahBookmarkEvent>()
  private var dismissals = 0
  private val mounted = mutableStateOf(true)
  private val state = mutableStateOf(sheetState(4))

  @Test fun `opens only when loaded with a collections heading and no other save controls`() {
    state.value = state.value.copy(isLoaded = false)
    showSheet()
    compose.onNodeWithText("Collections").assertDoesNotExist()
    compose.runOnIdle { state.value = sheetState(4) }
    compose.onNodeWithText("Collections").assertIsDisplayed()
      .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    compose.onNodeWithText("Surah Al-Baqarah, Ayah 34").assertIsDisplayed()
    compose.onNodeWithText("Collection 1").assertIsOn().assertHeightIsAtLeast(48.dp)
    compose.onNodeWithText("Collection 4").assertIsDisplayed().performClick()
    compose.onNodeWithText("New collection").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
    for (text in listOf("Saved", "Not saved", "Other reading bookmark", "Not placed yet", "Highlight")) {
      compose.onNodeWithText(text).assertDoesNotExist()
    }
    compose.onNodeWithText("Done").performClick()
    compose.runOnIdle {
      assertThat(dismissals).isEqualTo(1)
      assertThat(events).containsExactly(
        AyahBookmarkEvent.ToggleCollection("4"), AyahBookmarkEvent.Done, AyahBookmarkEvent.SheetClosed
      ).inOrder()
    }
  }

  @Test fun `only the list scrolls while the heading and new collection stay in view`() {
    state.value = sheetState(30)
    showSheet()
    val header = compose.onNodeWithText("Collections").assertIsDisplayed().getUnclippedBoundsInRoot()
    val footer = compose.onNodeWithText("New collection").assertIsDisplayed().getUnclippedBoundsInRoot()
    compose.onNodeWithText("Collection 1").assertIsDisplayed()
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(29)
    compose.onNodeWithText("Collection 30").assertIsDisplayed()
    assertThat(compose.onNodeWithText("Collections").getUnclippedBoundsInRoot()).isEqualTo(header)
    assertThat(compose.onNodeWithText("New collection").getUnclippedBoundsInRoot()).isEqualTo(footer)
  }

  @Test fun `the inline field submits the name and the new row scrolls into view when it arrives`() {
    state.value = sheetState(30)
    showSheet()
    compose.onNodeWithText("New collection").performClick()
    compose.runOnIdle {
      assertThat(events.single()).isEqualTo(AyahBookmarkEvent.StartCreatingCollection)
      state.value = state.value.copy(collectionCreation = Active(""))
    }
    compose.onNode(hasSetTextAction()).assertIsDisplayed().performTextInput("Qiyam")
    compose.onNodeWithText("Create").performClick()
    compose.runOnIdle {
      assertThat(events.last()).isEqualTo(AyahBookmarkEvent.CreateCollection("Qiyam"))
      state.value = sheetState(30).copy(createdCollectionId = "new")
    }
    compose.onNodeWithText("New collection").assertIsDisplayed()
    compose.runOnIdle {
      val row = AyahBookmarkCollectionItem("new", "Qiyam", countLabel = 1, isChecked = true)
      state.value = state.value.copy(collections = (state.value.collections + row).toImmutableList())
    }
    compose.onNodeWithText("Qiyam").assertIsDisplayed().assertIsOn()
  }

  @Test fun `short content wraps and a long sheet opens near seventy percent of the window`() {
    showSheet()
    val height = dialog().getUnclippedBoundsInRoot().bottom
    val header = compose.onNodeWithText("Collections")
    assertThat(header.getUnclippedBoundsInRoot().top > height * 0.5f).isTrue()
    compose.runOnIdle { state.value = sheetState(30) }
    val top = header.getUnclippedBoundsInRoot().top
    assertThat(top > height * 0.25f && top < height * 0.4f).isTrue()
  }

  @Test fun `the name field stays above the keyboard on a long sheet`() {
    state.value = sheetState(30).copy(collectionCreation = Active(""))
    showSheet()
    showKeyboard(360)
    val field = compose.onNode(hasSetTextAction()).assertIsDisplayed().getUnclippedBoundsInRoot()
    assertThat(field.bottom <= dialog().getUnclippedBoundsInRoot().bottom - 360.dp).isTrue()
    compose.onNodeWithText("Collections").assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "en-w800dp-h360dp-land-mdpi")
  fun `a short window makes room for the name and its error above the keyboard`() {
    state.value = sheetState(30)
    showSheet()
    compose.onNodeWithText("Collections").assertIsDisplayed()
    compose.onNodeWithText("New collection").performClick()
    compose.runOnIdle { state.value = state.value.copy(collectionCreation = Active("")) }
    val field = compose.onNode(hasSetTextAction())
    field.performTextInput("Qiyam")
    showKeyboard(220)
    compose.runOnIdle {
      state.value = state.value.copy(
        collectionCreation = Active("Qiyam", nameError = AyahBookmarkCollectionNameError.Unavailable)
      )
    }
    field.assertIsDisplayed().assertIsFocused().assertTextEquals("Qiyam")
    assertThat(field.fetchSemanticsNode().touchBoundsInRoot.height).isAtLeast(48f)
    val error = compose.onNodeWithText("That collection name is unavailable.").assertIsDisplayed()
    assertThat(error.getUnclippedBoundsInRoot().bottom <= 140.dp).isTrue()
    compose.onNodeWithText("Collections").assertDoesNotExist()
    compose.onNodeWithText("Done").assertDoesNotExist()
  }

  @Test fun `resizing while naming keeps the draft and focus as the header changes`() {
    val height = mutableStateOf(480.dp)
    val window = object : WindowInfo {
      override val isWindowFocused = true
      override val containerDpSize get() = DpSize(800.dp, height.value)
    }
    compose.setContent {
      CompositionLocalProvider(LocalWindowInfo provides window) {
        QuranTheme { AyahBookmarkSheet(state.value.copy(collectionCreation = Active(""))) }
      }
    }
    val field = compose.onNode(hasSetTextAction())
    compose.onNodeWithText("Collections").assertIsDisplayed()
    field.performTextInput("Qiyam")
    compose.runOnIdle { height.value = 479.dp }
    compose.onNodeWithText("Collections").assertDoesNotExist()
    field.assertIsFocused().assertTextEquals("Qiyam")
    compose.runOnIdle { height.value = 480.dp }
    compose.onNodeWithText("Collections").assertIsDisplayed()
    field.assertIsFocused().assertTextEquals("Qiyam")
  }

  @Test fun `tapping Done again during the hide animation closes the sheet once`() {
    startClosing()
    compose.onNodeWithText("Done").performTouchInput { click() }
    assertClosedOnce()
  }

  @Test fun `tapping outside during the hide animation closes the sheet once`() {
    startClosing()
    dialog().performTouchInput { click(Offset(centerX, height * 0.1f)) }
    assertClosedOnce()
  }

  @Test fun `disposing the composition during the hide animation does not report dismissal`() {
    startClosing()
    compose.runOnIdle { mounted.value = false }
    compose.mainClock.autoAdvance = true
    compose.onNodeWithText("Collections").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(dismissals).isEqualTo(0)
      assertThat(events).doesNotContain(AyahBookmarkEvent.SheetClosed)
    }
  }

  @Test fun `back closes a long sheet without stopping halfway`() {
    state.value = sheetState(30)
    showSheet()
    compose.runOnIdle {
      val dialog = ShadowDialog.getLatestDialog() as ComponentDialog
      dialog.onBackPressedDispatcher.onBackPressed()
    }
    compose.runOnIdle { assertThat(dismissals).isEqualTo(1) }
  }

  @Test fun `tapping the undimmed area closes the sheet`() {
    showSheet()
    dialog().performTouchInput { click(Offset(centerX, height * 0.1f)) }
    compose.runOnIdle { assertThat(dismissals).isEqualTo(1) }
  }

  @Test fun `swiping down on a long sheet closes it in one gesture`() {
    state.value = sheetState(30)
    showSheet()
    val title = compose.onNodeWithText("Collections").fetchSemanticsNode().boundsInRoot
    dialog().performTouchInput { swipe(title.center, Offset(centerX, height * 0.95f)) }
    compose.runOnIdle { assertThat(dismissals).isEqualTo(1) }
  }

  private fun startClosing() {
    showSheet()
    val done = compose.onNodeWithText("Done").assertIsDisplayed()
    val openTop = done.fetchSemanticsNode().boundsInRoot.top
    compose.mainClock.autoAdvance = false
    done.performTouchInput { click() }
    compose.mainClock.advanceTimeBy(64)
    assertThat(done.fetchSemanticsNode().boundsInRoot.top).isGreaterThan(openTop)
    assertThat(dismissals).isEqualTo(0)
  }

  private fun assertClosedOnce() {
    compose.mainClock.autoAdvance = true
    compose.runOnIdle {
      assertThat(dismissals).isEqualTo(1)
      assertThat(events.count { it == AyahBookmarkEvent.SheetClosed }).isEqualTo(1)
    }
    compose.onNodeWithText("Collections").assertDoesNotExist()
  }

  private fun showKeyboard(height: Int) {
    val window = compose.onNode(hasSetTextAction()).fetchSemanticsNode().root as ViewRootForTest
    val keyboard = WindowInsets.Builder()
      .setVisible(WindowInsets.Type.ime(), true)
      .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
      .build()
    compose.runOnIdle { window.view.rootView.dispatchApplyWindowInsets(keyboard) }
  }

  private fun dialog() = compose.onNode(isRoot() and hasAnyDescendant(hasText("Collections")))

  private fun showSheet() {
    compose.setContent {
      if (mounted.value) {
        QuranTheme {
          AyahBookmark(state.value) {
            dismissals++
            mounted.value = false
          }
        }
      }
    }
  }

  private fun sheetState(count: Int): AyahBookmarkState = AyahBookmarkState(
    ayah = SuraAyah(2, 34),
    isLoaded = true,
    collections = (1..count).map { index ->
      AyahBookmarkCollectionItem(index.toString(), "Collection $index", countLabel = index, isChecked = index == 1)
    }.toImmutableList(),
    suraAyahNameResolver = { _, _ -> "Surah Al-Baqarah, Ayah 34" },
    eventSink = { event ->
      events += event
      if (event == AyahBookmarkEvent.Done) state.value = state.value.copy(isDismissed = true)
    }
  )
}
