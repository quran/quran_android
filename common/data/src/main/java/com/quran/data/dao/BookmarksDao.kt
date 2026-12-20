package com.quran.data.dao

import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.ReadingCollection
import com.quran.data.model.collection.ReadingCollectionBookmarks
import kotlinx.coroutines.flow.Flow

object BookmarkSortOrder {
  const val SORT_DATE_ADDED = 0
  const val SORT_LOCATION = 1
}

interface BookmarksDao {
  val changes: Flow<Unit>

  /** Reads tags and memberships from the same snapshot so each bookmark's tag IDs can be resolved. */
  suspend fun bookmarksWithTags(sortOrder: Int = BookmarkSortOrder.SORT_DATE_ADDED): BookmarkData
  suspend fun bookmarks(sortOrder: Int = BookmarkSortOrder.SORT_DATE_ADDED): List<Bookmark> =
    bookmarksWithTags(sortOrder).bookmarks

  fun bookmarksFlow(sortOrder: Int = BookmarkSortOrder.SORT_DATE_ADDED): Flow<List<Bookmark>>
  fun bookmarksForPage(page: Int): Flow<List<Bookmark>>

  fun collectionsWithBookmarksFlow(): Flow<List<ReadingCollectionBookmarks>>
  suspend fun addCollection(name: String): ReadingCollection

  suspend fun tags(): List<Tag>
  fun tagsFlow(): Flow<List<Tag>>
  suspend fun addTag(name: String): String
  suspend fun updateTag(tag: Tag): Boolean
  suspend fun removeTags(tags: List<Tag>)

  suspend fun getBookmarkTagIds(bookmarkId: String): List<String>
  suspend fun updateBookmarkTags(
    bookmarkIds: Array<String>,
    tagIds: Set<String>,
    deleteNonTagged: Boolean
  ): Boolean
  suspend fun removeBookmarkFromTag(bookmark: Bookmark, tagId: String): Boolean
  suspend fun removeBookmarks(bookmarks: List<Bookmark>)
  suspend fun deleteAyahBookmark(suraAyah: SuraAyah): Boolean
  suspend fun isSuraAyahBookmarked(suraAyah: SuraAyah): Boolean

  /** Returns true for a successful or already satisfied request. Other memberships and dates are unchanged. */
  suspend fun setAyahBookmarkInCollection(
    suraAyah: SuraAyah,
    collectionId: String,
    isMember: Boolean
  ): Boolean

  suspend fun replaceAyahBookmarkCollections(
    suraAyah: SuraAyah,
    collectionIds: Set<String>
  ): Boolean
}
