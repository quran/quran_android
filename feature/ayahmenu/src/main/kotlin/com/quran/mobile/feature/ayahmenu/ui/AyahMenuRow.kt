package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

internal val AyahMenuItemShape = RoundedCornerShape(8.dp)

@Composable
internal fun AyahMenuRow(
  icon: ImageVector,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  iconTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
  iconSize: Dp = 24.dp,
  onClickLabel: String? = null,
  trailing: @Composable RowScope.() -> Unit = {}
) {
  AyahMenuRow(
    leading = { Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(iconSize)) },
    modifier = modifier
      .clip(AyahMenuItemShape)
      .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.titleMedium,
      modifier = Modifier.weight(1f).padding(vertical = 6.dp)
    )
    trailing()
  }
}

@Composable
internal fun AyahMenuRow(
  leading: @Composable () -> Unit,
  modifier: Modifier = Modifier,
  content: @Composable RowScope.() -> Unit
) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .padding(horizontal = 8.dp)
  ) {
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(24.dp)) { leading() }
    content()
  }
}
