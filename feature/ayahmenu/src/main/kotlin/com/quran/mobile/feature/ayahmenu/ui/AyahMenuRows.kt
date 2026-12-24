package com.quran.mobile.feature.ayahmenu.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.common.ui.core.QuranIcons
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkStack
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkIcon
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkOutlineIcon
import com.quran.mobile.feature.ayahmenu.R
import com.quran.mobile.feature.ayahmenu.state.AyahMenuReadingBookmarks
import java.text.NumberFormat
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf

@Composable
internal fun AyahMenuReadingBookmarkRows(
  bookmarks: AyahMenuReadingBookmarks,
  @StringRes hereLabel: Int,
  locationResolver: (Context, ReadingBookmark) -> String?,
  onPlace: () -> Unit,
  onClear: () -> Unit,
  onShowOthers: () -> Unit,
  modifier: Modifier = Modifier
) {
  val context = LocalContext.current
  Column(modifier = modifier) {
    SuggestedReadingBookmarkRow(
      suggested = bookmarks.suggested,
      isHere = bookmarks.isSuggestedHere,
      location = if (bookmarks.isSuggestedHere) {
        stringResource(hereLabel)
      } else {
        remember(context, bookmarks.suggested) { locationResolver(context, bookmarks.suggested) }
      },
      onPlace = onPlace,
      onClear = onClear
    )
    AyahMenuRow(
      leading = { ReadingBookmarkStack(bookmarks.others) },
      modifier = Modifier
        .clip(AyahMenuItemShape)
        .clickable(role = Role.Button, onClick = onShowOthers)
    ) {
      Text(
        text = stringResource(R.string.ayahmenu_other_reading_bookmarks),
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.weight(1f)
      )
      Icon(
        imageVector = QuranIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
  }
}

@Composable
private fun SuggestedReadingBookmarkRow(
  suggested: ReadingBookmark,
  isHere: Boolean,
  location: String?,
  onPlace: () -> Unit,
  onClear: () -> Unit
) {
  val name = ReadingBookmarkSlots.displayName(suggested.slot, suggested.name)
  val accessibilityName = ReadingBookmarkSlots.accessibilityName(suggested.slot, suggested.name)
  val isPlaced = suggested !is EmptyReadingBookmark
  val place = Modifier
    .clip(AyahMenuItemShape)
    .clickable(role = Role.Button, onClick = onPlace)

  AyahMenuRow(
    leading = {
      Icon(
        imageVector = if (isPlaced) BookmarkIcon else BookmarkOutlineIcon,
        contentDescription = null,
        tint = colorResource(ReadingBookmarkSlots[suggested.slot].colorResourceId)
      )
    },
    modifier = if (isHere) Modifier else place
  ) {
    FlowRow(
      horizontalArrangement = Arrangement.SpaceBetween,
      itemVerticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.weight(1f).padding(vertical = if (isHere) 0.dp else 6.dp)
    ) {
      Column(
        modifier = Modifier
          .padding(end = 12.dp)
          .semantics(mergeDescendants = isHere) {}
      ) {
        Text(
          text = name,
          style = MaterialTheme.typography.labelLarge,
          modifier = Modifier.semantics { contentDescription = accessibilityName }
        )
        if (location != null) {
          Text(
            text = location,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
          )
        }
      }
      if (isHere) {
        Box(
          contentAlignment = Alignment.CenterEnd,
          modifier = Modifier
            .clip(AyahMenuItemShape)
            .clickable(role = Role.Button, onClick = onClear)
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
        ) {
          ActionText(R.string.ayahmenu_reading_bookmark_clear)
        }
      } else {
        ActionText(
          if (isPlaced) R.string.ayahmenu_reading_bookmark_move else R.string.ayahmenu_reading_bookmark_set
        )
      }
    }
  }
}

@Composable
private fun ActionText(@StringRes text: Int) {
  Text(
    text = stringResource(text),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.primary
  )
}

@Composable
internal fun AyahMenuBookmarkRow(
  isFavorite: Boolean,
  collectionCount: Int,
  onAdd: () -> Unit,
  onRemove: () -> Unit,
  onShowCollections: () -> Unit,
  modifier: Modifier = Modifier
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.height(IntrinsicSize.Min)
  ) {
    AyahMenuRow(
      icon = if (isFavorite) BookmarkIcon else BookmarkOutlineIcon,
      label = stringResource(
        if (isFavorite) R.string.ayahmenu_remove_from_favorites else R.string.ayahmenu_bookmark_ayah
      ),
      onClick = if (isFavorite) onRemove else onAdd,
      modifier = Modifier.weight(1f)
    )
    VerticalDivider(
      color = MaterialTheme.colorScheme.outlineVariant,
      modifier = Modifier.padding(vertical = 12.dp)
    )
    CollectionsButton(collectionCount, onShowCollections)
  }
}

@Composable
private fun CollectionsButton(count: Int, onClick: () -> Unit) {
  val collections = stringResource(R.string.ayahmenu_collections)
  val description = if (count > 0) "$collections, ${formattedCount(count)}" else collections
  Row(
    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.End),
    verticalAlignment = Alignment.CenterVertically,
    modifier = Modifier
      .clip(AyahMenuItemShape)
      .clickable(role = Role.Button, onClick = onClick)
      .semantics { contentDescription = description }
      .fillMaxHeight()
      .widthIn(min = 48.dp)
      .padding(start = 12.dp, end = 8.dp)
  ) {
    Box(modifier = Modifier.clearAndSetSemantics {}) { MenuCount(count) }
    Icon(
      imageVector = QuranIcons.ChevronRight,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
  }
}

@Composable
internal fun AyahMenuNotesRow(
  count: Int,
  onAdd: () -> Unit,
  onShow: () -> Unit,
  modifier: Modifier = Modifier
) {
  val hasNotes = count > 0
  AyahMenuRow(
    icon = QuranIcons.Chat,
    label = stringResource(if (hasNotes) R.string.ayahmenu_notes else R.string.ayahmenu_add_note),
    onClick = if (hasNotes) onShow else onAdd,
    modifier = modifier
  ) { MenuCount(count) }
}

@Composable
private fun MenuCount(count: Int) {
  if (count <= 0) return
  Text(
    text = formattedCount(count),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant
  )
}

@Composable
private fun formattedCount(count: Int): String {
  val locale = LocalConfiguration.current.locales[0]
  return remember(locale, count) { NumberFormat.getIntegerInstance(locale).format(count) }
}

@Preview(name = "Set here", widthDp = 320)
@Composable
private fun SetReadingBookmarkPreview() {
  AyahMenuRowsPreview(EmptyReadingBookmark(ReadingBookmarkType.ORANGE, Instant.fromEpochMilliseconds(0)))
}

@Preview(name = "Move here with a long name", widthDp = 320, fontScale = 1.3f)
@Composable
private fun MoveReadingBookmarkPreview() {
  AyahMenuRowsPreview(
    AyahReadingBookmark(
      ReadingBookmarkType.ORANGE, 2, 255, Instant.fromEpochMilliseconds(0),
      "Evening recitation and memorization"
    )
  )
}

@Preview(name = "Clear in RTL", widthDp = 320, fontScale = 1.3f, locale = "ar")
@Composable
private fun ClearReadingBookmarkPreview() {
  AyahMenuRowsPreview(
    AyahReadingBookmark(ReadingBookmarkType.ORANGE, 2, 255, Instant.fromEpochMilliseconds(0)),
    isHere = true
  )
}

@Composable
private fun AyahMenuRowsPreview(suggested: ReadingBookmark, isHere: Boolean = false) {
  val others = persistentListOf(
    EmptyReadingBookmark(ReadingBookmarkType.TEAL, suggested.timestamp),
    AyahReadingBookmark(ReadingBookmarkType.RED, 3, 1, suggested.timestamp)
  )
  QuranTheme {
    Surface {
      Column(modifier = Modifier.width(320.dp).padding(8.dp)) {
        AyahMenuReadingBookmarkRows(
          bookmarks = AyahMenuReadingBookmarks(suggested, isHere, others),
          hereLabel = R.string.ayahmenu_reading_bookmark_on_this_ayah,
          locationResolver = { _, _ -> "Surah Al-Baqarah, Ayah 255" },
          onPlace = {},
          onClear = {},
          onShowOthers = {}
        )
        AyahMenuBookmarkRow(
          isFavorite = isHere,
          collectionCount = if (isHere) 3 else 0,
          onAdd = {},
          onRemove = {},
          onShowCollections = {}
        )
        AyahMenuNotesRow(count = 0, onAdd = {}, onShow = {})
      }
    }
  }
}
