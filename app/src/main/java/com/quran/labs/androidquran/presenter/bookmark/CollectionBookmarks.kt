package com.quran.labs.androidquran.presenter.bookmark

import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.model.bookmark.Bookmark

/** The ayahs in a collection, dated by when each was added to it. */
internal fun List<Bookmark>.inCollection(collectionId: String, sortOrder: Int): List<Bookmark> {
  val bookmarks = filter { !it.isPageBookmark() && collectionId in it.tags }
    .map { it.copy(timestamp = it.tagTimestamps?.get(collectionId) ?: it.timestamp) }
  return if (sortOrder == BookmarkSortOrder.SORT_DATE_ADDED) {
    bookmarks.sortedByDescending { it.timestamp }
  } else {
    bookmarks
  }
}
