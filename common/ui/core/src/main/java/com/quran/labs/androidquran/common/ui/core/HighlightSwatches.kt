package com.quran.labs.androidquran.common.ui.core

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.common.ui.core.icons.NoHighlightIcon
import com.quran.mobile.common.ui.core.R

private val SwatchSize = 34.dp
private val SwatchMinHeight = 48.dp

@Composable
fun HighlightSwatches(
  highlight: HighlightColor?,
  onSelect: (HighlightColor) -> Unit,
  onClear: () -> Unit,
  modifier: Modifier = Modifier,
  showNoneLabel: Boolean = true,
  isNoneSelected: Boolean = highlight == null
) {
  Row(
    verticalAlignment = Alignment.Top,
    modifier = modifier.selectableGroup()
  ) {
    NoneSwatch(
      isSelected = isNoneSelected,
      showLabel = showNoneLabel,
      onClick = onClear,
      modifier = Modifier.weight(1f)
    )
    HighlightColors.sorted.forEach { spec ->
      ColorSwatch(
        spec = spec,
        isSelected = highlight == spec.highlightColor,
        onClick = { onSelect(spec.highlightColor) },
        modifier = Modifier.weight(1f)
      )
    }
  }
}

@Composable
private fun ColorSwatch(
  spec: HighlightColorSpec,
  isSelected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier
) {
  val name = stringResource(spec.nameResourceId)
  Box(
    contentAlignment = Alignment.TopCenter,
    modifier = modifier
      .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
      .semantics { contentDescription = name }
      .heightIn(min = SwatchMinHeight)
      .padding(vertical = 5.dp)
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(SwatchSize)
        .clip(CircleShape)
        .background(spec.color)
    ) {
      if (isSelected) {
        SelectedCheck(tint = HighlightColors.contentColor)
      }
    }
  }
}

@Composable
private fun NoneSwatch(
  isSelected: Boolean,
  showLabel: Boolean,
  onClick: () -> Unit,
  modifier: Modifier
) {
  val name = stringResource(R.string.highlight_color_none)
  val outlineColor = MaterialTheme.colorScheme.outline
  val density = LocalDensity.current
  val strokeWidth = with(density) { 1.5.dp.toPx() }
  val dashLength = with(density) { 3.dp.toPx() }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier = modifier
      .selectable(selected = isSelected, role = Role.RadioButton, onClick = onClick)
      .semantics {
        if (!showLabel) contentDescription = name
      }
      .heightIn(min = SwatchMinHeight)
      .padding(vertical = 5.dp)
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier
        .size(SwatchSize)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.surface)
        .drawBehind {
          drawCircle(
            color = outlineColor,
            radius = (size.minDimension - strokeWidth) / 2,
            style = Stroke(
              width = strokeWidth,
              pathEffect = PathEffect.dashPathEffect(floatArrayOf(dashLength, dashLength))
            )
          )
        }
    ) {
      if (isSelected) {
        SelectedCheck(tint = outlineColor)
      } else {
        Icon(
          imageVector = NoHighlightIcon,
          contentDescription = null,
          tint = outlineColor,
          modifier = Modifier.size(16.dp)
        )
      }
    }
    if (showLabel) {
      Text(
        text = name,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
      )
    }
  }
}

@Composable
private fun SelectedCheck(tint: Color) {
  Icon(
    imageVector = QuranIcons.Check,
    contentDescription = null,
    tint = tint,
    modifier = Modifier.size(16.dp)
  )
}
