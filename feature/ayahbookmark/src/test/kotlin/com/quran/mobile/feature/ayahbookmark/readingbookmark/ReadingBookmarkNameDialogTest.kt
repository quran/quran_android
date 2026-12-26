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
    field.performTextInput("  ")
    add.assertIsNotEnabled()
    field.performImeAction()
    compose.runOnIdle { assertThat(confirmed).isEmpty() }

    field.performTextInput("Hifz")
    compose.runOnIdle { slot = ReadingBookmarkType.RED }
    add.assertIsEnabled().performClick()
    compose.runOnIdle { assertThat(confirmed).containsExactly("Hifz") }
  }

  @Test fun `a rename can remove the name`() {
    show(name = "", isNew = false)
    compose.onNodeWithText("Rename").assertIsEnabled().performClick()
    compose.runOnIdle { assertThat(confirmed).containsExactly(null) }
  }

  private fun show(name: String?, isNew: Boolean) = compose.setContent {
    ReadingBookmarkNameDialog(slot, name, isNew, onConfirm = { confirmed += it }, onDismiss = {})
  }
}
