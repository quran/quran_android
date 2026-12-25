package com.quran.labs.androidquran.ui.fragment

import android.content.res.Configuration
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.LocalQuranColors
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import com.quran.labs.androidquran.ui.message
import com.quran.labs.androidquran.ui.titleRes

@Composable
fun BookmarkMigrationNotice(
  failure: LegacyBookmarksMigrator.Failure,
  retrying: Boolean,
  onRetry: () -> Unit,
  onDismiss: () -> Unit,
  modifier: Modifier = Modifier
) {
  val caution = LocalQuranColors.current.caution
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = LocalQuranColors.current.cautionBackground,
    modifier = modifier
      .padding(12.dp)
      .fillMaxWidth()
  ) {
    Row(
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp)
    ) {
      Icon(
        imageVector = QuranIcons.Warning,
        contentDescription = null,
        tint = caution,
        modifier = Modifier.size(22.dp)
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = stringResource(failure.titleRes),
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.SemiBold,
          color = caution
        )
        Text(
          text = failure.message(LocalResources.current),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp)
        )
        if (retrying || failure.canRetry || failure.damaged) {
          Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
              .align(Alignment.End)
              .heightIn(min = 48.dp)
          ) {
            when {
              retrying -> CircularProgressIndicator(
                color = caution,
                strokeWidth = 2.dp,
                modifier = Modifier
                  .padding(horizontal = 24.dp)
                  .size(18.dp)
              )
              failure.canRetry -> NoticeButton(stringResource(R.string.download_retry), onRetry)
              else -> NoticeButton(stringResource(android.R.string.ok), onDismiss)
            }
          }
        } else {
          Spacer(Modifier.height(16.dp))
        }
      }
    }
  }
}

@Composable
private fun NoticeButton(text: String, onClick: () -> Unit) {
  TextButton(onClick = onClick) {
    Text(
      text = text,
      style = MaterialTheme.typography.labelLarge,
      fontWeight = FontWeight.SemiBold,
      color = LocalQuranColors.current.caution
    )
  }
}

@Preview
@Preview("dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun BookmarkMigrationNoticePreview() {
  QuranTheme {
    Surface {
      Column {
        BookmarkMigrationNotice(
          failure = LegacyBookmarksMigrator.Failure(storageFull = false, canRetry = true, damaged = false),
          retrying = false,
          onRetry = {},
          onDismiss = {}
        )
        BookmarkMigrationNotice(
          failure = LegacyBookmarksMigrator.Failure(storageFull = true, canRetry = false, damaged = false),
          retrying = false,
          onRetry = {},
          onDismiss = {}
        )
      }
    }
  }
}
