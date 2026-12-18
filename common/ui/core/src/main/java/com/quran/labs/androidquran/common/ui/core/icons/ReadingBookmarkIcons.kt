package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

private const val IconDimension = 24f

val BookmarkIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "AyahBookmarkGlyph",
    defaultWidth = IconDimension.dp,
    defaultHeight = IconDimension.dp,
    viewportWidth = IconDimension,
    viewportHeight = IconDimension
  ).apply {
    path(fill = SolidColor(Color.Black)) {
      moveTo(6f, 2f)
      lineTo(18f, 2f)
      lineTo(18f, 22f)
      lineTo(12f, 18f)
      lineTo(6f, 22f)
      close()
    }
  }.build()
}

val BookmarkOutlineIcon: ImageVector by lazy {
  ImageVector.Builder(
    name = "AyahBookmarkGlyphOutline",
    defaultWidth = IconDimension.dp,
    defaultHeight = IconDimension.dp,
    viewportWidth = IconDimension,
    viewportHeight = IconDimension
  ).apply {
    path(
      fill = null,
      stroke = SolidColor(Color.Black),
      strokeLineWidth = 2f,
      strokeLineJoin = StrokeJoin.Miter
    ) {
      moveTo(6f, 2f)
      lineTo(18f, 2f)
      lineTo(18f, 22f)
      lineTo(12f, 18f)
      lineTo(6f, 22f)
      close()
    }
  }.build()
}
