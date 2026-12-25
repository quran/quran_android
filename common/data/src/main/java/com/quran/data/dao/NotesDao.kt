package com.quran.data.dao

import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteBodyException
import kotlinx.coroutines.flow.Flow

interface NotesDao {
  /** Emits notes most recently updated first, starting with the first completed load. */
  fun notesFlow(): Flow<List<Note>>

  /** Creates one inclusive range. Throws [NoteBodyException] for a body outside the server limits. */
  suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah)

  /**
   * Changes only the body, preserving all ranges. Throws [NoteBodyException] for an invalid length, or
   * another [IllegalArgumentException] if the note no longer exists.
   */
  suspend fun updateNote(id: String, body: String)

  /** Returns whether the note was deleted. */
  suspend fun deleteNote(id: String): Boolean
}
