package com.quran.mobile.feature.ayahmenu.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahmenu.R
import com.quran.mobile.feature.ayahmenu.state.AyahMenuEvent
import com.quran.mobile.feature.ayahmenu.state.AyahMenuState

private val ColumnMinHeight = 64.dp
private val RowMinHeight = 48.dp
private val IconSize = 24.dp
private val MinLabelGap = 8.dp

internal enum class AyahMenuActionsLayout { Full, WithoutCopy, Rows }

internal data class AyahMenuLabelWidths(
  val play: Int,
  val translation: Int,
  val copy: Int?,
  val share: Int?
)

internal fun chooseAyahMenuActionsLayout(
  widths: AyahMenuLabelWidths,
  availableWidth: Int,
  minGap: Int
): AyahMenuActionsLayout {
  val full = listOfNotNull(widths.play, widths.translation, widths.copy, widths.share)
  if (fitsInColumns(full, availableWidth, minGap)) return AyahMenuActionsLayout.Full
  if (widths.copy != null) {
    val withoutCopy = listOfNotNull(widths.play, widths.translation, widths.share)
    if (fitsInColumns(withoutCopy, availableWidth, minGap)) return AyahMenuActionsLayout.WithoutCopy
  }
  return AyahMenuActionsLayout.Rows
}

private fun fitsInColumns(labelWidths: List<Int>, availableWidth: Int, minGap: Int): Boolean {
  val column = availableWidth / labelWidths.size
  return labelWidths.all { it <= column } &&
    labelWidths.zipWithNext().all { (a, b) -> column - (a + b) / 2f >= minGap }
}

@Composable
internal fun AyahMenuActions(
  state: AyahMenuState.Visible,
  onShare: () -> Unit,
  modifier: Modifier = Modifier
) {
  val play = stringResource(R.string.ayahmenu_play)
  val translation = stringResource(R.string.ayahmenu_translation)
  val copy = stringResource(R.string.ayahmenu_copy)
  val share = stringResource(R.string.ayahmenu_share)
  val sharing = state.isSharingEnabled

  val textMeasurer = rememberTextMeasurer()
  val labelStyle = MaterialTheme.typography.labelMedium
  val minGap = with(LocalDensity.current) { MinLabelGap.roundToPx() }

  Column(modifier = modifier.fillMaxWidth()) {
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
      val available = if (constraints.hasBoundedWidth) constraints.maxWidth else Constraints.Infinity
      val layout = remember(play, translation, copy, share, sharing, labelStyle, available, minGap) {
        fun measure(text: String) = textMeasurer.measure(
          text = text,
          style = labelStyle,
          softWrap = false,
          maxLines = 1
        ).size.width
        chooseAyahMenuActionsLayout(
          widths = AyahMenuLabelWidths(
            play = measure(play),
            translation = measure(translation),
            copy = if (sharing) measure(copy) else null,
            share = if (sharing) measure(share) else null
          ),
          availableWidth = available,
          minGap = minGap
        )
      }

      val buttons = buildList {
        add(ActionButton(play, QuranIcons.PlayArrow, MaterialTheme.colorScheme.primary) {
          state.eventSink(AyahMenuEvent.Play)
        })
        add(ActionButton(translation, QuranIcons.Translate, MaterialTheme.colorScheme.onSurfaceVariant) {
          state.eventSink(AyahMenuEvent.ShowTranslation)
        })
        if (sharing && layout == AyahMenuActionsLayout.Full) {
          add(ActionButton(copy, QuranIcons.ContentCopy, MaterialTheme.colorScheme.onSurfaceVariant) {
            state.eventSink(AyahMenuEvent.Copy)
          })
        }
        if (sharing) {
          add(ActionButton(share, QuranIcons.Share, MaterialTheme.colorScheme.onSurfaceVariant, onShare))
        }
      }

      if (layout == AyahMenuActionsLayout.Rows) {
        Column(modifier = Modifier.fillMaxWidth()) {
          buttons.forEach { button ->
            MenuRow(
              icon = button.icon,
              iconTint = button.iconTint,
              label = button.label,
              onClick = button.onClick
            )
          }
        }
      } else {
        Row(modifier = Modifier.fillMaxWidth()) {
          buttons.forEach { button ->
            ColumnButton(button, modifier = Modifier.weight(1f))
          }
        }
      }
    }

    if (state.isRecitationEnabled) {
      MenuRow(
        icon = QuranIcons.Mic,
        iconTint = MaterialTheme.colorScheme.onSurfaceVariant,
        label = stringResource(R.string.ayahmenu_recite),
        onClick = { state.eventSink(AyahMenuEvent.Recite) }
      )
    }
  }
}

@Composable
internal fun AyahMenuShareOptions(
  state: AyahMenuState.Visible,
  onBack: () -> Unit,
  modifier: Modifier = Modifier
) {
  val onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant
  Column(modifier = modifier.fillMaxWidth()) {
    MenuRow(
      icon = QuranIcons.ArrowBack,
      iconTint = onSurfaceVariant,
      label = stringResource(R.string.ayahmenu_share),
      onClick = onBack,
      onClickLabel = stringResource(R.string.ayahmenu_back)
    )
    MenuRow(
      icon = QuranIcons.Share,
      iconTint = onSurfaceVariant,
      label = stringResource(R.string.ayahmenu_share_link),
      onClick = { state.eventSink(AyahMenuEvent.ShareLink) }
    )
    MenuRow(
      icon = QuranIcons.Notes,
      iconTint = onSurfaceVariant,
      label = stringResource(R.string.ayahmenu_share_text),
      onClick = { state.eventSink(AyahMenuEvent.ShareText) }
    )
    MenuRow(
      icon = QuranIcons.ContentCopy,
      iconTint = onSurfaceVariant,
      label = stringResource(R.string.ayahmenu_copy),
      onClick = { state.eventSink(AyahMenuEvent.Copy) }
    )
  }
}

private class ActionButton(
  val label: String,
  val icon: ImageVector,
  val iconTint: Color,
  val onClick: () -> Unit
)

@Composable
private fun ColumnButton(button: ActionButton, modifier: Modifier = Modifier) {
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(8.dp))
      .clickable(role = Role.Button, onClick = button.onClick)
      .heightIn(min = ColumnMinHeight)
      .padding(vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center
  ) {
    Icon(
      imageVector = button.icon,
      contentDescription = null,
      tint = button.iconTint,
      modifier = Modifier.size(IconSize)
    )
    Spacer(modifier = Modifier.size(4.dp))
    Text(
      text = button.label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      softWrap = false,
      textAlign = TextAlign.Center
    )
  }
}

@Composable
private fun MenuRow(
  icon: ImageVector,
  iconTint: Color,
  label: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
  onClickLabel: String? = null
) {
  Row(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(8.dp))
      .clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
      .heightIn(min = RowMinHeight)
      .padding(horizontal = 8.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = iconTint,
      modifier = Modifier.size(IconSize)
    )
    Spacer(modifier = Modifier.width(12.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelLarge,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.weight(1f)
    )
  }
}

private fun previewState(
  isSharingEnabled: Boolean = true,
  isRecitationEnabled: Boolean = false
) = AyahMenuState.Visible(
  start = SuraAyah(2, 255),
  end = SuraAyah(2, 255),
  position = SelectionIndicator.None,
  isSharingEnabled = isSharingEnabled,
  isRecitationEnabled = isRecitationEnabled
)

@Composable
private fun PreviewSurface(width: Int, content: @Composable () -> Unit) {
  QuranTheme {
    Surface(
      color = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(12.dp),
      modifier = Modifier.width(width.dp)
    ) {
      Column(modifier = Modifier.padding(8.dp)) { content() }
    }
  }
}

@Preview
@Composable
private fun AyahMenuActionsPreview() {
  PreviewSurface(320) { AyahMenuActions(previewState(), onShare = {}) }
}

@Preview
@Composable
private fun AyahMenuActionsRecitePreview() {
  PreviewSurface(320) { AyahMenuActions(previewState(isRecitationEnabled = true), onShare = {}) }
}

@Preview
@Composable
private fun AyahMenuActionsNoSharingPreview() {
  PreviewSurface(320) { AyahMenuActions(previewState(isSharingEnabled = false), onShare = {}) }
}

@Preview(fontScale = 1.3f)
@Composable
private fun AyahMenuActionsLargeTextPreview() {
  PreviewSurface(320) { AyahMenuActions(previewState(), onShare = {}) }
}

@Preview(fontScale = 1.3f, locale = "ar")
@Composable
private fun AyahMenuActionsRtlPreview() {
  PreviewSurface(320) { AyahMenuActions(previewState(isRecitationEnabled = true), onShare = {}) }
}

@Preview
@Composable
private fun AyahMenuShareOptionsPreview() {
  PreviewSurface(320) { AyahMenuShareOptions(previewState(), onBack = {}) }
}
