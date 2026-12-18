package com.quran.mobile.feature.ayahbookmark.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.common.ui.core.HighlightColors
import com.quran.labs.androidquran.common.ui.core.HighlightSwatches
import com.quran.mobile.feature.ayahbookmark.R
import com.quran.mobile.feature.ayahbookmark.ui.icons.HighlightIcon
import com.quran.mobile.common.ui.core.R as UiCoreR

@Composable
internal fun HighlightRow(
  highlight: HighlightColor?,
  onSelect: (HighlightColor) -> Unit,
  onClear: () -> Unit,
  modifier: Modifier = Modifier
) {
  Column(modifier = modifier) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = HighlightIcon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp)
      )
      Column(
        modifier = Modifier
          .weight(1f)
          .padding(horizontal = 11.dp)
      ) {
        Text(
          text = stringResource(R.string.ayahbookmark_highlight_title),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface
        )
        Text(
          // unlike the reading bookmark above, this one is staged until the sheet closes
          text = stringResource(R.string.ayahbookmark_highlight_saved_on_close),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant
        )
      }
      Text(
        text = highlight.currentLabel(),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }

    HighlightSwatches(
      highlight = highlight,
      onSelect = onSelect,
      onClear = onClear,
      modifier = Modifier.padding(top = 10.dp)
    )
  }
}

@Composable
private fun HighlightColor?.currentLabel(): String {
  return if (this == null) {
    stringResource(UiCoreR.string.highlight_color_none)
  } else {
    stringResource(HighlightColors[this].nameResourceId)
  }
}
