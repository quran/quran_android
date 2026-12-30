package com.quran.mobile.feature.sync

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.quran.labs.androidquran.common.ui.core.LocalQuranColors

/** Colors of the account cards in Settings. */
@Immutable
internal class AccountCardColors(
  val background: Color,
  val text: Color,
  val secondaryText: Color,
  val divider: Color,
  /** Behind the avatar's initials and the sync button. */
  val accentBackground: Color,
  val success: Color
)

private val DarkAccountCardColors = AccountCardColors(
  background = Color(0xFF303030),
  text = Color.White,
  secondaryText = Color.White.copy(alpha = 0.7f),
  divider = Color.White.copy(alpha = 0.12f),
  accentBackground = Color.White.copy(alpha = 0.1f),
  success = Color(0xFF81C784)
)

@Composable
internal fun accountCardColors(): AccountCardColors {
  val colors = MaterialTheme.colorScheme
  if (colors.surface.luminance() < 0.5f) return DarkAccountCardColors
  return AccountCardColors(
    background = colors.secondaryContainer,
    text = colors.onSecondaryContainer,
    secondaryText = colors.onSurfaceVariant,
    divider = colors.outlineVariant,
    accentBackground = colors.primary.copy(alpha = 0.1f),
    success = LocalQuranColors.current.success
  )
}
