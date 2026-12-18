package com.quran.mobile.feature.notes.sheet

import com.quran.data.dao.NotesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull

internal class FakeNotesDao : NotesDao {
  val notes = MutableStateFlow<List<Note>?>(null)
  val deletes = mutableListOf<String>()
  var delete: suspend (String) -> Boolean = { true }

  override fun notesFlow() = notes.filterNotNull()
  override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) = error("Unexpected add")
  override suspend fun updateNote(id: String, body: String) = error("Unexpected update")
  override suspend fun deleteNote(id: String): Boolean {
    deletes += id
    return delete(id)
  }
}
