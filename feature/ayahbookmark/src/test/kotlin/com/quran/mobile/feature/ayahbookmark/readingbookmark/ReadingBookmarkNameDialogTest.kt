package com.quran.mobile.feature.ayahbookmark.readingbookmark

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ui.ReadingBookmarkNameDialog
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class ReadingBookmarkNameDialogTest {
  @get:Rule val compose = createComposeRule()
  private val confirmed = mutableListOf<String?>()
  private var slot by mutableStateOf(ReadingBookmarkType.TEAL)

  @Test fun `a new bookmark needs a name, which stays when its color changes`() {
    show(name = null, isNew = true)
    val add = compose.onNodeWithText("Add")
    val field = compose.onNode(hasSetTextAction())
    add.assertIsNotEnabled()
    compose.onNodeWithText("Teal").assertDoesNotExist()
    field.performTextInput("  ")
    add.assertIsNotEnabled()
    field.performImeAction()
    compose.runOnIdle { assertThat(confirmed).isEmpty() }

    field.performTextInput("Hifz")
    compose.runOnIdle { slot = ReadingBookmarkType.RED }
    add.assertIsEnabled().performClick()
    compose.runOnIdle { assertThat(confirmed).containsExactly("Hifz") }
  }

  @Test fun `a rename can remove the name of a placed bookmark`() {
    show(name = "", isNew = false)
    compose.onNodeWithText("Teal").assertExists()
    compose.onNodeWithText("Rename").assertIsEnabled().performClick()
    compose.runOnIdle { assertThat(confirmed).containsExactly(null) }
  }

  @Test fun `a rename cannot remove the name of a bookmark without a place`() {
    show(name = "", isNew = false, isNameRequired = true)
    compose.onNodeWithText("Rename").assertIsNotEnabled()
  }

  private fun show(name: String?, isNew: Boolean, isNameRequired: Boolean = isNew) = compose.setContent {
    ReadingBookmarkNameDialog(slot, name, isNew, isNameRequired, onConfirm = { confirmed += it }, onDismiss = {})
  }
}
