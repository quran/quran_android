package com.quran.mobile.feature.translation.verse

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.quran.labs.androidquran.common.ui.core.QuranTheme

@Immutable
data class TranslationTextStyle(
  val textSize: TextUnit,
  val ayahTextSize: TextUnit,
  val textColor: Color,
  val accentColor: Color,
  val footnoteColor: Color,
  val translatorNameStyle: SpanStyle = SpanStyle(fontWeight = FontWeight.Bold),
  val fontFamily: FontFamily? = null
) {
  companion object {
    @Composable
    @ReadOnlyComposable
    fun forAppTheme(textSize: TextUnit, ayahTextSize: TextUnit): TranslationTextStyle {
      val colors = MaterialTheme.colorScheme
      return TranslationTextStyle(
        textSize = textSize,
        ayahTextSize = ayahTextSize,
        textColor = colors.onSurface,
        accentColor = colors.primary,
        footnoteColor = colors.onSurfaceVariant
      )
    }
  }
}

val LocalTranslationTextStyle = staticCompositionLocalOf<TranslationTextStyle> {
  error("No TranslationTextStyle provided")
}

internal fun TranslationTextStyle.baseTextStyle(): TextStyle =
  TextStyle(color = textColor, fontSize = textSize, textDirection = TextDirection.Content)

@Composable
internal fun TranslationPreviewTheme(content: @Composable () -> Unit) {
  QuranTheme {
    CompositionLocalProvider(
      LocalTranslationTextStyle provides TranslationTextStyle.forAppTheme(15.sp, 15.sp),
      content = content
    )
  }
}
