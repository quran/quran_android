package com.quran.mobile.feature.translation.inline

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.VerseRange
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.TranslationMetadata
import com.quran.mobile.translation.verse.TranslationVerseResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class InlineTranslationContentTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun loadingPanelShowsManagerWhenTheCatalogIsEmpty() {
    val body = mutableStateOf<InlineTranslationBody>(InlineTranslationBody.Loading)
    var opened = false
    compose.setContent {
      InlineTranslationContent(
        state = InlineTranslationState(emptyList(), emptySet(), body.value) {},
        onNextAyah = {}, onPreviousAyah = {}, onManageTranslations = { opened = true }
      ) { error("No verses to render") }
    }
    val progress = compose.onNode(
      SemanticsMatcher.expectValue(SemanticsProperties.ProgressBarRangeInfo, ProgressBarRangeInfo.Indeterminate)
    )
    progress.assertExists()
    compose.onNodeWithText("Translations").assertDoesNotExist()
    compose.runOnIdle { body.value = InlineTranslationBody.Empty }
    progress.assertDoesNotExist()
    compose.onNodeWithText("Get Translations").performClick()
    compose.runOnIdle { assertThat(opened).isTrue() }
  }

  @Test
  fun loadedPanelRendersVersesAndRoutesPickerAndNavigationActions() {
    val first = LocalTranslation(filename = "first.db", translator = "First")
    val second = LocalTranslation(filename = "second.db", translator = "Second")
    val catalog = listOf(first, second)
    val ayah = QuranAyahInfo(2, 255, null, catalog.map { TranslationMetadata(2, 255, it.filename) }, 262)
    val verses = InlineTranslationBody.Verses(
      VerseRange(2, 255, 2, 255, 1), TranslationVerseResult(catalog, listOf(ayah))
    )
    val selections = mutableListOf<Set<String>>()
    val actions = mutableListOf<String>()
    compose.setContent {
      InlineTranslationContent(
        state = InlineTranslationState(catalog, setOf(first.filename), verses) { selections += it },
        onNextAyah = { actions += "next" },
        onPreviousAyah = { actions += "previous" },
        onManageTranslations = { actions += "manage" }
      ) { Text("${it.range.startSura}:${it.range.startAyah}") }
    }
    compose.onNodeWithText("2:255").assertExists()
    compose.onNodeWithContentDescription("Next").performClick()
    compose.onNodeWithContentDescription("Previous").performClick()
    compose.onNodeWithText("Translations").performClick()
    compose.onNodeWithText("Second").assertIsOff().performClick()
    compose.onNodeWithText("Second").assertIsOn()
    compose.onNodeWithText("First").assertIsOn().performClick()
    compose.onNodeWithText("More Translations").performClick()
    compose.onNodeWithText("More Translations").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(selections).containsExactly(setOf(first.filename, second.filename), setOf(second.filename)).inOrder()
      assertThat(actions).containsExactly("next", "previous", "manage").inOrder()
    }
  }
}
