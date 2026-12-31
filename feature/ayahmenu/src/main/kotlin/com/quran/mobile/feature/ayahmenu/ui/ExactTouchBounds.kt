package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.unit.DpSize

/** For [LocalViewConfiguration], so that small targets don't take touches from what's beside them. */
@Composable
internal fun rememberExactTouchBounds(): ViewConfiguration {
  val configuration = LocalViewConfiguration.current
  return remember(configuration) {
    object : ViewConfiguration by configuration {
      override val minimumTouchTargetSize = DpSize.Zero
    }
  }
}
