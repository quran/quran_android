package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private const val IconDimension = 24f

internal val NoHighlightIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "AyahBookmarkNoHighlight",
    defaultWidth = IconDimension.dp,
    defaultHeight = IconDimension.dp,
    viewportWidth = IconDimension,
    viewportHeight = IconDimension
  ).apply {
    path(
      fill = null,
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 2f,
      strokeLineCap = StrokeCap.Round
    ) {
      moveTo(6f, 18f)
      lineTo(18f, 6f)
    }
  }.build()
}
