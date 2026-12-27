package com.quran.data.dao

import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.shared.persistence.model.ReadingBookmarkPlace
import kotlinx.coroutines.flow.Flow

interface ReadingBookmarksDao {
  fun readingBookmarksFlow(): Flow<ReadingBookmarks>
  suspend fun readingBookmarks(): ReadingBookmarks

  /** [target] in the current mushaf. */
  suspend fun placeOf(target: ReadingBookmarkTarget): ReadingBookmarkPlace
  suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int): Boolean
  suspend fun setAyahReadingBookmark(slot: ReadingBookmarkType, suraAyah: SuraAyah): Boolean
  suspend fun clearReadingBookmark(slot: ReadingBookmarkType): ReadingBookmark
  suspend fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?)

  /** False when [slot] is already in use, or mobile-sync doesn't accept [name] or [target]. */
  suspend fun addReadingBookmark(slot: ReadingBookmarkType, name: String, target: ReadingBookmarkTarget?): Boolean

  /** Removes the name and the place. */
  suspend fun deleteReadingBookmark(slot: ReadingBookmarkType)
  suspend fun updateReadingBookmarks(
    ayah: SuraAyah,
    added: List<ReadingBookmark>,
    removed: List<ReadingBookmark>
  ): Boolean
}
