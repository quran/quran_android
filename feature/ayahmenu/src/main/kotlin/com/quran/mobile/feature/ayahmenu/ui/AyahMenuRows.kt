package com.quran.mobile.feature.ayahmenu.ui

import android.content.Context
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.isAt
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
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.weight(1f).padding(vertical = 6.dp)
      )
      Icon(
        imageVector = QuranIcons.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
      )
    }
    if (bookmarks.areAllInUse) {
      Text(
        text = stringResource(R.string.ayahmenu_reading_bookmarks_need_more),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 44.dp, end = 8.dp, top = 2.dp, bottom = 8.dp)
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
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.semantics { contentDescription = accessibilityName }
        )
        if (location != null) {
          Text(
            text = location,
            style = MaterialTheme.typography.bodyMedium,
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
    style = MaterialTheme.typography.titleMedium,
    color = MaterialTheme.colorScheme.primary
  )
}

@Composable
internal fun AyahMenuFavoritesRow(
  isFavorite: Boolean,
  otherCollectionCount: Int,
  onAdd: () -> Unit,
  onRemove: () -> Unit,
  onShowCollections: () -> Unit,
  modifier: Modifier = Modifier
) {
  val collections = stringResource(R.string.ayahmenu_collections)
  val hasCollections = otherCollectionCount > 0
  SplitRow(
    icon = if (isFavorite) QuranIcons.Star else QuranIcons.StarBorder,
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
    title = stringResource(
      if (isFavorite) R.string.ayahmenu_remove_from_favorites else R.string.ayahmenu_add_to_favorites
    ),
    onClick = if (isFavorite) onRemove else onAdd,
    buttonDescription = if (hasCollections) "$collections, ${formattedCount(otherCollectionCount)}" else collections,
    onButtonClick = onShowCollections,
    modifier = modifier
  ) {
    Icon(
      imageVector = if (hasCollections) QuranIcons.LocalOffer else QuranIcons.LocalOfferOutlined,
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = if (hasCollections) 3.dp else 0.dp).size(20.dp)
    )
    if (hasCollections) {
      Box(modifier = Modifier.padding(start = 4.dp, end = 3.dp).clearAndSetSemantics {}) {
        MenuCount(otherCollectionCount)
      }
    }
  }
}

@Composable
internal fun AyahMenuReadingBookmarkRow(
  bookmarks: AyahMenuReadingBookmarks,
  ayah: SuraAyah,
  locationResolver: (Context, ReadingBookmark) -> String?,
  onPlace: () -> Unit,
  onClear: () -> Unit,
  onAdd: () -> Unit,
  onShowOthers: () -> Unit,
  modifier: Modifier = Modifier
) {
  val suggested = bookmarks.suggested
  val isHere = bookmarks.isSuggestedHere
  // isolated, so a name in another script keeps its own order
  val name = "\u2068${ReadingBookmarkSlots.displayName(suggested.slot, suggested.name)}\u2069"
  val context = LocalContext.current
  val location = remember(context, suggested) { locationResolver(context, suggested) }
  val isOnlyOne = bookmarks.isOnlyOne
  val action = when {
    isHere && isOnlyOne -> stringResource(R.string.ayahmenu_reading_bookmark_clear)
    isHere -> stringResource(R.string.ayahmenu_reading_bookmark_remove_named, name)
    suggested is EmptyReadingBookmark && isOnlyOne -> stringResource(R.string.ayahmenu_reading_bookmark_set)
    suggested is EmptyReadingBookmark -> stringResource(R.string.ayahmenu_reading_bookmark_set_named, name)
    isOnlyOne -> stringResource(R.string.ayahmenu_reading_bookmark_move_from, "\u2068$location\u2069")
    else -> stringResource(R.string.ayahmenu_reading_bookmark_move_named, name)
  }
  SplitRow(
    icon = ribbon(isHere),
    tint = colorResource(ReadingBookmarkSlots[suggested.slot].colorResourceId),
    title = stringResource(R.string.ayahmenu_reading_bookmark),
    action = action,
    onClick = if (isHere) onClear else onPlace,
    buttonDescription = stringResource(
      if (isOnlyOne) R.string.ayahmenu_new_reading_bookmark else R.string.ayahmenu_other_reading_bookmarks
    ),
    onButtonClick = if (isOnlyOne) onAdd.takeIf { bookmarks.canAddSecond } else onShowOthers,
    modifier = modifier
  ) {
    if (isOnlyOne) {
      Icon(
        imageVector = QuranIcons.Add,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp)
      )
    }
    bookmarks.others.forEach { bookmark ->
      Icon(
        imageVector = ribbon(isFilled = bookmark.isAt(ReadingBookmarkTarget.Ayah(ayah))),
        contentDescription = null,
        tint = colorResource(ReadingBookmarkSlots[bookmark.slot].colorResourceId),
        // leaves out the icon's side margins
        modifier = Modifier.width(10.5.dp).requiredSize(18.dp)
      )
    }
  }
}

private fun ribbon(isFilled: Boolean): ImageVector =
  if (isFilled) QuranIcons.Bookmark else QuranIcons.BookmarkBorder

/** A row that acts in one tap, with a round button at its end for any other choices. */
@Composable
private fun SplitRow(
  icon: ImageVector,
  tint: Color,
  title: String,
  onClick: () -> Unit,
  buttonDescription: String,
  onButtonClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
  action: String? = null,
  button: @Composable RowScope.() -> Unit
) {
  Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier) {
    // a change landing mid-press cancels it rather than doing something else
    key(title, action, tint) {
      AyahMenuRow(
        leading = { Icon(icon, contentDescription = null, tint = tint) },
        modifier = Modifier
          .weight(1f)
          .clip(AyahMenuItemShape)
          .clickable(role = Role.Button, onClick = onClick)
      ) {
        Column(modifier = Modifier.weight(1f).padding(vertical = 6.dp)) {
          Text(text = title, style = MaterialTheme.typography.titleMedium)
          if (action != null) {
            Text(
              text = action,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant
            )
          }
        }
      }
    }
    if (onButtonClick != null) Row(
      horizontalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterHorizontally),
      verticalAlignment = Alignment.CenterVertically,
      modifier = Modifier
        .padding(start = 10.dp, end = 2.dp)
        .clip(CircleShape)
        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
        .clickable(role = Role.Button, onClick = onButtonClick)
        .semantics { contentDescription = buttonDescription }
        .sizeIn(minWidth = 36.dp, minHeight = 36.dp)
        .padding(horizontal = 8.dp),
      content = button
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
    icon = if (hasNotes) QuranIcons.Chat else QuranIcons.ChatOutlined,
    iconSize = 22.dp,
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
        AyahMenuReadingBookmarkRow(
          bookmarks = AyahMenuReadingBookmarks(suggested, isHere, others),
          ayah = SuraAyah(2, 255),
          locationResolver = { _, _ -> "Al-Baqarah, Ayah 255" },
          onPlace = {},
          onClear = {},
          onAdd = {},
          onShowOthers = {}
        )
        AyahMenuFavoritesRow(
          isFavorite = isHere,
          otherCollectionCount = if (isHere) 3 else 0,
          onAdd = {},
          onRemove = {},
          onShowCollections = {}
        )
        AyahMenuNotesRow(count = 0, onAdd = {}, onShow = {})
      }
    }
  }
}
