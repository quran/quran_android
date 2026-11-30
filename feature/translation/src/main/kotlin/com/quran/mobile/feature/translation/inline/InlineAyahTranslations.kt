package com.quran.mobile.feature.translation.inline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.mobile.feature.translation.verse.LocalTranslationTextStyle
import com.quran.mobile.feature.translation.verse.TranslationPreviewTheme
import com.quran.mobile.feature.translation.verse.TranslationText
import com.quran.mobile.feature.translation.verse.TranslatorName
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation

@Composable
fun InlineAyahTranslations(
  translations: List<AyahTranslation>,
  showTranslatorNames: Boolean,
  modifier: Modifier = Modifier
) {
  val textSize = LocalTranslationTextStyle.current.textSize
  val spacing = with(LocalDensity.current) { if (textSize.isSp) textSize.toDp() else 16.dp }
  SelectionContainer(modifier) {
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
      for (ayahTranslation in translations) {
        key(ayahTranslation.translation.filename) {
          if (showTranslatorNames) {
            TranslatorName(ayahTranslation.translation.resolveTranslatorName())
          }
          TranslationText(ayahTranslation)
        }
      }
    }
  }
}

private val pickthall = LocalTranslation(filename = "en_pickthall", translator = "Marmaduke Pickthall")
private val englishText = AyahTranslation(pickthall, "Say: He is Allah, the One!")

@Preview(name = "One translation", showBackground = true, widthDp = 320)
@Composable
private fun EnglishTranslationPreview() {
  TranslationPreviewTheme {
    InlineAyahTranslations(listOf(englishText), showTranslatorNames = false)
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
  TranslationPreviewTheme {
    InlineAyahTranslations(listOf(englishText, arabicText), showTranslatorNames = true)
  }
}
