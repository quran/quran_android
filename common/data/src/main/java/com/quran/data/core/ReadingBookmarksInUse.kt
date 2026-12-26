package com.quran.data.core

import com.quran.data.dao.ReadingBookmarkSlotStore
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppScope
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlin.time.Instant

/** What's left after removing [removed]. One always stays, so it's only cleared. */
fun List<ReadingBookmark>.without(removed: Set<ReadingBookmarkType>): List<ReadingBookmark> =
  filterNot { it.slot in removed }
    .ifEmpty { take(1).map { EmptyReadingBookmark(it.slot, it.timestamp, it.name) } }

/** The one to add next to these, or null when all of them are in use. */
fun List<ReadingBookmark>.nextToAdd(): ReadingBookmarkType? =
  ReadingBookmarkType.additionOrder.firstOrNull { slot -> none { it.slot == slot } }

/**
 * The reading bookmarks this device shows: every placed one, those added or cleared here, or else just the first.
 *
 * An unplaced bookmark and its name stay on the device. Signing in merges by the newest change, so storing them
 * could erase the place the account has for the same bookmark.
 */
@SingleIn(AppScope::class)
class ReadingBookmarksInUse @Inject constructor(
  private val readingBookmarksDao: ReadingBookmarksDao,
  private val store: ReadingBookmarkSlotStore
) {
  // slots in use with the name an unplaced one is waiting to store, where "" means no name
  private val slots = MutableStateFlow(store.load())

  /** Offered first until it's placed. */
  val justAdded: StateFlow<ReadingBookmarkType?>
    field = MutableStateFlow(null)

  val bookmarks: Flow<List<ReadingBookmark>> =
    combine(storedBookmarks(), slots, ::inUse).distinctUntilChanged()

  /** Remembers what sync places, so clearing it later keeps it on the list. */
  private fun storedBookmarks(): Flow<List<ReadingBookmark>> = flow {
    var known = emptySet<ReadingBookmarkType>()
    readingBookmarksDao.readingBookmarksFlow().collect { bookmarks ->
      emit(bookmarks)
      val placed = bookmarks.filterNot { it is EmptyReadingBookmark }.map { it.slot }.toSet()
      if (placed != known) {
        known = placed
        onPlaced(placed)
      }
    }
  }

  suspend fun current(): List<ReadingBookmark> = inUse(readingBookmarksDao.readingBookmarks(), slots.value)

  suspend fun add(name: String?) {
    val shown = current()
    val slot = shown.nextToAdd() ?: return
    update { inUse -> shown.associate { it.slot to inUse[it.slot] } + (slot to name.orEmpty()) }
    justAdded.value = slot
  }

  suspend fun place(slot: ReadingBookmarkType, target: ReadingBookmarkTarget) {
    slots.value[slot]?.let { waiting ->
      val name = waiting.ifEmpty { null }
      val stored = readingBookmarksDao.readingBookmarks().firstOrNull { it.slot == slot }
      if (stored?.name != name) readingBookmarksDao.renameReadingBookmark(slot, name)
    }
    when (target) {
      is ReadingBookmarkTarget.Page -> readingBookmarksDao.setPageReadingBookmark(slot, target.page)
      is ReadingBookmarkTarget.Ayah -> readingBookmarksDao.setAyahReadingBookmark(slot, target.suraAyah)
    }
    onPlaced(setOf(slot))
  }

  suspend fun clear(slot: ReadingBookmarkType) {
    update { it + (slot to it[slot]) }
    readingBookmarksDao.clearReadingBookmark(slot)
  }

  suspend fun rename(slot: ReadingBookmarkType, name: String?) {
    if (current().any { it.slot == slot && it !is EmptyReadingBookmark }) {
      readingBookmarksDao.renameReadingBookmark(slot, name)
    } else {
      update { it + (slot to name.orEmpty()) }
    }
  }

  /** Takes [removed] off the list. One always stays, so it's only cleared. */
  suspend fun remove(removed: Set<ReadingBookmarkType>) {
    val stored = readingBookmarksDao.readingBookmarks().associateBy { it.slot }
    val left = inUse(stored.values.toList(), slots.value).without(removed).map { it.slot }
    removed.intersect(left.toSet()).forEach { clear(it) }
    (removed - left.toSet()).forEach { slot ->
      val bookmark = stored[slot]
      if (bookmark != null && bookmark !is EmptyReadingBookmark) readingBookmarksDao.clearReadingBookmark(slot)
      if (bookmark?.name != null) readingBookmarksDao.renameReadingBookmark(slot, null)
      update { it - slot }
      if (justAdded.value == slot) justAdded.value = null
    }
  }

  private fun onPlaced(placed: Set<ReadingBookmarkType>) {
    update { it + placed.associateWith { null } }
    if (justAdded.value in placed) justAdded.value = null
  }

  private fun update(change: (Map<ReadingBookmarkType, String?>) -> Map<ReadingBookmarkType, String?>) {
    synchronized(store) {
      val changed = change(slots.value)
      if (changed != slots.value) {
        store.save(changed)
        slots.value = changed
      }
    }
  }

  private fun inUse(stored: List<ReadingBookmark>, slots: Map<ReadingBookmarkType, String?>): List<ReadingBookmark> {
    val bookmarks = stored.associateBy { it.slot }
    val placed = bookmarks.filterValues { it !is EmptyReadingBookmark }
    val shown = (slots.keys + placed.keys).ifEmpty { setOf(ReadingBookmarkType.additionOrder.first()) }
    return shown.sorted().map { slot ->
      placed[slot] ?: EmptyReadingBookmark(
        slot = slot,
        timestamp = bookmarks[slot]?.timestamp ?: Instant.DISTANT_PAST,
        name = (slots[slot] ?: bookmarks[slot]?.name)?.ifEmpty { null }
      )
    }
  }
}
