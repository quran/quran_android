package com.quran.labs.androidquran.ui.readingbookmark

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ToastTextStyles
import com.quran.mobile.common.ui.core.R as CoreR

@Composable
internal fun ReadingBookmarkMovedToast(
  title: String,
  movedFromText: String?,
  body: String?,
  onUndo: (() -> Unit)?,
  onDismiss: (() -> Unit)?,
  modifier: Modifier = Modifier
) {
  Column(
    modifier = modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(13.dp))
      .background(MaterialTheme.colorScheme.inverseSurface)
      .padding(horizontal = 15.dp, vertical = 13.dp)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = title,
        style = ToastTextStyles.title,
        color = MaterialTheme.colorScheme.inverseOnSurface,
        modifier = Modifier.weight(1f)
      )
      if (onUndo != null) {
        Text(
          text = stringResource(R.string.undo),
          style = ToastTextStyles.title,
          color = MaterialTheme.colorScheme.inversePrimary,
          modifier = Modifier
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
    if (movedFromText != null) {
      Text(
        text = movedFromText,
        style = ToastTextStyles.body,
        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = ToastTextStyles.BodyAlpha),
        modifier = Modifier.padding(top = 2.dp)
      )
    }
    if (body != null) {
      Text(
        text = body,
        style = ToastTextStyles.body,
        color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = ToastTextStyles.BodyAlpha),
        modifier = Modifier.padding(top = 7.dp)
      )
    }
  }
}

@Preview("first move, with the tip")
@Preview("first move, dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("first move, large text", fontScale = 2f)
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
