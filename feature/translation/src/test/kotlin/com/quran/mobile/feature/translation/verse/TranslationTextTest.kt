package com.quran.mobile.feature.translation.verse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performFirstLinkClick
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class TranslationTextTest {
  @get:Rule val compose = createComposeRule()

  private val text = AyahTranslation(
    LocalTranslation(filename = "en", translator = "English"),
    "Say[[a]] He is[[b]] One",
    footnotes = listOf(14..18, 3..7)
  )

  @Test
  fun hiddenFootnotesAreRemoved() {
    setContent { TranslationText(text) }

    compose.onNodeWithText("Say He is One").assertExists()
  }

  @Test
  fun numberedFootnotesExpandWhenTapped() {
    val expanded = mutableStateOf(emptySet<Int>())
    setContent {
      TranslationText(text, footnotes = FootnoteMode.Numbered(expanded.value) { expanded.value += it })
    }

    compose.onNodeWithText("Say1 He is2 One").performFirstLinkClick()

    compose.onNodeWithText("Say[[a]] He is2 One").assertExists()
    compose.runOnIdle { assertThat(expanded.value).containsExactly(1) }
  }

  private fun setContent(content: @Composable () -> Unit) {
    compose.setContent {
      val style = TranslationTextStyle.forAppTheme(textSize = 18.sp, ayahTextSize = 18.sp)
      CompositionLocalProvider(LocalTranslationTextStyle provides style, content = content)
    }
  }
}
