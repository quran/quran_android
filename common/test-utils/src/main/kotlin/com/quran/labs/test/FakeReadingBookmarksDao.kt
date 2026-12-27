package com.quran.labs.test

import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.mobile.bookmark.model.MobileSyncReadingBookmarks
import com.quran.shared.persistence.model.Mushaf
import com.quran.shared.persistence.model.ReadingBookmarkPlace
import com.quran.shared.persistence.model.ReadingBookmarkSlot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Instant
import com.quran.shared.persistence.model.ReadingBookmark as SyncReadingBookmark
import com.quran.shared.persistence.model.ReadingBookmarks as SyncReadingBookmarks

/** [bookmarks] with mobile-core's own rules, in the 1405 mushaf. */
fun readingBookmarksOf(vararg bookmarks: ReadingBookmark): ReadingBookmarks {
  val mushaf = Mushaf.MADANI_1405
  return MobileSyncReadingBookmarks(
    SyncReadingBookmarks(
      bookmarks.map { bookmark ->
        val place = when (bookmark) {
          is AyahReadingBookmark -> ReadingBookmarkPlace.Ayah(bookmark.sura, bookmark.ayah)
          is PageReadingBookmark -> ReadingBookmarkPlace.Page(bookmark.page, mushaf)
          is EmptyReadingBookmark -> null
        }
        val slot = ReadingBookmarkSlot.valueOf(bookmark.slot.name)
        SyncReadingBookmark(slot.name, slot, bookmark.name, place, bookmark.timestamp)
      },
      mushaf
    )
  )
}

/** Keeps reading bookmarks in memory instead of mobile-sync's database. */
class FakeReadingBookmarksDao(vararg initialBookmarks: ReadingBookmark) : ReadingBookmarksDao {
  private val bookmarks = MutableStateFlow(readingBookmarksOf(*initialBookmarks))
  private val timestamp = Instant.fromEpochSeconds(1)

  /** Replaces them all. */
  fun setReadingBookmarks(vararg newBookmarks: ReadingBookmark) {
    bookmarks.value = readingBookmarksOf(*newBookmarks)
  }

  fun setReadingBookmark(bookmark: ReadingBookmark) = bookmarks.update { current ->
    readingBookmarksOf(*(current.all.filterNot { it.slot == bookmark.slot } + bookmark).toTypedArray())
  }

  /** Those with a place. */
  fun placed(): List<ReadingBookmark> = bookmarks.value.all.filterNot { it is EmptyReadingBookmark }

  override fun readingBookmarksFlow(): Flow<ReadingBookmarks> = bookmarks

  override suspend fun readingBookmarks(): ReadingBookmarks = bookmarks.value

  override suspend fun placeOf(target: ReadingBookmarkTarget): ReadingBookmarkPlace = when (target) {
    is ReadingBookmarkTarget.Page -> ReadingBookmarkPlace.Page(target.page, Mushaf.MADANI_1405)
    is ReadingBookmarkTarget.Ayah -> ReadingBookmarkPlace.Ayah(target.suraAyah.sura, target.suraAyah.ayah)
  }

  override suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int): Boolean {
    setReadingBookmark(PageReadingBookmark(slot, page, timestamp, nameOf(slot)))
    return true
  }

  override suspend fun setAyahReadingBookmark(slot: ReadingBookmarkType, suraAyah: SuraAyah): Boolean {
    setReadingBookmark(AyahReadingBookmark(slot, suraAyah.sura, suraAyah.ayah, timestamp, nameOf(slot)))
    return true
  }

  override suspend fun clearReadingBookmark(slot: ReadingBookmarkType): ReadingBookmark =
    EmptyReadingBookmark(slot, timestamp, nameOf(slot)).also(::setReadingBookmark)

  override suspend fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?) = setReadingBookmark(
    when (val bookmark = bookmarks.value.all.first { it.slot == slot }) {
      is PageReadingBookmark -> bookmark.copy(name = name)
      is AyahReadingBookmark -> bookmark.copy(name = name)
      is EmptyReadingBookmark -> bookmark.copy(name = name)
    }
  )

  override suspend fun addReadingBookmark(
    slot: ReadingBookmarkType,
    name: String,
    target: ReadingBookmarkTarget?
  ): Boolean {
    if (slot !in bookmarks.value.slotsToAdd) return false
    setReadingBookmark(
      when (target) {
        is ReadingBookmarkTarget.Page -> PageReadingBookmark(slot, target.page, timestamp, name)
        is ReadingBookmarkTarget.Ayah ->
          AyahReadingBookmark(slot, target.suraAyah.sura, target.suraAyah.ayah, timestamp, name)
        null -> EmptyReadingBookmark(slot, timestamp, name)
      }
    )
    return true
  }

  override suspend fun deleteReadingBookmark(slot: ReadingBookmarkType) =
    setReadingBookmark(EmptyReadingBookmark(slot, timestamp))

  override suspend fun updateReadingBookmarks(
    ayah: SuraAyah,
    added: List<ReadingBookmark>,
    removed: List<ReadingBookmark>
  ): Boolean {
    added.filterNot { it is EmptyReadingBookmark }.forEach(::setReadingBookmark)
    removed.forEach { clearReadingBookmark(it.slot) }
    return true
  }

  private fun nameOf(slot: ReadingBookmarkType) = bookmarks.value.all.first { it.slot == slot }.name
}
