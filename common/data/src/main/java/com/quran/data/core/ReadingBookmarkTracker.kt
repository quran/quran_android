package com.quran.data.core

import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.JumpLocation
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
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

  /** The Quran opens at [location], from the bookmark [slot] if there is one. */
  fun onOpen(location: JumpLocation, slot: ReadingBookmarkType? = null): Job = appCoroutineScope.launch {
    val target = when (location) {
      is Page -> ReadingBookmarkTarget.Page(location.page)
      is SuraAyah -> ReadingBookmarkTarget.Ayah(location)
    }
    val place = readingBookmarksDao.placeOf(target)
    session.update { it.opened(place, slot?.toSyncSlot()) }
  }

  suspend fun place(slot: ReadingBookmarkType, target: ReadingBookmarkTarget) {
    val isPlaced = when (target) {
      is ReadingBookmarkTarget.Page -> readingBookmarksDao.setPageReadingBookmark(slot, target.page)
      is ReadingBookmarkTarget.Ayah -> readingBookmarksDao.setAyahReadingBookmark(slot, target.suraAyah)
    }
    if (isPlaced) session.update { it.used(slot.toSyncSlot()) }
  }

  suspend fun clear(slot: ReadingBookmarkType) {
    session.update { it.used(slot.toSyncSlot()) }
    readingBookmarksDao.clearReadingBookmark(slot)
  }

  /** Undo goes back to the session [before] the change, unless the Quran opened somewhere else since. */
  fun undo(before: ReadingBookmarkSession) = session.update { if (it.openedAt == before.openedAt) before else it }

  /** For when signing out removes the bookmarks. */
  fun reset() {
    session.value = ReadingBookmarkSession()
  }
}
