package com.quran.labs.androidquran.ui.fragment

import android.content.res.Configuration
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme

/** Tells upgraders where their page bookmarks went. */
@Composable
fun OldPageBookmarksCard(onOpen: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
  val collectionName = stringResource(R.string.old_page_bookmarks)
  Surface(
    shape = RoundedCornerShape(20.dp),
    color = MaterialTheme.colorScheme.secondaryContainer,
    modifier = modifier.fillMaxWidth()
  ) {
    Row {
      Icon(
        imageVector = QuranIcons.MenuBook,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier
          .padding(start = 16.dp, top = 16.dp)
          .size(24.dp)
      )
      Column(
        modifier = Modifier
          .weight(1f)
          .padding(start = 14.dp, top = 16.dp, bottom = 14.dp)
      ) {
        Text(
          text = stringResource(R.string.old_page_bookmarks_card_title),
          style = MaterialTheme.typography.titleMedium,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.semantics { heading() }
        )
        Text(
          text = stringResource(R.string.old_page_bookmarks_card_text, collectionName),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
        )
        Button(onClick = onOpen) {
          Text(text = stringResource(R.string.old_page_bookmarks_card_open, collectionName))
        }
      }
      IconButton(onClick = onDismiss, modifier = Modifier.padding(top = 4.dp)) {
        Icon(
          imageVector = QuranIcons.Close,
          contentDescription = stringResource(R.string.reading_bookmark_dismiss_education),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp)
        )
      }
    }
  }
}

/** The first row inside the collection itself, for anyone who skipped the card. */
@Composable
fun OldPageBookmarksExplanation(modifier: Modifier = Modifier) {
  Column(modifier = modifier) {
    Row(
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
      Icon(
        imageVector = QuranIcons.MenuBook,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(24.dp)
      )
      Text(
        text = stringResource(R.string.old_page_bookmarks_explanation),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 14.dp)
      )
    }
    HorizontalDivider()
  }
}

@Preview
@Preview("dark theme", uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("arabic", locale = "ar")
@Composable
private fun OldPageBookmarksCardPreview() {
  QuranTheme {
    Surface {
      OldPageBookmarksCard(onOpen = {}, onDismiss = {}, modifier = Modifier.padding(12.dp))
    }
  }
}

@Preview
@Composable
private fun OldPageBookmarksExplanationPreview() {
  QuranTheme {
    Surface {
      OldPageBookmarksExplanation()
    }
  }
}
