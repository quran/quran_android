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
          quranRowFactory.fromReadingBookmarksHeader(context, rowData.canAdd, rowData.isInUse)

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
          quranRowFactory.fromHighlightsHeader(context, rowData.isInUse)

        is BookmarkRowData.Highlights ->
          quranRowFactory.fromHighlights(rowData.counts)

        is BookmarkRowData.SavedAyahsHeader ->
          quranRowFactory.fromSavedAyahsHeader(context, rowData.isInUse)

        is BookmarkRowData.AllSavedAyahs ->
          quranRowFactory.fromAllSavedAyahs(context, rowData.count)

        is BookmarkRowData.CollectionItem ->
          quranRowFactory.fromCollection(context, rowData.tag, rowData.count)
      }
    }
  }
}
