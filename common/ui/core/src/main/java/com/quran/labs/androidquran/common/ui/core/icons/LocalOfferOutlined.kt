package com.quran.labs.androidquran.common.ui.core.icons

import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview

val LocalOfferOutlined: ImageVector by lazy {
  materialIcon(name = "Outlined.LocalOffer") {
    materialPath {
      moveTo(21.41f, 11.58f)
      lineToRelative(-9.0f, -9.0f)
      curveTo(12.05f, 2.22f, 11.55f, 2.0f, 11.0f, 2.0f)
      horizontalLineTo(4.0f)
      curveToRelative(-1.1f, 0.0f, -2.0f, 0.9f, -2.0f, 2.0f)
      verticalLineToRelative(7.0f)
      curveToRelative(0.0f, 0.55f, 0.22f, 1.05f, 0.59f, 1.42f)
      lineToRelative(9.0f, 9.0f)
      curveToRelative(0.36f, 0.36f, 0.86f, 0.58f, 1.41f, 0.58f)
      reflectiveCurveToRelative(1.05f, -0.22f, 1.41f, -0.59f)
      lineToRelative(7.0f, -7.0f)
      curveToRelative(0.37f, -0.36f, 0.59f, -0.86f, 0.59f, -1.41f)
      reflectiveCurveToRelative(-0.23f, -1.06f, -0.59f, -1.42f)
      close()
      moveTo(13.0f, 20.01f)
      lineTo(4.0f, 11.0f)
      verticalLineTo(4.0f)
      horizontalLineToRelative(7.0f)
      verticalLineToRelative(-0.01f)
      lineToRelative(9.0f, 9.0f)
      lineToRelative(-7.0f, 7.02f)
      close()
    }
    materialPath {
      moveTo(5.0f, 6.5f)
      arcToRelative(1.5f, 1.5f, 0.0f, true, false, 3.0f, 0.0f)
      arcToRelative(1.5f, 1.5f, 0.0f, true, false, -3.0f, 0.0f)
      close()
    }
  }
}

@Preview
@Composable
private fun LocalOfferOutlinedIconPreview() {
  Icon(imageVector = LocalOfferOutlined, contentDescription = null)
}
