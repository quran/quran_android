package com.quran.labs.androidquran.ui.helpers

import android.content.Context
import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import dev.zacsweers.metro.Inject

class BookmarkUIConverter @Inject constructor(
  private val quranRowFactory: QuranRowFactory,
  private val quranInfo: QuranInfo
) {

  fun convertToUIResult(context: Context, rows: List<BookmarkRowData>): List<QuranRow> {
    return rows.map { rowData ->
      when (rowData) {
        is BookmarkRowData.ReadingBookmarkHeader ->
          quranRowFactory.fromReadingBookmarkHeader(context, rowData.count, rowData.canAdd)

        is BookmarkRowData.ReadingBookmarkItem ->
          quranRowFactory.fromReadingBookmark(context, rowData.readingBookmark, rowData.isOnlyOne)

        is BookmarkRowData.RecentPageHeader ->
          quranRowFactory.fromRecentPageHeader(context, rowData.count)

        is BookmarkRowData.RecentPage -> {
          val page = if (quranInfo.isValidPage(rowData.recentPage.page)) {
            rowData.recentPage.page
          } else {
            1
          }
          quranRowFactory.fromCurrentPage(context, page, rowData.recentPage.timestamp)
        }

        is BookmarkRowData.HighlightsHeader ->
          quranRowFactory.fromHighlightsHeader(context, rowData.isCollapsed)

        is BookmarkRowData.HighlightColorItem ->
          quranRowFactory.fromHighlightColor(context, rowData.color, rowData.count)

        BookmarkRowData.CollectionsHeader ->
          quranRowFactory.fromCollectionsHeader(context)

        is BookmarkRowData.SavedAyahs ->
          quranRowFactory.fromSavedAyahs(context, rowData.count)

        is BookmarkRowData.CollectionItem ->
          quranRowFactory.fromCollection(context, rowData.tag, rowData.count)
      }
    }
  }
}
