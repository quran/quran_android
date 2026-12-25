package com.quran.labs.androidquran.common.ui.core

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark

@Composable
fun ReadingBookmarkStack(bookmarks: List<ReadingBookmark>, modifier: Modifier = Modifier) {
  Row(
    horizontalArrangement = Arrangement.spacedBy(2.dp),
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier
  ) {
    bookmarks.forEach { bookmark ->
      Icon(
        imageVector = if (bookmark is EmptyReadingBookmark) QuranIcons.BookmarkBorder else QuranIcons.Bookmark,
        contentDescription = null,
        tint = colorResource(ReadingBookmarkSlots[bookmark.slot].colorResourceId),
        modifier = Modifier
          .width(RibbonWidth)
          .requiredSize(IconSize)
      )
    }
  }
}

private val IconSize = 18.dp
private val RibbonWidth = 10.5.dp // the icon without its side margins
