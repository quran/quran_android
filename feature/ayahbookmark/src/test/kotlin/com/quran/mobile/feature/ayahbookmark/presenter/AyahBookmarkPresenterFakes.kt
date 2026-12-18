package com.quran.mobile.feature.ayahbookmark.presenter

import android.content.Context
import com.quran.data.dao.BookmarksDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.ReadingCollection
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.page.common.data.QuranNaming
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlin.time.Instant

internal fun collection(
  id: String,
  vararg members: SuraAyah,
  name: String = id,
  isDefault: Boolean = false
) = ReadingCollectionBookmarks(
  ReadingCollection(id, name, Instant.DISTANT_PAST, isSystem = isDefault, isDefault = isDefault),
  members.map { it.bookmark() }
)

private fun SuraAyah.bookmark() = AyahBookmark(sura, ayah, Instant.DISTANT_PAST, Instant.DISTANT_PAST)

internal class FakeBookmarksDao : BookmarksDao {
  private val snapshots = MutableStateFlow<List<ReadingCollectionBookmarks>?>(null)
  var stored = emptyList<ReadingCollectionBookmarks>()
  var publishWrites = true
  val writes = mutableListOf<String>()
  var beforeWrite: suspend () -> Unit = {}
  var beforeCreate: suspend () -> Unit = {}
  var failWrites = false

  fun publish(vararg collections: ReadingCollectionBookmarks) {
    stored = collections.toList()
    snapshots.value = stored
  }

  override fun collectionsWithBookmarksFlow() = snapshots.filterNotNull()

  override suspend fun addCollection(name: String): ReadingCollection {
    beforeCreate()
    val newCollection = collection("id-$name", name = name)
    stored = stored + newCollection
    if (publishWrites) snapshots.value = stored
    return newCollection.readingCollection
  }

  override suspend fun setAyahBookmarkInCollection(
    suraAyah: SuraAyah,
    collectionId: String,
    isMember: Boolean
  ): Boolean {
    val action = if (isMember) "add" else "remove"
    writes += "start $action"
    beforeWrite()
    if (failWrites) return false
    val bookmark = suraAyah.bookmark()
    stored = stored.map { collection ->
      if (collection.readingCollection.id != collectionId) return@map collection
      val others = collection.bookmarks - bookmark
      collection.copy(bookmarks = if (isMember) others + bookmark else others)
    }
    if (publishWrites) snapshots.value = stored
    writes += "finish $action"
    return true
  }

  override val changes = emptyFlow<Unit>()
  override suspend fun bookmarksWithTags(sortOrder: Int) = unused()
  override fun bookmarksFlow(sortOrder: Int) = unused()
  override fun bookmarksForPage(page: Int) = unused()
  override suspend fun tags() = unused()
  override fun tagsFlow() = unused()
  override suspend fun addTag(name: String) = unused()
  override suspend fun updateTag(tag: Tag) = unused()
  override suspend fun removeTags(tags: List<Tag>) = unused()
  override suspend fun getBookmarkTagIds(bookmarkId: String) = unused()
  override suspend fun updateBookmarkTags(
    bookmarkIds: Array<String>,
    tagIds: Set<String>,
    deleteNonTagged: Boolean
  ) = unused()
  override suspend fun removeBookmarkFromTag(bookmark: Bookmark, tagId: String) = unused()
  override suspend fun removeBookmarks(bookmarks: List<Bookmark>) = unused()
  override suspend fun deleteAyahBookmark(suraAyah: SuraAyah) = unused()
  override suspend fun isSuraAyahBookmarked(suraAyah: SuraAyah) = unused()
  override suspend fun replaceAyahBookmarkCollections(suraAyah: SuraAyah, collectionIds: Set<String>) = unused()
}

internal object FakeQuranNaming : QuranNaming {
  override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = "Sura $sura, ayah $ayah"
  override fun getSuraPageString(context: Context, page: Int) = unused()
  override fun getPageSubtitle(context: Context, ayah: SuraAyah) = unused()
}

private fun unused(): Nothing = error("Unexpected call")
