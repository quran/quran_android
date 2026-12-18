package com.quran.mobile.feature.notes.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.source.ArabicShareTextSource
import kotlinx.coroutines.CancellationException

internal data class NotesState(
  val notes: List<Note>?,
  val arabicText: Map<SuraAyah, String>,
  val selectedIds: Set<String> = emptySet(),
  val pendingCount: Int = 0,
  val deleteFailed: Boolean = false,
  val eventSink: (NotesEvent) -> Unit
) {
  val isSelecting get() = selectedIds.isNotEmpty()
}

internal sealed interface NotesEvent {
  data class Tap(val id: String) : NotesEvent
  data class LongPress(val id: String) : NotesEvent
  data class OpenAyah(val ayah: SuraAyah) : NotesEvent
  data object Delete : NotesEvent
  data object Undo : NotesEvent
  data object DismissError : NotesEvent
  data object Stop : NotesEvent
  data object Back : NotesEvent
}

internal class NotesPresenter(
  private val session: NotesSession,
  private val arabicSource: ArabicShareTextSource,
  private val onOpenNote: (String) -> Unit,
  private val onOpenAyah: (SuraAyah) -> Unit,
  private val onBack: () -> Unit
) {
  @Composable
  fun present(): NotesState {
    val notes by session.notes.collectAsState(null)
    val ayahs = remember(notes) {
      notes.orEmpty().mapNotNullTo(mutableSetOf()) { it.ranges.firstOrNull()?.start }
    }
    val arabicText by produceState<Map<SuraAyah, String>>(emptyMap(), ayahs) {
      value = try {
        if (ayahs.isNotEmpty() && arabicSource.hasArabicSearchDatabase()) {
          arabicSource.readAyahTexts(ayahs)
        } else {
          emptyMap()
        }
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: Exception) {
        emptyMap()
      }
    }

    return NotesState(
      notes = if (session.hasHiddenNotes) notes?.filterNot { session.isHidden(it.id) } else notes,
      arabicText = arabicText,
      selectedIds = session.selectedIds,
      pendingCount = session.pendingCount,
      deleteFailed = session.deleteFailed
    ) { event ->
      when (event) {
        is NotesEvent.Tap -> onNoteClick(event.id, notes, longPress = false)
        is NotesEvent.LongPress -> onNoteClick(event.id, notes, longPress = true)
        is NotesEvent.OpenAyah -> if (session.selectedIds.isEmpty()) onOpenAyah(event.ayah)
        NotesEvent.Delete -> session.deleteSelected()
        NotesEvent.Undo -> session.clearPending()
        NotesEvent.DismissError -> session.deleteFailed = false
        NotesEvent.Stop -> session.commitPending()
        NotesEvent.Back -> if (session.selectedIds.isEmpty()) onBack() else session.selectedIds = emptySet()
      }
    }
  }

  private fun onNoteClick(id: String, notes: List<Note>?, longPress: Boolean) {
    if (session.isHidden(id) || notes.orEmpty().none { it.id == id }) return
    val selected = session.selectedIds
    when {
      id in selected -> session.selectedIds = selected - id
      longPress || selected.isNotEmpty() -> session.selectedIds = selected + id
      else -> onOpenNote(id)
    }
  }
}
