package com.quran.mobile.feature.translation.verse

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.translation.R
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation

private val tafseerStyle = SpanStyle(fontFamily = FontFamily(Font(R.font.kitab)), fontSize = 1.1.em)

@Composable
fun TranslationVerseBody(
  translations: List<AyahTranslation>,
  showTranslatorNames: Boolean,
  fontSize: TextUnit,
  modifier: Modifier = Modifier
) {
  val style = TextStyle(fontSize = fontSize, textDirection = TextDirection.Content)
  val spacing = with(LocalDensity.current) { if (fontSize.isSp) fontSize.toDp() else 16.dp }
  SelectionContainer(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
      for (ayahTranslation in translations) {
        key(ayahTranslation.translation.filename) {
          if (showTranslatorNames) {
            TranslatorHeading(ayahTranslation.translation.resolveTranslatorName(), style)
          }
          TranslationText(ayahTranslation, style)
        }
      }
    }
  }
}

@Composable
private fun TranslatorHeading(name: String, style: TextStyle) {
  Text(
    text = name,
    modifier = Modifier.fillMaxWidth().semantics { heading() },
    color = MaterialTheme.colorScheme.onSurface,
    style = style,
    fontWeight = FontWeight.Bold
  )
}

@Composable
private fun TranslationText(ayahTranslation: AyahTranslation, style: TextStyle) {
  val ayahColor = MaterialTheme.colorScheme.primary
  val passage = remember(ayahTranslation, ayahColor) { translationText(ayahTranslation, ayahColor) }
  Text(
    text = passage,
    modifier = Modifier.fillMaxWidth(),
    color = MaterialTheme.colorScheme.onSurface,
    style = if (ayahTranslation.translation.languageCode == "ar") {
      // Kitab's stacked marks can extend above the first line.
      style.copy(platformStyle = PlatformTextStyle(includeFontPadding = true))
    } else {
      style
    }
  )
}

private fun translationText(ayahTranslation: AyahTranslation, ayahColor: Color): AnnotatedString {
  val styled = buildAnnotatedString {
    append(ayahTranslation.text)
    if (ayahTranslation.translation.languageCode == "ar") addStyle(tafseerStyle, 0, length)
    for (range in ayahTranslation.ayat) {
      addStyle(SpanStyle(color = ayahColor), range.first, range.last + 1)
    }
  }
  if (ayahTranslation.footnotes.isEmpty()) return styled

  // Ranges refer to the original text. Appending the visible slices carries their styles with them.
  return buildAnnotatedString {
    var start = 0
    for (footnote in ayahTranslation.footnotes.sortedBy { it.first }) {
      if (start < footnote.first) append(styled, start, footnote.first)
      start = maxOf(start, footnote.last + 1)
    }
    if (start < styled.length) append(styled, start, styled.length)
  }
}

private val pickthall = LocalTranslation(filename = "en_pickthall", translator = "Marmaduke Pickthall")
private val englishText = AyahTranslation(pickthall, "Say: He is Allah, the One!")

@Preview(name = "Translator heading", showBackground = true)
@Composable
private fun TranslatorHeadingPreview() {
  QuranTheme {
    TranslatorHeading(pickthall.resolveTranslatorName(), TextStyle(fontSize = 15.sp))
  }
}

@Preview(name = "One translation", showBackground = true, widthDp = 320)
@Composable
private fun EnglishTranslationPreview() {
  QuranTheme {
    TranslationVerseBody(listOf(englishText), showTranslatorNames = false, fontSize = 15.sp)
  }
}

@Preview(name = "English and Arabic tafsir", showBackground = true, widthDp = 320)
@Composable
private fun EnglishAndArabicTranslationPreview() {
  val tafsir = LocalTranslation(filename = "ar_tafsir", translatorForeign = "التفسير", languageCode = "ar")
  val quote = "﴿قُلْ هُوَ اللَّهُ أَحَدٌ﴾"
  val arabicText = AyahTranslation(
    tafsir, "$quote أي هو الواحد المتفرّد بالألوهية، لا شريك له ولا مثيل له.", ayat = listOf(quote.indices)
  )
  QuranTheme {
    TranslationVerseBody(listOf(englishText, arabicText), showTranslatorNames = true, fontSize = 15.sp)
  }
}
