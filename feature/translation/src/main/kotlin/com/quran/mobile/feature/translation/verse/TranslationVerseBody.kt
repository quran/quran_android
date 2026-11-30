package com.quran.mobile.feature.translation.verse

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.translation.R
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationMetadata

private val tafseerStyle = SpanStyle(fontFamily = FontFamily(Font(R.font.kitab)), fontSize = 1.1.em)

/**
 * Renders one ayah as a single selectable passage, with footnotes collapsed.
 * [texts] follow the display order of [translations] supplied by the verse loader.
 */
@Composable
fun TranslationVerseBody(
  translations: List<LocalTranslation>,
  texts: List<TranslationMetadata>,
  fontSize: TextUnit,
  modifier: Modifier = Modifier
) {
  val ayahColor = MaterialTheme.colorScheme.primary
  val passage = remember(translations, texts, ayahColor) {
    buildAnnotatedString {
      for ((index, translation) in translations.withIndex()) {
        val metadata = texts[index]
        if (metadata.text.isEmpty()) continue
        if (translations.size > 1) {
          if (index > 0) append("\n\n")
          withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(translation.resolveTranslatorName()) }
          append("\n\n")
        }
        appendTranslation(metadata, translation.languageCode, ayahColor)
      }
    }
  }

  SelectionContainer(modifier) {
    Text(
      text = passage,
      modifier = Modifier.fillMaxWidth(),
      color = MaterialTheme.colorScheme.onSurface,
      style = TextStyle(fontSize = fontSize, textDirection = TextDirection.Content)
    )
  }
}

private fun AnnotatedString.Builder.appendTranslation(
  metadata: TranslationMetadata,
  languageCode: String?,
  ayahColor: Color
) {
  val styled = buildAnnotatedString {
    append(metadata.text)
    if (languageCode == "ar") addStyle(tafseerStyle, 0, length)
    for (range in metadata.ayat) {
      addStyle(SpanStyle(color = ayahColor), range.first, range.last + 1)
    }
  }

  // Ranges refer to the original text. Appending the visible slices carries their styles with them.
  var start = 0
  for (footnote in metadata.footnotes.sortedBy { it.first }) {
    if (start < footnote.first) append(styled, start, footnote.first)
    start = maxOf(start, footnote.last + 1)
  }
  if (start < styled.length) append(styled, start, styled.length)
}

private val pickthall = LocalTranslation(filename = "en_pickthall", translator = "Marmaduke Pickthall")
private val englishText = TranslationMetadata(112, 1, "Say: He is Allah, the One!")

@Preview(name = "One translation", showBackground = true, widthDp = 320)
@Composable
private fun EnglishTranslationPreview() {
  QuranTheme {
    TranslationVerseBody(listOf(pickthall), listOf(englishText), fontSize = 15.sp)
  }
}

@Preview(name = "English and Arabic tafsir", showBackground = true, widthDp = 320)
@Composable
private fun EnglishAndArabicTranslationPreview() {
  val tafsir = LocalTranslation(filename = "ar_tafsir", translatorForeign = "التفسير", languageCode = "ar")
  val quote = "﴿قُلْ هُوَ اللَّهُ أَحَدٌ﴾"
  val arabicText = TranslationMetadata(
    112, 1, "$quote أي هو الواحد المتفرّد بالألوهية، لا شريك له ولا مثيل له.", ayat = listOf(quote.indices)
  )
  QuranTheme {
    TranslationVerseBody(listOf(pickthall, tafsir), listOf(englishText, arabicText), fontSize = 15.sp)
  }
}
