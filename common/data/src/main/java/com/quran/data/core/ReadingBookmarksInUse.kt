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
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The reading bookmarks, and what the app remembers about them to suggest one. */
@SingleIn(AppScope::class)
class ReadingBookmarksInUse @Inject constructor(
  private val readingBookmarksDao: ReadingBookmarksDao,
  appCoroutineScope: AppCoroutineScope
) {
  val bookmarks: Flow<ReadingBookmarks> = readingBookmarksDao.readingBookmarksFlow()

  val memory: StateFlow<Memory>
    field = MutableStateFlow(Memory())

  init {
    appCoroutineScope.launch {
      var free: List<ReadingBookmarkType>? = null
      combine(bookmarks, memory) { bookmarks, _ -> bookmarks }.collect { bookmarks ->
        val left = free?.let { bookmarks.slotsToAdd - it }.orEmpty()
        free = bookmarks.slotsToAdd
        memory.update { it.updated(bookmarks, left) }
      }
    }
  }

  suspend fun current(): ReadingBookmarks = readingBookmarksDao.readingBookmarks()

  /** The Quran opens at [location], from the bookmark [slot] if there is one. */
  fun onOpen(location: JumpLocation, slot: ReadingBookmarkType? = null) {
    val target = when (location) {
      is Page -> ReadingBookmarkTarget.Page(location.page)
      is SuraAyah -> ReadingBookmarkTarget.Ayah(location)
    }
    memory.update { Memory(openedAt = target, lastUsed = slot ?: it.justAdded, justAdded = it.justAdded) }
  }

  /** False when it's refused, such as when another device just took [slot]. */
  suspend fun add(slot: ReadingBookmarkType, name: String): Boolean {
    val isAdded = readingBookmarksDao.addReadingBookmark(slot, name, target = null)
    if (isAdded) memory.update { it.copy(justAdded = slot) }
    return isAdded
  }

  suspend fun place(slot: ReadingBookmarkType, target: ReadingBookmarkTarget) {
    if (set(slot, target)) memory.update { it.copy(lastUsed = slot, isCleared = false) }
  }

  suspend fun clear(slot: ReadingBookmarkType) {
    memory.update { it.copy(lastUsed = slot, isCleared = true) }
    readingBookmarksDao.clearReadingBookmark(slot)
  }

  /** One that isn't placed keeps its name, since it would disappear without it. */
  suspend fun rename(slot: ReadingBookmarkType, name: String?) {
    if (name != null || slot in current().placedSlots()) {
      readingBookmarksDao.renameReadingBookmark(slot, name)
    }
  }

  /** Deletes [slots] and returns them as they were. */
  suspend fun delete(slots: Set<ReadingBookmarkType>): List<ReadingBookmark> {
    val deleted = current().enabled.filter { it.slot in slots }
    slots.forEach { readingBookmarksDao.deleteReadingBookmark(it) }
    memory.update { if (it.lastUsed in slots) it.copy(lastUsed = null, isCleared = false) else it }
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

  /** Undo goes back to the last one used [before] the change. */
  fun undoLastUsed(before: Memory) = memory.update { it.copy(lastUsed = before.lastUsed, isCleared = before.isCleared) }

  /** For when signing out removes the bookmarks. */
  fun reset() = memory.update { Memory() }

  private suspend fun set(slot: ReadingBookmarkType, target: ReadingBookmarkTarget): Boolean = when (target) {
    is ReadingBookmarkTarget.Page -> readingBookmarksDao.setPageReadingBookmark(slot, target.page)
    is ReadingBookmarkTarget.Ayah -> readingBookmarksDao.setAyahReadingBookmark(slot, target.suraAyah)
  }

  private fun ReadingBookmark.target(): ReadingBookmarkTarget? = when (this) {
    is PageReadingBookmark -> ReadingBookmarkTarget.Page(page)
    is AyahReadingBookmark -> ReadingBookmarkTarget.Ayah(asSuraAyah())
    is EmptyReadingBookmark -> null
  }

  /** [left] are the slots that just stopped being in use, here or on another device. */
  private fun Memory.updated(bookmarks: ReadingBookmarks, left: List<ReadingBookmarkType>): Memory {
    val placed = bookmarks.placedSlots()
    return copy(
      // the first suggestion is kept, so it doesn't change while reading past another bookmark
      lastUsed = lastUsed?.takeIf { it !in left || isCleared }
        ?: openedAt?.let { bookmarks.suggested(it, lastUsed = null).slot }?.takeIf { it in placed },
      justAdded = justAdded?.takeIf { it !in left && it !in placed }
    )
  }

  private fun ReadingBookmarks.placedSlots() = all.filterNot { it is EmptyReadingBookmark }.map { it.slot }

  data class Memory(
    val openedAt: ReadingBookmarkTarget? = null,
    val lastUsed: ReadingBookmarkType? = null,
    /** [lastUsed] was cleared here, so it's still offered until the reader closes. */
    val isCleared: Boolean = false,
    /** Offered when the Quran opens, until it's placed. */
    val justAdded: ReadingBookmarkType? = null
  )
}
