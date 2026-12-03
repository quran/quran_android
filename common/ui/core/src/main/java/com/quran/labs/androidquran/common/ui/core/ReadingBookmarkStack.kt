package com.quran.labs.androidquran.common.ui.core

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkIcon
import com.quran.labs.androidquran.common.ui.core.icons.BookmarkOutlineIcon

@Composable
fun ReadingBookmarkStack(bookmarks: List<ReadingBookmark>, modifier: Modifier = Modifier) {
  val width = if (bookmarks.isEmpty()) 0.dp else GlyphSize + (GlyphSize - GlyphOverlap) * (bookmarks.size - 1)
  Row(
    verticalAlignment = Alignment.CenterVertically,
    modifier = modifier.width(width)
  ) {
    bookmarks.forEachIndexed { index, bookmark ->
      Icon(
        imageVector = if (bookmark is EmptyReadingBookmark) BookmarkOutlineIcon else BookmarkIcon,
        contentDescription = null,
        tint = colorResource(ReadingBookmarkSlots[bookmark.slot].colorResourceId),
        modifier = Modifier
          .offset(x = -GlyphOverlap * index)
          .size(GlyphSize)
      )
    }
  }
}

private val GlyphSize = 14.dp
private val GlyphOverlap = 5.dp
