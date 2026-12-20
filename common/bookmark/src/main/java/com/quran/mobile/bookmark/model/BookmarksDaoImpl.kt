package com.quran.mobile.bookmark.model

import com.quran.data.core.QuranInfo
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.Settings
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.CollectionNameException
import com.quran.data.model.collection.ReadingCollection
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.mobile.bookmark.mapper.mapCollectionNameErrors
import com.quran.mobile.bookmark.time.MobileSyncTimestampProvider
import com.quran.shared.persistence.model.AyahBookmark
import com.quran.shared.persistence.model.CollectionAyahBookmark
import com.quran.shared.persistence.model.CollectionWithAyahBookmarks
import com.quran.shared.persistence.repository.bookmark.repository.BookmarksRepository
import com.quran.shared.persistence.repository.collection.repository.CollectionsRepository
import com.quran.shared.persistence.repository.collectionbookmark.repository.CollectionBookmarksRepository
import com.quran.shared.persistence.util.PlatformDateTime
import com.quran.shared.persistence.util.fromPlatform
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext
import com.quran.shared.persistence.model.Collection as SyncCollection

@SingleIn(AppScope::class)
@Inject
class BookmarksDaoImpl(
  private val quranInfoProvider: () -> QuranInfo,
  settings: Settings,
  private val bookmarksRepository: BookmarksRepository,
  private val collectionsRepository: CollectionsRepository,
  private val collectionBookmarksRepository: CollectionBookmarksRepository,
  private val bookmarkCollectionsState: BookmarkCollectionsState,
  private val timestampProvider: MobileSyncTimestampProvider,
  appCoroutineScope: AppCoroutineScope
) : BookmarksDao {
  private val quranInfoFlow = settings.pageTypeFlow().map { quranInfoProvider() }
  private val bookmarkCollectionDataState: StateFlow<BookmarkCollectionData?> =
    bookmarkCollectionsState.collectionsWithBookmarks
      .filterNotNull()
      .combine(quranInfoFlow, ::toBookmarkCollectionData)
      .distinctUntilChanged()
      .stateIn(appCoroutineScope, SharingStarted.Eagerly, null)

  override val changes: Flow<Unit> = bookmarkCollectionDataState
    .filterNotNull()
    .map { }
    .drop(1)

  override suspend fun bookmarksWithTags(sortOrder: Int): BookmarkData {
    return withContext(Dispatchers.IO) {
      val data = bookmarkCollectionData()
      BookmarkData(tags = data.tags, bookmarks = sortBookmarks(data.bookmarks, sortOrder))
    }
  }

  override fun bookmarksFlow(sortOrder: Int): Flow<List<Bookmark>> {
    return bookmarkCollectionDataState
      .filterNotNull()
      .map { bookmarkCollectionData -> sortBookmarks(bookmarkCollectionData.bookmarks, sortOrder) }
      .distinctUntilChanged()
  }

  override fun collectionsWithBookmarksFlow(): Flow<List<ReadingCollectionBookmarks>> {
    return bookmarkCollectionsState.collectionsWithBookmarks
      .filterNotNull()
      .map { collections -> collections.map { it.asReadingCollectionBookmarks() } }
      .flowOn(Dispatchers.IO)
  }

  override suspend fun addCollection(name: String): ReadingCollection {
    return withContext(Dispatchers.IO) {
      mapCollectionNameErrors { collectionsRepository.addCollection(name) }
        .asReadingCollection()
    }
  }

  override fun bookmarksForPage(page: Int): Flow<List<Bookmark>> {
    return bookmarksFlow(BookmarkSortOrder.SORT_LOCATION)
      .map { bookmarks -> bookmarks.filter { it.page == page } }
      .distinctUntilChanged()
  }

  override suspend fun tags(): List<Tag> {
    return withContext(Dispatchers.IO) {
      bookmarkCollectionData().tags
    }
  }

  override fun tagsFlow(): Flow<List<Tag>> {
    return bookmarkCollectionDataState.filterNotNull()
      .map { bookmarkCollectionData -> bookmarkCollectionData.tags }
      .distinctUntilChanged()
  }

  override suspend fun addTag(name: String): String {
    val timestamp = timestampProvider.now()
    val tagId = withContext(Dispatchers.IO) {
      mapCollectionNameErrors { collectionsRepository.addCollection(name, timestamp) }.id
    }
    return tagId
  }

  override suspend fun updateTag(tag: Tag): Boolean {
    val timestamp = timestampProvider.now()
    val updated = withContext(Dispatchers.IO) {
      val localId = tag.id
      val bookmarkCollectionData = bookmarkCollectionData()
      val collectionsById = bookmarkCollectionData.collectionsById
      val existingCollection = collectionsById[localId]
        ?.takeIf { bookmarkCollectionData.isEditable(localId) }
        ?: return@withContext false
      if (existingCollection.name == tag.name) {
        return@withContext true
      }
      try {
        mapCollectionNameErrors {
          collectionsRepository.updateCollection(localId, tag.name, timestamp)
        }
        true
      } catch (exception: CancellationException) {
        throw exception
      } catch (exception: CollectionNameException) {
        throw exception
      } catch (_: Exception) {
        false
      }
    }
    return updated
  }

  override suspend fun removeTags(tags: List<Tag>) {
    withContext(Dispatchers.IO) {
      val bookmarkCollectionData = bookmarkCollectionData()
      val tagsToRemove = tags.filter { tag -> bookmarkCollectionData.isEditable(tag.id) }
      tagsToRemove.forEach { tag -> collectionsRepository.deleteCollection(tag.id) }
    }
  }

  override suspend fun getBookmarkTagIds(bookmarkId: String): List<String> {
    return withContext(Dispatchers.IO) {
      bookmarkCollectionData().tagIds(bookmarkId)
    }
  }

  override suspend fun updateBookmarkTags(
    bookmarkIds: Array<String>,
    tagIds: Set<String>,
    deleteNonTagged: Boolean
  ): Boolean {
    val timestamp = timestampProvider.now()
    withContext(Dispatchers.IO) {
      val bookmarkCollectionData = bookmarkCollectionData()
      val collectionsById = bookmarkCollectionData.collectionsById
      val targetTagIds = validTagIds(tagIds, collectionsById)
      bookmarkIds
        .filter { bookmarkId -> bookmarkId.isNotBlank() }
        .distinct()
        .forEach { bookmarkId ->
          val bookmark = bookmarkCollectionData.ayahBookmarksById[bookmarkId] ?: return@forEach
          val currentCollectionIds = bookmarkCollectionData
            .collectionIdsByBookmarkId[bookmarkId]
            .orEmpty()
          val targetCollectionIds = if (deleteNonTagged) {
            targetTagIds
          } else {
            currentCollectionIds + targetTagIds
          }
          replaceBookmarkCollectionIds(
            bookmark = bookmark,
            targetCollectionIds = targetCollectionIds,
            timestamp = timestamp
          )
        }
    }
    return true
  }

  override suspend fun removeBookmarkFromTag(bookmark: Bookmark, tagId: String): Boolean {
    return withContext(Dispatchers.IO) {
      val bookmarkCollectionData = bookmarkCollectionData()
      val membership = bookmarkCollectionData
        .tagMembershipsByBookmarkId[bookmark.id]
        ?.get(tagId)
      if (membership == null) {
        false
      } else {
        collectionBookmarksRepository.removeAyahBookmarkFromCollection(
          collectionId = membership.collectionId,
          bookmarkId = membership.bookmarkId
        )
      }
    }
  }

  override suspend fun removeBookmarks(bookmarks: List<Bookmark>) {
    val timestamp = timestampProvider.now()
    withContext(Dispatchers.IO) {
      bookmarks
        .filterNot { it.isPageBookmark() }
        .forEach { bookmark ->
          val sura = bookmark.sura
          val ayah = bookmark.ayah
          if (sura != null && ayah != null) {
            replaceBookmarkCollections(
              sura = sura,
              ayah = ayah,
              targetCollectionIds = emptySet(),
              timestamp = timestamp
            )
          }
        }
    }
  }

  override suspend fun deleteAyahBookmark(suraAyah: SuraAyah): Boolean {
    val timestamp = timestampProvider.now()
    return withContext(Dispatchers.IO) {
      replaceBookmarkCollections(
        sura = suraAyah.sura,
        ayah = suraAyah.ayah,
        targetCollectionIds = emptySet(),
        timestamp = timestamp
      )
    }
  }

  override suspend fun setAyahBookmarkInCollection(
    suraAyah: SuraAyah,
    collectionId: String,
    isMember: Boolean
  ): Boolean {
    return withContext(Dispatchers.IO) {
      try {
        if (isMember) {
          collectionBookmarksRepository.addAyahBookmarkToCollection(
            collectionId, suraAyah.sura, suraAyah.ayah, timestampProvider.now()
          )
        } else {
          collectionBookmarksRepository.removeAyahBookmarkFromCollection(
            collectionId, "${suraAyah.sura}:${suraAyah.ayah}"
          )
        }
        true
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: IllegalArgumentException) {
        false
      }
    }
  }

  override suspend fun replaceAyahBookmarkCollections(
    suraAyah: SuraAyah,
    collectionIds: Set<String>
  ): Boolean {
    val timestamp = timestampProvider.now()
    return withContext(Dispatchers.IO) {
      try {
        replaceBookmarkCollections(
          sura = suraAyah.sura,
          ayah = suraAyah.ayah,
          targetCollectionIds = collectionIds,
          timestamp = timestamp
        )
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: IllegalArgumentException) {
        false
      }
    }
  }

  override suspend fun isSuraAyahBookmarked(suraAyah: SuraAyah): Boolean {
    return withContext(Dispatchers.IO) {
      bookmarkCollectionData().ayahBookmark(suraAyah) != null
    }
  }

  private suspend fun replaceBookmarkCollectionIds(
    bookmark: AyahBookmark,
    targetCollectionIds: Set<String>,
    timestamp: PlatformDateTime
  ): Boolean {
    return replaceBookmarkCollections(
      sura = bookmark.sura,
      ayah = bookmark.ayah,
      targetCollectionIds = targetCollectionIds,
      timestamp = timestamp
    )
  }

  private suspend fun replaceBookmarkCollections(
    sura: Int,
    ayah: Int,
    targetCollectionIds: Set<String>,
    timestamp: PlatformDateTime
  ): Boolean {
    // replacing dates new collections by the ayah's oldest one, so add those first
    val addedCollectionIds = collectionIdsFor(sura, ayah)
      .let { current -> if (current.isEmpty()) emptySet() else targetCollectionIds - current }
    addedCollectionIds.forEach { collectionId ->
      collectionBookmarksRepository.addAyahBookmarkToCollection(collectionId, sura, ayah, timestamp)
    }

    val replaced = bookmarksRepository.replaceAyahBookmarkCollections(
      sura = sura,
      ayah = ayah,
      collectionIds = targetCollectionIds.toList(),
      timestamp = timestamp
    ).changed
    return addedCollectionIds.isNotEmpty() || replaced
  }

  private suspend fun collectionIdsFor(sura: Int, ayah: Int): Set<String> {
    return bookmarkCollectionsState.currentCollectionsWithBookmarks()
      .filter { collection -> collection.bookmarks.any { it.sura == sura && it.ayah == ayah } }
      .mapTo(mutableSetOf()) { collection -> collection.collection.id }
  }

  private suspend fun bookmarkCollectionData(): BookmarkCollectionData {
    val collections = bookmarkCollectionsState.currentCollectionsWithBookmarks()
    return toBookmarkCollectionData(collections, quranInfoProvider())
  }

  private fun toBookmarkCollectionData(
    collectionsWithBookmarks: List<CollectionWithAyahBookmarks>,
    quranInfo: QuranInfo
  ): BookmarkCollectionData {
    val defaultCollectionId = collectionsWithBookmarks
      .firstOrNull { collectionWithBookmarks -> collectionWithBookmarks.collection.isDefault }
      ?.collection
      ?.id
    val membershipsByBookmarkId = collectionsWithBookmarks
      .flatMap { collectionWithBookmarks -> collectionWithBookmarks.bookmarks }
      .groupBy { bookmark -> bookmark.bookmarkId }
    val collectionIdsByBookmarkId = membershipsByBookmarkId.mapValues { (_, memberships) ->
      memberships.mapTo(mutableSetOf()) { membership -> membership.collectionId }
    }
    val tagMembershipsByBookmarkId = membershipsByBookmarkId.mapValues { (_, memberships) ->
      memberships.associateBy { membership -> membership.collectionId }
    }
    // An ayah is dated by its earliest membership: highlight colors aren't in this list.
    val representativeMembershipsByBookmarkId = membershipsByBookmarkId.mapValues { (_, memberships) ->
      memberships.minBy { membership -> membership.addedDate.fromPlatform().toEpochMilliseconds() }
    }
    val ayahBookmarksById = representativeMembershipsByBookmarkId
      .mapValues { (_, membership) -> membership.asAyahBookmark() }
    val bookmarks = representativeMembershipsByBookmarkId
      .map { (bookmarkId, bookmark) ->
        toBookmark(bookmark, tagMembershipsByBookmarkId[bookmarkId].orEmpty(), quranInfo)
      }
    return BookmarkCollectionData(
      bookmarks = bookmarks,
      ayahBookmarksById = ayahBookmarksById,
      collectionIdsByBookmarkId = collectionIdsByBookmarkId,
      tagMembershipsByBookmarkId = tagMembershipsByBookmarkId,
      collectionsById = collectionsWithBookmarks
        .map { collectionWithBookmarks -> collectionWithBookmarks.collection }
        .associateBy { collection -> collection.id },
      tags = collectionsWithBookmarks.map { collectionWithBookmarks ->
        collectionWithBookmarks.collection.asTag()
      },
      defaultCollectionId = defaultCollectionId
    )
  }

  private fun SyncCollection.asTag(): Tag =
    Tag(id, name, isSystem = isSystem, isDefault = isDefault, isReadOnly = isReadOnly)

  private fun BookmarkCollectionData.isEditable(collectionId: String): Boolean =
    collectionsById[collectionId]?.isReadOnly == false

  private fun validTagIds(
    tagIds: Set<String>,
    collectionsById: Map<String, SyncCollection>
  ): Set<String> {
    return tagIds.filter { tagId -> collectionsById.containsKey(tagId) }.toSet()
  }

  private fun BookmarkCollectionData.ayahBookmark(suraAyah: SuraAyah): AyahBookmark? {
    return ayahBookmarksById.values.firstOrNull { bookmark ->
      bookmark.sura == suraAyah.sura && bookmark.ayah == suraAyah.ayah
    }
  }

  private fun BookmarkCollectionData.tagIds(bookmarkId: String): List<String> {
    return collectionIdsByBookmarkId[bookmarkId].orEmpty().toList()
  }

  private fun CollectionAyahBookmark.asAyahBookmark(): AyahBookmark {
    return AyahBookmark(
      sura = sura,
      ayah = ayah,
      id = bookmarkId,
      lastUpdated = addedDate
    )
  }

  private fun toBookmark(
    bookmark: CollectionAyahBookmark,
    memberships: Map<String, CollectionAyahBookmark>,
    quranInfo: QuranInfo
  ): Bookmark {
    val page = quranInfo.getPageFromSuraAyah(bookmark.sura, bookmark.ayah)
    return Bookmark(
      id = bookmark.bookmarkId,
      sura = bookmark.sura,
      ayah = bookmark.ayah,
      page = page,
      timestamp = bookmark.addedSeconds(),
      tags = memberships.keys.toList(),
      tagTimestamps = memberships.mapValues { (_, membership) -> membership.addedSeconds() }
    )
  }

  private fun CollectionAyahBookmark.addedSeconds(): Long =
    addedDate.fromPlatform().toEpochMilliseconds() / 1000

  private fun sortBookmarks(bookmarks: List<Bookmark>, sortOrder: Int): List<Bookmark> {
    return when (sortOrder) {
      BookmarkSortOrder.SORT_LOCATION ->
        bookmarks.sortedWith(compareBy<Bookmark> { it.page }.thenBy { it.sura }.thenBy { it.ayah })
      else -> bookmarks.sortedByDescending { it.timestamp }
    }
  }

  private data class BookmarkCollectionData(
    val bookmarks: List<Bookmark>,
    val ayahBookmarksById: Map<String, AyahBookmark>,
    val collectionIdsByBookmarkId: Map<String, Set<String>>,
    val tagMembershipsByBookmarkId: Map<String, Map<String, CollectionAyahBookmark>>,
    val collectionsById: Map<String, SyncCollection>,
    val tags: List<Tag>,
    val defaultCollectionId: String?
  )
}
