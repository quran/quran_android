package com.quran.mobile.bookmark.model

import com.quran.data.dao.NotesDao
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.mobile.bookmark.mapper.fromPlatform
import com.quran.mobile.bookmark.mapper.mapNoteBodyErrors
import com.quran.mobile.bookmark.time.MobileSyncTimestampProvider
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class NotesDaoImpl(
  private val notesRepository: MobileSyncNotesRepository,
  private val timestampProvider: MobileSyncTimestampProvider
) : NotesDao {
  override fun notesFlow(): Flow<List<Note>> {
    return notesRepository.notes
      .map { notes -> notes.map { it.fromPlatform() }.sortedByDescending { it.updatedAt } }
      .flowOn(Dispatchers.IO)
  }

  override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) {
    withContext(Dispatchers.IO) {
      mapNoteBodyErrors {
        notesRepository.addNote(body, start.sura, start.ayah, end.sura, end.ayah, timestampProvider.now())
      }
    }
  }

  override suspend fun updateNote(id: String, body: String) {
    withContext(Dispatchers.IO) {
      mapNoteBodyErrors {
        notesRepository.updateNote(id, body, timestampProvider.now())
      }
    }
  }

  override suspend fun deleteNote(id: String): Boolean {
    return withContext(Dispatchers.IO) {
      notesRepository.deleteNote(id)
    }
  }
}
