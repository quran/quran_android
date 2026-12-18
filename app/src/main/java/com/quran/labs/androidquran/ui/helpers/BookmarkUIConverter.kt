package com.quran.labs.androidquran.ui.helpers

import android.content.Context
import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.dao.bookmark.BookmarkRawResult
import com.quran.labs.androidquran.dao.bookmark.BookmarkResult
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import dev.zacsweers.metro.Inject

class BookmarkUIConverter @Inject constructor(
  private val quranRowFactory: QuranRowFactory,
  private val quranInfo: QuranInfo
) {

  fun convertToUIResult(context: Context, rawResult: BookmarkRawResult): BookmarkResult {
    val uiRows = rawResult.rows.map { rowData ->
      when (rowData) {
        is BookmarkRowData.ReadingBookmarkHeader ->
          quranRowFactory.fromReadingBookmarkHeader(context, rowData.count)

        is BookmarkRowData.ReadingBookmarkItem ->
          quranRowFactory.fromReadingBookmark(context, rowData.readingBookmark)

        is BookmarkRowData.RecentPageHeader ->
          quranRowFactory.fromRecentPageHeader(context, rowData.count)

        is BookmarkRowData.RecentPage -> {
          val page = if (quranInfo.isValidPage(rowData.recentPage.page)) {
            rowData.recentPage.page
          } else {
            1
          }
          quranRowFactory.fromCurrentPage(context, page, rowData.recentPage.timestamp.epochSeconds)
        }

        is BookmarkRowData.NotesHeader ->
          quranRowFactory.fromNotesHeader(context, rowData.count)

        is BookmarkRowData.HighlightsHeader ->
          quranRowFactory.fromHighlightsHeader(context, rowData.isCollapsed)

        is BookmarkRowData.HighlightColorItem ->
          quranRowFactory.fromHighlightColor(context, rowData.color, rowData.count)

        is BookmarkRowData.TagHeader ->
          quranRowFactory.fromTag(context, rowData.tag, rowData.count, rowData.isCollapsed)

        is BookmarkRowData.BookmarkItem ->
          quranRowFactory.fromBookmark(context, rowData.bookmark, rowData.tagId, rowData.mark)

        is BookmarkRowData.HighlightedAyahItem ->
          quranRowFactory.fromHighlight(context, rowData.highlight, rowData.ayahText)

        is BookmarkRowData.PageBookmarksHeader ->
          quranRowFactory.fromPageBookmarksHeader(context)

        is BookmarkRowData.AyahBookmarksHeader ->
          quranRowFactory.fromAyahBookmarksHeader(context)

      }
    }

    return BookmarkResult(uiRows, rawResult.tagMap)
  }
}
