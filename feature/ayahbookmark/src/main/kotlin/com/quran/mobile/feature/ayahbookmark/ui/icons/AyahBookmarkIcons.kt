package com.quran.mobile.feature.ayahbookmark.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private const val IconDimension = 24f

// a highlighter/pencil nib, used for the "Highlight" card
internal val HighlightIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "AyahBookmarkHighlight",
    defaultWidth = IconDimension.dp,
    defaultHeight = IconDimension.dp,
    viewportWidth = IconDimension,
    viewportHeight = IconDimension
  ).apply {
    path(
      fill = null,
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 2f,
      strokeLineCap = StrokeCap.Round,
      strokeLineJoin = StrokeJoin.Round
    ) {
      moveTo(4f, 20f)
      lineTo(9f, 20f)
      lineTo(19f, 10f)
      lineTo(14f, 5f)
      lineTo(4f, 15f)
      close()
      moveTo(14f, 5f)
      lineTo(19f, 10f)
    }
  }.build()
}
