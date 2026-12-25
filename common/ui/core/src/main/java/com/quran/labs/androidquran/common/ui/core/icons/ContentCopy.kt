package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val ContentCopy: ImageVector by lazy {
  materialIcon(name = "Filled.ContentCopy") {
    materialPath {
      moveTo(16.0f, 1.0f)
      horizontalLineTo(4.0f)
      curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
      verticalLineToRelative(14.0f)
      horizontalLineToRelative(2.0f)
      verticalLineTo(3.0f)
      horizontalLineToRelative(12.0f)
      verticalLineTo(1.0f)
      close()
      moveToRelative(3.0f, 4.0f)
      horizontalLineTo(8.0f)
      curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
      verticalLineToRelative(14.0f)
      curveToRelative(0.0f, 1.1f, 0.9f, 2.0f, 2.0f, 2.0f)
      horizontalLineToRelative(11.0f)
      curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
      verticalLineTo(7.0f)
      curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
      close()
      moveToRelative(0.0f, 16.0f)
      horizontalLineTo(8.0f)
      verticalLineTo(7.0f)
      horizontalLineToRelative(11.0f)
      verticalLineToRelative(14.0f)
      close()
    }
  }
}

@Preview
@Composable
private fun ContentCopyIconPreview() {
  Icon(imageVector = ContentCopy, contentDescription = null)
}
