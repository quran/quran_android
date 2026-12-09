package com.quran.mobile.feature.translation.inline

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.translation.verse.AyahReference
import com.quran.mobile.feature.translation.verse.LocalTranslationTextStyle
import com.quran.mobile.feature.translation.verse.TranslationTextStyle
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.TranslationVerseResult

private val AyahSpacing = 20.dp

@Composable
@ReadOnlyComposable
fun InlineTranslationBody.Verses.textStyle(): TranslationTextStyle =
  TranslationTextStyle.forAppTheme(translationTextSize.sp, ayahTextSize.sp)

@Composable
fun InlineTranslationVerses(verses: InlineTranslationBody.Verses, modifier: Modifier = Modifier) {
  CompositionLocalProvider(LocalTranslationTextStyle provides verses.textStyle()) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(AyahSpacing)) {
      for (ayah in verses.result.verses) {
        key(ayah.ayahId) {
          InlineTranslationAyah(ayah, verses.showTranslatorNames)
        }
      }
    }
  }
}

/** Standalone callers must provide [LocalTranslationTextStyle] for the ayah and its translations. */
@Composable
fun InlineTranslationAyah(ayah: QuranAyahInfo, showTranslatorNames: Boolean, modifier: Modifier = Modifier) {
  Column(modifier, verticalArrangement = Arrangement.spacedBy(AyahSpacing)) {
    AyahReference(ayah.sura, ayah.ayah)
    InlineAyahTranslations(ayah.translations, showTranslatorNames)
  }
}

@Preview(showBackground = true, widthDp = 320)
@Composable
private fun InlineTranslationVersesPreview() {
  val pickthall = LocalTranslation(filename = "en_pickthall", translator = "Marmaduke Pickthall")
  val verses = InlineTranslationBody.Verses(
    range = VerseRange(112, 1, 112, 2, 2),
    result = TranslationVerseResult(
      listOf(pickthall),
      listOf(
        QuranAyahInfo(112, 1, null, listOf(AyahTranslation(pickthall, "Say: He is Allah, the One!")), 6222),
        QuranAyahInfo(112, 2, null, listOf(AyahTranslation(pickthall, "Allah, the eternally Besought of all!")), 6223)
      )
    ),
    translationTextSize = 15,
    ayahTextSize = 15
  )
  QuranTheme {
    InlineTranslationVerses(verses)
  }
}
