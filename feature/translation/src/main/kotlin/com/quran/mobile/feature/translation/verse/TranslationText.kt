package com.quran.mobile.feature.translation.verse

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.BaselineShift
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.em
import com.quran.mobile.feature.translation.R
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.TranslationSegment
import com.quran.mobile.translation.verse.segments
import java.text.NumberFormat

private val tafseerStyle = SpanStyle(fontFamily = FontFamily(Font(R.font.kitab)), fontSize = 1.1.em)

sealed interface FootnoteMode {
  data object Hidden : FootnoteMode
  data class Numbered(val expanded: Set<Int>, val onExpand: (Int) -> Unit) : FootnoteMode
}

@Composable
fun TranslatorName(name: String, modifier: Modifier = Modifier) {
  val style = LocalTranslationTextStyle.current
  Text(
    text = name,
    modifier = modifier.fillMaxWidth().semantics { heading() },
    style = style.baseTextStyle().merge(style.translatorNameStyle)
  )
}

@Composable
fun TranslationText(
  ayahTranslation: AyahTranslation,
  modifier: Modifier = Modifier,
  footnotes: FootnoteMode = FootnoteMode.Hidden
) {
  val style = LocalTranslationTextStyle.current
  val locale = LocalConfiguration.current.locales[0]
  val text = remember(ayahTranslation, style, footnotes, locale) {
    val numbers = NumberFormat.getIntegerInstance(locale)
    translationText(ayahTranslation, style, footnotes) { numbers.format(it) }
  }
  Text(
    text = text,
    modifier = modifier.fillMaxWidth(),
    style = if (ayahTranslation.isArabic) {
      // Kitab's stacked marks can extend above the first line.
      style.baseTextStyle().copy(platformStyle = PlatformTextStyle(includeFontPadding = true))
    } else {
      style.baseTextStyle().copy(fontFamily = style.fontFamily)
    }
  )
}

private val AyahTranslation.isArabic: Boolean
  get() = translation.languageCode == "ar"

internal fun translationText(
  ayahTranslation: AyahTranslation,
  style: TranslationTextStyle,
  footnotes: FootnoteMode,
  formatNumber: (Int) -> String
): AnnotatedString {
  val styled = buildAnnotatedString {
    append(ayahTranslation.text)
    if (ayahTranslation.isArabic) addStyle(tafseerStyle, 0, length)
    for (range in ayahTranslation.ayat) {
      addStyle(SpanStyle(color = style.accentColor), range.first, range.last + 1)
    }
  }
  if (ayahTranslation.footnotes.isEmpty()) return styled

  return buildAnnotatedString {
    for (segment in ayahTranslation.segments()) {
      val start = segment.range.first
      val end = segment.range.last + 1
      when (segment) {
        is TranslationSegment.Text -> append(styled, start, end)
        is TranslationSegment.Footnote -> when (footnotes) {
          FootnoteMode.Hidden -> Unit
          is FootnoteMode.Numbered -> if (segment.number in footnotes.expanded) {
            withStyle(SpanStyle(color = style.footnoteColor, fontSize = 0.7.em)) { append(styled, start, end) }
          } else {
            val number = segment.number
            withLink(LinkAnnotation.Clickable("footnote-$number") { footnotes.onExpand(number) }) {
              val numberStyle = SpanStyle(
                color = style.accentColor,
                fontSize = 0.7.em,
                baselineShift = BaselineShift.Superscript
              )
              withStyle(numberStyle) { append(formatNumber(number)) }
            }
          }
        }
      }
    }
  }
}

private val pickthall = LocalTranslation(filename = "en_pickthall", translator = "Marmaduke Pickthall")

@Preview(name = "Translator name", showBackground = true)
@Composable
private fun TranslatorNamePreview() {
  TranslationPreviewTheme {
    TranslatorName(pickthall.resolveTranslatorName())
  }
}

@Preview(name = "Numbered footnote", showBackground = true, widthDp = 320)
@Composable
private fun NumberedFootnotePreview() {
  val text = AyahTranslation(pickthall, "Say: He is Allah[[The God.]], the One!", footnotes = listOf(16..27))
  TranslationPreviewTheme {
    TranslationText(text, footnotes = FootnoteMode.Numbered(expanded = emptySet()) {})
  }
}
