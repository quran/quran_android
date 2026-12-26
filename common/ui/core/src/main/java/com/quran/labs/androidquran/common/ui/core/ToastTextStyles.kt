package com.quran.labs.androidquran.common.ui.core

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** Text styles for the toasts [BottomToastHost] shows. */
object ToastTextStyles {
  val title = AppTypography.bodyMedium.copy(
    fontSize = 16.sp,
    lineHeight = 22.sp,
    fontWeight = FontWeight.Bold,
    letterSpacing = 0.1.sp
  )

  val body = AppTypography.bodySmall.copy(
    fontSize = 15.sp,
    lineHeight = 21.sp,
    letterSpacing = 0.25.sp
  )

  const val BodyAlpha = 0.87f
}
