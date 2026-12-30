package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val Add: ImageVector by lazy {
  materialIcon(name = "Filled.Add") {
    materialPath {
      moveTo(19.0f, 13.0f)
      horizontalLineToRelative(-6.0f)
      verticalLineToRelative(6.0f)
      horizontalLineToRelative(-2.0f)
      verticalLineToRelative(-6.0f)
      horizontalLineTo(5.0f)
      verticalLineToRelative(-2.0f)
      horizontalLineToRelative(6.0f)
      verticalLineTo(5.0f)
      horizontalLineToRelative(2.0f)
      verticalLineToRelative(6.0f)
      horizontalLineToRelative(6.0f)
      verticalLineToRelative(2.0f)
      close()
    }
  }
}

@Preview
@Composable
private fun AddIconPreview() {
  Icon(imageVector = Add, contentDescription = null)
}
