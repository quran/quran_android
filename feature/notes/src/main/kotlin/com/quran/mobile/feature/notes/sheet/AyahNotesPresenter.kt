package com.quran.mobile.feature.notes.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.quran.data.dao.NotesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import kotlinx.coroutines.flow.map

internal data class AyahNotesState(
  val selection: NoteRange,
  val notes: List<Note>,
  val isDismissed: Boolean,
  val eventSink: (AyahNotesEvent) -> Unit
)

internal sealed interface AyahNotesEvent {
  data class OpenNote(val id: String) : AyahNotesEvent
  data object AddNote : AyahNotesEvent
  data object Dismiss : AyahNotesEvent
}

internal class AyahNotesPresenter(
  notesDao: NotesDao,
  private val selection: NoteRange,
  private val onOpenNote: (String) -> Unit,
  private val onAddNote: (SuraAyah, SuraAyah) -> Unit
) {
  private val matchingNotes = notesDao.notesFlow().map { notes ->
    notes.filter { it.overlaps(selection.start, selection.end) }
  }

  @Composable
  fun present(): AyahNotesState {
    val notes by matchingNotes.collectAsState(null)
    var dismissed by remember { mutableStateOf(false) }
    return AyahNotesState(
      selection = selection,
      notes = notes.orEmpty(),
      isDismissed = dismissed || notes?.isEmpty() == true
    ) { event ->
      when (event) {
        is AyahNotesEvent.OpenNote -> onOpenNote(event.id)
        AyahNotesEvent.AddNote -> onAddNote(selection.start, selection.end)
        AyahNotesEvent.Dismiss -> dismissed = true
      }
    }
  }
}
