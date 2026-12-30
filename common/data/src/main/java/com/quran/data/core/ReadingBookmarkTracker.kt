package com.quran.data.core

import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.JumpLocation
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.toSyncSlot
import com.quran.shared.persistence.model.ReadingBookmarkSession
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The reading bookmarks, and what to remember to suggest one. mobile-core has the rules. */
@SingleIn(AppScope::class)
class ReadingBookmarkTracker @Inject constructor(
  private val readingBookmarksDao: ReadingBookmarksDao,
  private val appCoroutineScope: AppCoroutineScope
) {
  val bookmarks: Flow<ReadingBookmarks> = readingBookmarksDao.readingBookmarksFlow()

  val session: StateFlow<ReadingBookmarkSession>
    field = MutableStateFlow(ReadingBookmarkSession())

  suspend fun current(): ReadingBookmarks = readingBookmarksDao.readingBookmarks()

  /** The Quran opens at [location], from the bookmark [slot] if there is one. */
  fun onOpen(location: JumpLocation, slot: ReadingBookmarkType? = null): Job = appCoroutineScope.launch {
    val target = when (location) {
      is Page -> ReadingBookmarkTarget.Page(location.page)
      is SuraAyah -> ReadingBookmarkTarget.Ayah(location)
    }
    val place = readingBookmarksDao.placeOf(target)
    session.update { it.opened(place, slot?.toSyncSlot()) }
  }

  /** False when it's refused, such as when another device just took [slot]. */
  suspend fun add(slot: ReadingBookmarkType, name: String, target: ReadingBookmarkTarget? = null): Boolean {
    val isAdded = readingBookmarksDao.addReadingBookmark(slot, name, target)
    if (isAdded) {
      session.update { if (target == null) it.added(slot.toSyncSlot()) else it.used(slot.toSyncSlot()) }
    }
    return isAdded
  }

  suspend fun place(slot: ReadingBookmarkType, target: ReadingBookmarkTarget) {
    if (set(slot, target)) session.update { it.used(slot.toSyncSlot()) }
  }

  suspend fun clear(slot: ReadingBookmarkType) {
    session.update { it.used(slot.toSyncSlot()) }
    readingBookmarksDao.clearReadingBookmark(slot)
  }

  /** One that isn't placed keeps its name, since it would disappear without it. */
  suspend fun rename(slot: ReadingBookmarkType, name: String?) {
    if (name != null || current().all.any { it.slot == slot && it !is EmptyReadingBookmark }) {
      readingBookmarksDao.renameReadingBookmark(slot, name)
    }
  }

  /** Deletes [slots] and returns them as they were. */
  suspend fun delete(slots: Set<ReadingBookmarkType>): List<ReadingBookmark> {
    val deleted = current().enabled.filter { it.slot in slots }
    slots.forEach { readingBookmarksDao.deleteReadingBookmark(it) }
    session.update { slots.fold(it) { session, slot -> session.deleted(slot.toSyncSlot()) } }
    return deleted
  }

  /** Puts back what [delete] took, except where a newer one took its color. */
  suspend fun restore(deleted: List<ReadingBookmark>) = deleted.forEach { bookmark ->
    val name = bookmark.name
    val target = bookmark.target()
    if (name != null) {
      readingBookmarksDao.addReadingBookmark(bookmark.slot, name, target)
    } else if (target != null && bookmark.slot in current().slotsToAdd) {
      set(bookmark.slot, target)
    }
  }

  /** Undo goes back to the session [before] the change, unless the Quran opened somewhere else since. */
  fun undo(before: ReadingBookmarkSession) = session.update { if (it.openedAt == before.openedAt) before else it }

  /** For when signing out removes the bookmarks. */
  fun reset() {
    session.value = ReadingBookmarkSession()
  }

  private suspend fun set(slot: ReadingBookmarkType, target: ReadingBookmarkTarget): Boolean = when (target) {
    is ReadingBookmarkTarget.Page -> readingBookmarksDao.setPageReadingBookmark(slot, target.page)
    is ReadingBookmarkTarget.Ayah -> readingBookmarksDao.setAyahReadingBookmark(slot, target.suraAyah)
  }

  private fun ReadingBookmark.target(): ReadingBookmarkTarget? = when (this) {
    is PageReadingBookmark -> ReadingBookmarkTarget.Page(page)
    is AyahReadingBookmark -> ReadingBookmarkTarget.Ayah(asSuraAyah())
    is EmptyReadingBookmark -> null
  }
}
