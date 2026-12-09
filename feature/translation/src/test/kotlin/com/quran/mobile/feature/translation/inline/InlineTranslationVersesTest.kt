package com.quran.mobile.feature.translation.inline

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.VerseRange
import com.quran.mobile.feature.translation.verse.LocalTranslationTextStyle
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.TranslationVerseResult
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class InlineTranslationVersesTest {
  @get:Rule val compose = createComposeRule()

  private val first = LocalTranslation(filename = "first", translator = "First")
  private val second = LocalTranslation(filename = "second", translator = "Second")

  @Test
  fun rendersEveryAyahInTheRangeUnderItsReference() {
    val body = verses(listOf(first), 2, 255..256)
    compose.setContent { InlineTranslationVerses(body) }

    compose.onNodeWithText("2:255").assertExists()
    compose.onNodeWithText("first 2:255").assertExists()
    compose.onNodeWithText("2:256").assertExists()
    compose.onNodeWithText("first 2:256").assertExists()
    compose.onNodeWithText("First").assertDoesNotExist()
  }

  @Test
  fun namesTheTranslatorsWhenMoreThanOneIsActive() {
    val body = verses(listOf(first, second), 2, 255..255)
    compose.setContent { InlineTranslationVerses(body) }

    compose.onNodeWithText("First").assertExists()
    compose.onNodeWithText("Second").assertExists()
  }

  @Test
  fun rendersTheReferenceAndTranslationWithTheirConfiguredSizes() {
    val body = verses(listOf(first), 2, 255..255).copy(translationTextSize = 21, ayahTextSize = 17)
    compose.setContent { InlineTranslationVerses(body) }

    assertFontSize("2:255", 17.sp)
    assertFontSize("first 2:255", 21.sp)
  }

  @Test
  fun eachAyahCanBeALazyListItem() {
    val body = verses(listOf(first), 2, 255..256)
    compose.setContent {
      CompositionLocalProvider(LocalTranslationTextStyle provides body.textStyle()) {
        LazyColumn {
          items(body.result.verses, key = { it.ayahId }) { InlineTranslationAyah(it, body.showTranslatorNames) }
        }
      }
    }

    compose.onNodeWithText("2:256").assertExists()
    compose.onNodeWithText("first 2:256").assertExists()
  }

  private fun assertFontSize(text: String, expected: TextUnit) {
    compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
      val results = mutableListOf<TextLayoutResult>()
      getLayout(results)
      assertThat(results.single().layoutInput.style.fontSize).isEqualTo(expected)
    }
  }

  private fun verses(translations: List<LocalTranslation>, sura: Int, ayat: IntRange): InlineTranslationBody.Verses {
    val verses = ayat.map { ayah ->
      val texts = translations.map { AyahTranslation(it, "${it.filename} $sura:$ayah") }
      QuranAyahInfo(sura, ayah, null, texts, sura * 1000 + ayah)
    }
    return InlineTranslationBody.Verses(
      range = VerseRange(sura, ayat.first, sura, ayat.last, ayat.count()),
      result = TranslationVerseResult(translations, verses),
      translationTextSize = 18,
      ayahTextSize = 18
    )
  }
}
