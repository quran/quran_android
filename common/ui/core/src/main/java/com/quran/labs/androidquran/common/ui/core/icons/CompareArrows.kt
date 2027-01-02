package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val CompareArrows: ImageVector by lazy {
  materialIcon(name = "Filled.CompareArrows", autoMirror = true) {
    materialPath {
      moveTo(9.01f, 14.0f)
      horizontalLineTo(2.0f)
      verticalLineToRelative(2.0f)
      horizontalLineToRelative(7.01f)
      verticalLineToRelative(3.0f)
      lineTo(13.0f, 15.0f)
      lineToRelative(-3.99f, -4.0f)
      verticalLineToRelative(3.0f)
      close()
      moveTo(14.99f, 13.0f)
      verticalLineToRelative(-3.0f)
      horizontalLineTo(22.0f)
      verticalLineTo(8.0f)
      horizontalLineToRelative(-7.01f)
      verticalLineTo(5.0f)
      lineTo(11.0f, 9.0f)
      lineToRelative(3.99f, 4.0f)
      close()
    }
  }
}

@Preview
@Composable
private fun CompareArrowsIconPreview() {
  Icon(imageVector = CompareArrows, contentDescription = null)
}
