package com.quran.mobile.feature.ayahbookmark.readingbookmark.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetEvent
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetState
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSlotItem
import kotlinx.collections.immutable.persistentListOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class ReadingBookmarkSheetTest {
  @get:Rule val compose = createComposeRule()

  private val events = mutableListOf<ReadingBookmarkSheetEvent>()
  private val twoInUse = ReadingBookmarkSheetState(
    target = ReadingBookmarkTarget.Page(77),
    slots = persistentListOf(placed(ReadingBookmarkType.TEAL), placed(ReadingBookmarkType.RED)),
    newSlot = ReadingBookmarkType.ORANGE,
    targetNameResolver = { _, _ -> "" },
    locationNameResolver = { _, _ -> "" },
    eventSink = { events += it }
  )

  @Test
  fun `the last row adds one, except while renaming or when all three are in use`() {
    val state = mutableStateOf(twoInUse)
    compose.setContent { ReadingBookmarkSheet(state.value) }
    val row = compose.onNodeWithText("New reading bookmark")

    row.performClick()
    compose.runOnIdle { assertThat(events).containsExactly(ReadingBookmarkSheetEvent.StartNew) }

    compose.runOnIdle { state.value = state.value.copy(isEditing = true) }
    row.assertDoesNotExist()

    compose.runOnIdle { state.value = state.value.copy(isEditing = false, newSlot = null) }
    row.assertDoesNotExist()
  }

  @Test
  fun `the last row can be reached in a short window`() {
    compose.setContent {
      Box(modifier = Modifier.height(200.dp)) { ReadingBookmarkSheet(twoInUse) }
    }

    compose.onNodeWithText("New reading bookmark").performScrollTo().assertIsDisplayed().performClick()
    compose.runOnIdle { assertThat(events).containsExactly(ReadingBookmarkSheetEvent.StartNew) }
  }

  private fun placed(slot: ReadingBookmarkType) = ReadingBookmarkSlotItem(
    slot = slot,
    name = null,
    bookmark = PageReadingBookmark(slot, 50, Instant.fromEpochSeconds(1)),
    isAtTarget = false
  )
}
