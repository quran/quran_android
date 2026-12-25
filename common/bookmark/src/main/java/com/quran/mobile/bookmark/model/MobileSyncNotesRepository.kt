package com.quran.mobile.bookmark.model

import com.quran.shared.persistence.model.Note
import com.quran.shared.persistence.util.PlatformDateTime
import kotlinx.coroutines.flow.Flow

/** Mirrors QuranDataService's note operations, which schedule sync and return no note on write. */
interface MobileSyncNotesRepository {
  val notes: Flow<List<Note>>

  suspend fun addNote(
    body: String,
    startSura: Int,
    startAyah: Int,
    endSura: Int,
    endAyah: Int,
    timestamp: PlatformDateTime
  )

  suspend fun updateNote(id: String, body: String, timestamp: PlatformDateTime)
  suspend fun deleteNote(id: String): Boolean
}
