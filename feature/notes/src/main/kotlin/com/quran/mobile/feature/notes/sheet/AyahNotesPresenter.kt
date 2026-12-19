package com.quran.mobile.feature.notes.sheet

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.mobile.feature.notes.presenter.NotesSession
import kotlinx.coroutines.flow.map

internal data class AyahNotesState(
  val selection: NoteRange,
  val notes: List<Note>,
  val isDismissed: Boolean,
  val pendingCount: Int = 0,
  val deleteFailed: Boolean = false,
  val eventSink: (AyahNotesEvent) -> Unit
)

internal sealed interface AyahNotesEvent {
  data class OpenNote(val id: String) : AyahNotesEvent
  data class DeleteNote(val id: String) : AyahNotesEvent
  data object Undo : AyahNotesEvent
  data object DismissError : AyahNotesEvent
  data object Stop : AyahNotesEvent
  data object AddNote : AyahNotesEvent
  data object Dismiss : AyahNotesEvent
}

internal class AyahNotesPresenter(
  private val session: NotesSession,
  private val selection: NoteRange,
  private val onOpenNote: (String) -> Unit,
  private val onAddNote: (SuraAyah, SuraAyah) -> Unit
) {
  private val matchingNotes = session.notes.map { notes ->
    notes.filter { it.overlaps(selection.start, selection.end) }
  }

  @Composable
  fun present(): AyahNotesState {
    val matches by matchingNotes.collectAsState(null)
    var dismissed by remember { mutableStateOf(false) }
    return AyahNotesState(
      selection = selection,
      notes = matches.orEmpty().filterNot { session.isHidden(it.id) },
      isDismissed = dismissed || matches?.isEmpty() == true,
      pendingCount = session.pendingCount,
      deleteFailed = session.deleteFailed
    ) { event ->
      when (event) {
        is AyahNotesEvent.OpenNote -> if (!session.isHidden(event.id)) {
          session.commitPending()
          onOpenNote(event.id)
        }
        is AyahNotesEvent.DeleteNote -> if (matches.orEmpty().any { it.id == event.id }) {
          session.delete(setOf(event.id))
        }
        AyahNotesEvent.Undo -> session.clearPending()
        AyahNotesEvent.DismissError -> session.deleteFailed = false
        AyahNotesEvent.Stop -> session.commitPending()
        AyahNotesEvent.AddNote -> {
          session.commitPending()
          onAddNote(selection.start, selection.end)
        }
        AyahNotesEvent.Dismiss -> {
          session.commitPending()
          dismissed = true
        }
      }
    }
  }
}
