package com.quran.labs.androidquran.presenter.bookmark

import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.OldPageBookmarksCollection
import com.quran.data.model.highlight.Highlight
import com.quran.labs.androidquran.dao.bookmark.AyahMark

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

internal fun Tag.isOldPageBookmarks(): Boolean =
  !isSystem && OldPageBookmarksCollection.matches(name)

internal fun List<Bookmark>.savedAyahs(tags: List<Tag>): List<Bookmark> {
  val collectionIds = tags
    .filterNot { it.isOldPageBookmarks() }
    .mapTo(mutableSetOf()) { it.id }
  return filter { !it.isPageBookmark() && it.tags.any(collectionIds::contains) }
}

private fun Bookmark.suraAyah(): SuraAyah = SuraAyah(sura!!, ayah!!)

internal fun Map<SuraAyah, Highlight>.markFor(bookmark: Bookmark): AyahMark {
  val highlight = this[bookmark.suraAyah()]
  return if (highlight == null) AyahMark.Unhighlighted else AyahMark.Highlighted(highlight.color)
}
