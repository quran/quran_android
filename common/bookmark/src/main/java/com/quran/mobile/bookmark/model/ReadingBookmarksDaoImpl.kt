package com.quran.mobile.bookmark.model

import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.mobile.bookmark.time.MobileSyncTimestampProvider
import com.quran.shared.persistence.model.Mushaf
import com.quran.shared.persistence.model.ReadingBookmarkPlace
import com.quran.shared.persistence.model.ReadingBookmarkSlot
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepository
import com.quran.shared.persistence.util.PlatformDateTime
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import com.quran.shared.persistence.model.ReadingBookmark as SyncReadingBookmark
import com.quran.shared.persistence.model.ReadingBookmarks as SyncReadingBookmarks

/**
 * Reading bookmark DAO backed by mobile-sync persistence.
 *
 * Page bookmarks are set and read in the current page type's mobile-sync [Mushaf], which maps them
 * between mushafs, so their pages pass through unchanged.
 *
 * @param pageMapper resolves the current page type and its [Mushaf].
 * @param readingBookmarksRepository mobile-sync repository that owns persisted reading bookmark rows.
 * @param timestampProvider provides the timestamp assigned to locally written bookmarks.
 */
@SingleIn(AppScope::class)
@Inject
class ReadingBookmarksDaoImpl(
  private val pageMapper: ReadingBookmarkPageMapper,
  private val readingBookmarksRepository: ReadingBookmarksRepository,
  private val timestampProvider: MobileSyncTimestampProvider
) : ReadingBookmarksDao {
  @OptIn(ExperimentalCoroutinesApi::class)
  override fun readingBookmarksFlow(): Flow<ReadingBookmarks> {
    // Keep this flow cold so new collectors start from the repository's current value instead of a
    // previously cached null. The IO dispatcher preserves the old off-main mapping behavior.
    return pageMapper.pageTypeFlow()
      .flatMapLatest { pageType ->
        readingBookmarksRepository.getReadingBookmarksFlow(pageMapper.mushafFor(pageType))
          .map { MobileSyncReadingBookmarks(it) }
      }
      .distinctUntilChanged()
      .flowOn(Dispatchers.IO)
  }

  override suspend fun readingBookmarks(): ReadingBookmarks {
    return withContext(Dispatchers.IO) {
      MobileSyncReadingBookmarks(readingBookmarksRepository.getReadingBookmarks(currentMushaf()))
    }
  }

  override suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int): Boolean {
    val timestamp = timestampProvider.now()
    return withContext(Dispatchers.IO) {
      setPageReadingBookmark(slot, page, currentMushaf(), timestamp)
    }
  }

  /** Sets [slot] to [page] of [mushaf]; false when [mushaf] has no such page, such as the IndoPak cover. */
  private suspend fun setPageReadingBookmark(
    slot: ReadingBookmarkType,
    page: Int,
    mushaf: Mushaf,
    timestamp: PlatformDateTime
  ): Boolean {
    return try {
      readingBookmarksRepository.setPageReadingBookmark(slot.toSyncSlot(), page, mushaf, timestamp)
      true
    } catch (_: IllegalArgumentException) {
      false
    }
  }

  private suspend fun currentMushaf(): Mushaf {
    return pageMapper.mushafFor(pageMapper.currentPageType())
  }

  override suspend fun setAyahReadingBookmark(slot: ReadingBookmarkType, suraAyah: SuraAyah): Boolean {
    val timestamp = timestampProvider.now()
    val set = withContext(Dispatchers.IO) {
      readingBookmarksRepository.setAyahReadingBookmark(slot.toSyncSlot(), suraAyah.sura, suraAyah.ayah, timestamp)
      true
    }
    return set
  }

  override suspend fun clearReadingBookmark(slot: ReadingBookmarkType): ReadingBookmark {
    val cleared = withContext(Dispatchers.IO) {
      readingBookmarksRepository.clearReadingBookmark(slot.toSyncSlot())
    }
    return cleared.toReadingBookmark()
  }

  override suspend fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?) {
    withContext(Dispatchers.IO) {
      readingBookmarksRepository.renameReadingBookmark(slot.toSyncSlot(), name, currentMushaf())
    }
  }

  override suspend fun addReadingBookmark(
    slot: ReadingBookmarkType,
    name: String,
    target: ReadingBookmarkTarget?
  ): Boolean {
    val timestamp = timestampProvider.now()
    return withContext(Dispatchers.IO) {
      val place = when (target) {
        is ReadingBookmarkTarget.Page -> ReadingBookmarkPlace.Page(target.page, currentMushaf())
        is ReadingBookmarkTarget.Ayah -> target.suraAyah.toPlace()
        null -> null
      }
      try {
        readingBookmarksRepository.addReadingBookmark(slot.toSyncSlot(), name, place, timestamp)
        true
      } catch (_: IllegalArgumentException) {
        // a ReadingBookmarkInUseException, or a name or a page that mobile-sync doesn't accept
        false
      }
    }
  }

  override suspend fun deleteReadingBookmark(slot: ReadingBookmarkType) {
    val timestamp = timestampProvider.now()
    withContext(Dispatchers.IO) {
      readingBookmarksRepository.deleteReadingBookmark(slot.toSyncSlot(), timestamp)
    }
  }

  override suspend fun updateReadingBookmarks(
    ayah: SuraAyah,
    added: List<ReadingBookmark>,
    removed: List<ReadingBookmark>
  ): Boolean {
    val timestamp = timestampProvider.now()
    return withContext(Dispatchers.IO) {
      val mushaf = currentMushaf()
      var allSet = true
      added.forEach { readingBookmark ->
        when (readingBookmark) {
          is AyahReadingBookmark ->
            readingBookmarksRepository.setAyahReadingBookmark(
              readingBookmark.slot.toSyncSlot(),
              readingBookmark.sura,
              readingBookmark.ayah
            )

          is PageReadingBookmark -> {
            val isSet = setPageReadingBookmark(readingBookmark.slot, readingBookmark.page, mushaf, timestamp)
            allSet = allSet && isSet
          }

          is EmptyReadingBookmark -> {}
        }
      }

      removed.forEach { readingBookmark ->
        readingBookmarksRepository.clearReadingBookmark(readingBookmark.slot.toSyncSlot())
      }
      allSet
    }
  }
}

/** mobile-sync's reading bookmarks, in the app's types. */
data class MobileSyncReadingBookmarks(private val bookmarks: SyncReadingBookmarks) : ReadingBookmarks {
  override val all = bookmarks.all.map { it.toReadingBookmark() }
  override val enabled = bookmarks.enabled.map { it.toReadingBookmark() }
  override val slotsToAdd = bookmarks.slotsToAdd.map { it.asBookmarkType() }

  override fun suggested(target: ReadingBookmarkTarget, lastUsed: ReadingBookmarkType?): ReadingBookmark {
    val slot = lastUsed?.toSyncSlot()
    return when (target) {
      is ReadingBookmarkTarget.Page -> bookmarks.suggested(listOfNotNull(target.page, target.otherPage), slot)
      is ReadingBookmarkTarget.Ayah -> bookmarks.suggested(target.suraAyah.toPlace(), slot)
    }.toReadingBookmark()
  }
}

private fun SuraAyah.toPlace() = ReadingBookmarkPlace.Ayah(sura, ayah)

private fun SyncReadingBookmark.toReadingBookmark(): ReadingBookmark {
  val slot = slot.asBookmarkType()
  return when (val place = place) {
    is ReadingBookmarkPlace.Ayah -> AyahReadingBookmark(slot, place.sura, place.ayah, lastUpdated, name)
    is ReadingBookmarkPlace.Page -> PageReadingBookmark(slot, place.page, lastUpdated, name)
    null -> EmptyReadingBookmark(slot, lastUpdated, name)
  }
}

private fun ReadingBookmarkSlot.asBookmarkType(): ReadingBookmarkType {
  return when (this) {
    ReadingBookmarkSlot.TEAL -> ReadingBookmarkType.TEAL
    ReadingBookmarkSlot.ORANGE -> ReadingBookmarkType.ORANGE
    ReadingBookmarkSlot.RED -> ReadingBookmarkType.RED
  }
}

private fun ReadingBookmarkType.toSyncSlot(): ReadingBookmarkSlot =
  when (this) {
    ReadingBookmarkType.TEAL -> ReadingBookmarkSlot.TEAL
    ReadingBookmarkType.ORANGE -> ReadingBookmarkSlot.ORANGE
    ReadingBookmarkType.RED -> ReadingBookmarkSlot.RED
  }
