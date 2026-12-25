package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val ChatOutlined: ImageVector by lazy {
  materialIcon(name = "Outlined.Chat", autoMirror = true) {
    materialPath {
      moveTo(4.0f, 4.0f)
      horizontalLineToRelative(16.0f)
      verticalLineToRelative(12.0f)
      horizontalLineTo(5.17f)
      lineTo(4.0f, 17.17f)
      verticalLineTo(4.0f)
      moveToRelative(0.0f, -2.0f)
      curveToRelative(-1.1f, 0.0f, -1.99f, 0.9f, -1.99f, 2.0f)
      lineTo(2.0f, 22.0f)
      lineToRelative(4.0f, -4.0f)
      horizontalLineToRelative(14.0f)
      curveToRelative(1.1f, 0.0f, 2.0f, -0.9f, 2.0f, -2.0f)
      verticalLineTo(4.0f)
      curveToRelative(0.0f, -1.1f, -0.9f, -2.0f, -2.0f, -2.0f)
      horizontalLineTo(4.0f)
      close()
      moveToRelative(2.0f, 10.0f)
      horizontalLineToRelative(8.0f)
      verticalLineToRelative(2.0f)
      horizontalLineTo(6.0f)
      verticalLineToRelative(-2.0f)
      close()
      moveToRelative(0.0f, -3.0f)
      horizontalLineToRelative(12.0f)
      verticalLineToRelative(2.0f)
      horizontalLineTo(6.0f)
      verticalLineTo(9.0f)
      close()
      moveToRelative(0.0f, -3.0f)
      horizontalLineToRelative(12.0f)
      verticalLineToRelative(2.0f)
      horizontalLineTo(6.0f)
      verticalLineTo(6.0f)
      close()
    }
  }
}

@Preview
@Composable
private fun ChatOutlinedIconPreview() {
  Icon(imageVector = ChatOutlined, contentDescription = null)
}
