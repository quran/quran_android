package com.quran.labs.androidquran.dao.bookmark

import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.HighlightColor

sealed class BookmarkRowData {
  data class ReadingBookmarkHeader(val canAdd: Boolean, val isInUse: Boolean) : BookmarkRowData()
  data class ReadingBookmarkItem(val readingBookmark: ReadingBookmark, val isOnlyOne: Boolean) : BookmarkRowData()

  data class RecentPageHeader(val count: Int) : BookmarkRowData()
  data class RecentPage(val recentPage: com.quran.data.model.bookmark.RecentPage) : BookmarkRowData()

  data class HighlightsHeader(val isInUse: Boolean) : BookmarkRowData()
  data class Highlights(val counts: Map<HighlightColor, Int>) : BookmarkRowData()

  data class SavedAyahsHeader(val isInUse: Boolean) : BookmarkRowData()
  data class AllSavedAyahs(val count: Int) : BookmarkRowData()
  data class CollectionItem(val tag: Tag, val count: Int) : BookmarkRowData()
}
