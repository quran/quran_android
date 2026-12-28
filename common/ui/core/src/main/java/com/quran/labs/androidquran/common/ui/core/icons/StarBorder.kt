package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val StarBorder: ImageVector by lazy {
  materialIcon(name = "Filled.StarBorder") {
    materialPath {
      moveTo(22.0f, 9.24f)
      lineToRelative(-7.19f, -0.62f)
      lineTo(12.0f, 2.0f)
      lineTo(9.19f, 8.63f)
      lineTo(2.0f, 9.24f)
      lineToRelative(5.46f, 4.73f)
      lineTo(5.82f, 21.0f)
      lineTo(12.0f, 17.27f)
      lineTo(18.18f, 21.0f)
      lineToRelative(-1.63f, -7.03f)
      lineTo(22.0f, 9.24f)
      close()
      moveTo(12.0f, 15.4f)
      lineToRelative(-3.76f, 2.27f)
      lineToRelative(1.0f, -4.28f)
      lineToRelative(-3.32f, -2.88f)
      lineToRelative(4.38f, -0.38f)
      lineTo(12.0f, 6.1f)
      lineToRelative(1.71f, 4.04f)
      lineToRelative(4.38f, 0.38f)
      lineToRelative(-3.32f, 2.88f)
      lineToRelative(1.0f, 4.28f)
      lineTo(12.0f, 15.4f)
      close()
    }
  }
}

@Preview
@Composable
private fun StarBorderIconPreview() {
  Icon(imageVector = StarBorder, contentDescription = null)
}
