package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.ui.graphics.vector.ImageVector

val CollectionsBookmark: ImageVector by lazy {
  materialIcon(name = "Filled.CollectionsBookmark") {
    materialPath {
      moveTo(4f, 6f)
      horizontalLineTo(2f)
      verticalLineToRelative(14f)
      curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
      horizontalLineToRelative(14f)
      verticalLineToRelative(-2f)
      horizontalLineTo(4f)
      verticalLineTo(6f)
      close()
      moveTo(20f, 2f)
      horizontalLineTo(8f)
      curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
      verticalLineToRelative(12f)
      curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
      horizontalLineToRelative(12f)
      curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
      verticalLineTo(4f)
      curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
      close()
      moveTo(20f, 12f)
      lineToRelative(-2.5f, -1.5f)
      lineTo(15f, 12f)
      verticalLineTo(4f)
      horizontalLineToRelative(5f)
      verticalLineToRelative(8f)
      close()
    }
  }
}
