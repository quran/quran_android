package com.quran.labs.androidquran.ui.readingbookmark

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ToastTextStyles
import com.quran.mobile.common.ui.core.R as CoreR

private val MinTitleWidth = 160.dp

// the space around the word Undo, and all of the close button's
private val UndoSpacing = 12.dp
private val DismissWidth = 46.dp

private const val MaxHeightFraction = 2 / 3f

@Composable
internal fun ReadingBookmarkMovedToast(
  title: String,
  movedFromText: String?,
  body: String?,
  onUndo: (() -> Unit)?,
  onDismiss: (() -> Unit)?,
  modifier: Modifier = Modifier
) {
  BoxWithConstraints(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(13.dp))
      .background(MaterialTheme.colorScheme.inverseSurface)
      .padding(horizontal = 15.dp, vertical = 13.dp)
  ) {
    val undoWidth = if (onUndo == null) 0.dp else textWidth(stringResource(R.string.undo)) + UndoSpacing
    val titleWidth = maxWidth - undoWidth - if (onDismiss == null) 0.dp else DismissWidth
    val hasRoomBesideTitle = titleWidth >= MinTitleWidth * LocalDensity.current.fontScale

    Column(modifier = Modifier.fillMaxWidth().heightIn(max = maxHeight * MaxHeightFraction)) {
      if (hasRoomBesideTitle) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          ToastTitle(title, modifier = Modifier.weight(1f))
          ToastActions(onUndo, onDismiss)
        }
      }
      Column(modifier = Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
        if (!hasRoomBesideTitle) ToastTitle(title)
        if (movedFromText != null) ToastBody(movedFromText, modifier = Modifier.padding(top = 2.dp))
        if (body != null) ToastBody(body, modifier = Modifier.padding(top = 7.dp))
      }
      if (!hasRoomBesideTitle) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          modifier = Modifier.align(Alignment.End).padding(top = 8.dp)
        ) {
          // weighted so that a long Undo wraps rather than pushing the close button out
          ToastActions(onUndo, onDismiss, undoModifier = Modifier.weight(1f, fill = false))
        }
      }
    }
  }
}

@Composable
private fun textWidth(text: String): Dp {
  val width = rememberTextMeasurer().measure(text, ToastTextStyles.title, maxLines = 1).size.width
  return with(LocalDensity.current) { width.toDp() }
}

@Composable
private fun ToastTitle(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    style = ToastTextStyles.title,
    color = MaterialTheme.colorScheme.inverseOnSurface,
    modifier = modifier
  )
}

@Composable
private fun ToastBody(text: String, modifier: Modifier = Modifier) {
  Text(
    text = text,
    style = ToastTextStyles.body,
    color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = ToastTextStyles.BodyAlpha),
    modifier = modifier
  )
}

@Composable
private fun ToastActions(
  onUndo: (() -> Unit)?,
  onDismiss: (() -> Unit)?,
  undoModifier: Modifier = Modifier
) {
  if (onUndo != null) {
    Text(
      text = stringResource(R.string.undo),
      style = ToastTextStyles.title,
      color = MaterialTheme.colorScheme.inversePrimary,
      modifier = undoModifier
        .padding(start = 8.dp)
        .clickable(onClick = onUndo)
        .padding(2.dp)
    )
  }
  if (onDismiss != null) {
    Spacer(modifier = Modifier.width(14.dp))
    Icon(
      imageVector = DismissIcon,
      contentDescription = stringResource(R.string.reading_bookmark_dismiss_education),
      tint = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.6f),
      modifier = Modifier
        .clickable(onClick = onDismiss)
        .padding(9.dp)
        .size(14.dp)
    )
  }
}

@Preview("first move, with the tip")
@Preview("first move, dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("first move, large text", fontScale = 2f)
@Preview("first move in German", locale = "de", widthDp = 360)
@Preview("first move in Arabic", locale = "ar")
@Composable
private fun ReadingBookmarkMovedToastFirstMovePreview() {
  QuranTheme {
    Surface {
      ReadingBookmarkMovedToast(
        title = stringResource(R.string.reading_bookmark_moved_from, "Surah Al-Muṭaffifīn, Ayah 36"),
        movedFromText = null,
        body = stringResource(R.string.reading_bookmark_first_move_tip),
        onUndo = {},
        onDismiss = {},
        modifier = Modifier.padding(14.dp)
      )
    }
  }
}

@Preview("first placement, with the tip")
@Composable
private fun ReadingBookmarkMovedToastFirstPlacementPreview() {
  QuranTheme {
    Surface {
      ReadingBookmarkMovedToast(
        title = stringResource(R.string.reading_bookmark_movable_education_title),
        movedFromText = null,
        body = stringResource(R.string.reading_bookmark_movable_education_body),
        onUndo = {},
        onDismiss = {},
        modifier = Modifier.padding(14.dp)
      )
    }
  }
}

@Preview("only one bookmark, moved")
@Composable
private fun ReadingBookmarkMovedToastOnlyOnePreview() {
  QuranTheme {
    Surface {
      ReadingBookmarkMovedToast(
        title = stringResource(R.string.reading_bookmark_moved_from, "An-Nisāʾ (Page 77)"),
        movedFromText = null,
        body = null,
        onUndo = {},
        onDismiss = null,
        modifier = Modifier.padding(14.dp)
      )
    }
  }
}

@Preview("short, moved from a previous bookmark")
@Composable
private fun ReadingBookmarkMovedToastShortPreview() {
  QuranTheme {
    Surface {
      ReadingBookmarkMovedToast(
        title = stringResource(
          R.string.reading_bookmark_moved_to_title,
          stringResource(CoreR.string.reading_bookmark_teal),
          "Sura An-Nisā' Ayah 1"
        ),
        movedFromText = null,
        body = null,
        onDismiss = null,
        onUndo = {},
        modifier = Modifier.padding(14.dp)
      )
    }
  }
}

@Preview("short, no previous bookmark")
@Composable
private fun ReadingBookmarkMovedToastShortAddedPreview() {
  QuranTheme {
    Surface {
      ReadingBookmarkMovedToast(
        title = stringResource(
          R.string.reading_bookmark_placed_title,
          stringResource(CoreR.string.reading_bookmark_red),
          "An-Nisāʾ (Page 77)"
        ),
        movedFromText = null,
        body = null,
        onUndo = null,
        onDismiss = null,
        modifier = Modifier.padding(14.dp)
      )
    }
  }
}
