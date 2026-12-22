package com.quran.mobile.feature.notes.presenter

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.quran.common.search.NoteTextQuery
import com.quran.common.search.foldNoteTextForSearch
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private const val INITIAL_PREVIEW_COUNT = 20

internal data class NotesState(
  val notes: List<Note>?,
  val arabicText: Map<List<NoteRange>, String>,
  val search: TextFieldState? = null,
  val query: String = "",
  val noMatches: Boolean = false,
  val selectedIds: Set<String> = emptySet(),
  val pendingCount: Int = 0,
  val deleteFailed: Boolean = false,
  val shareFailed: Boolean = false,
  val eventSink: (NotesEvent) -> Unit
) {
  val isSelecting get() = selectedIds.isNotEmpty()
}

internal sealed interface NotesEvent {
  data class Tap(val id: String) : NotesEvent
  data class LongPress(val id: String) : NotesEvent
  data class OpenAyah(val ayah: SuraAyah) : NotesEvent
  data class DeleteNote(val id: String) : NotesEvent
  data object Search : NotesEvent
  data object ClearSearch : NotesEvent
  data object ShareSelected : NotesEvent
  data object ShareAll : NotesEvent
  data object Delete : NotesEvent
  data object Undo : NotesEvent
  data object DismissError : NotesEvent
  data object Stop : NotesEvent
  data object Back : NotesEvent
}

internal class NotesPresenter(
  private val session: NotesSession,
  private val uthmaniSource: UthmaniAyahTextSource,
  private val matchingSuras: (String) -> Set<Int>,
  private val onOpenNote: (String) -> Unit,
  private val onOpenAyah: (SuraAyah) -> Unit,
  private val onShare: suspend (List<Note>) -> Unit,
  private val onBack: () -> Unit
) {
  private var shareJob: Job? = null
  private var shareFailed by mutableStateOf(false)

  @Composable
  fun present(): NotesState {
    val scope = rememberCoroutineScope()
    val notes by session.notes.collectAsState(null)
    val noteRanges = remember(notes) {
      notes.orEmpty().mapTo(mutableSetOf()) { it.ranges }
    }
    val arabicText by produceState<Map<List<NoteRange>, String>>(emptyMap(), noteRanges) {
      val texts = value.toMutableMap()
      texts.keys.retainAll(noteRanges)
      for ((index, ranges) in noteRanges.withIndex()) {
        if (index == INITIAL_PREVIEW_COUNT) value = texts.toMap()
        if (ranges in texts) continue
        val text = try {
          uthmaniSource.readNoteVersePreview(ranges)
        } catch (exception: CancellationException) {
          throw exception
        } catch (_: Exception) {
          null
        }
        if (text != null) texts[ranges] = text
      }
      value = texts.toMap()
    }

    val visible = if (session.hasHiddenNotes) notes?.filterNot { session.isHidden(it.id) } else notes
    val search = session.search
    val query = search?.text?.trim()?.toString().orEmpty()
    val foldedBodies by remember(notes) {
      lazy { notes.orEmpty().associate { it.id to foldNoteTextForSearch(it.body) } }
    }
    val suras = remember(query) { if (query.isEmpty()) emptySet() else matchingSuras(query) }
    val matches = remember(visible, query) {
      if (visible == null || query.isEmpty()) {
        visible
      } else {
        val text = NoteTextQuery(query)
        visible.filter { note ->
          text.matches(foldedBodies.getValue(note.id)) || note.ranges.any { range ->
            suras.any { it in range.start.sura..range.end.sura }
          }
        }
      }
    }

    return NotesState(
      notes = matches,
      arabicText = arabicText,
      search = search,
      query = query,
      noMatches = !visible.isNullOrEmpty() && matches.isNullOrEmpty(),
      selectedIds = session.selectedIds,
      pendingCount = session.pendingCount,
      deleteFailed = session.deleteFailed,
      shareFailed = shareFailed
    ) { event ->
      when (event) {
        NotesEvent.Search -> if (session.selectedIds.isEmpty() && session.search == null) {
          session.search = TextFieldState()
        }
        NotesEvent.ClearSearch -> session.search?.clearText()
        is NotesEvent.Tap -> onNoteClick(event.id, notes, longPress = false)
        is NotesEvent.LongPress -> onNoteClick(event.id, notes, longPress = true)
        is NotesEvent.OpenAyah -> if (session.selectedIds.isEmpty()) {
          shareJob?.cancel()
          onOpenAyah(event.ayah)
        }
        NotesEvent.ShareSelected -> share(scope, notes, selectedOnly = true)
        NotesEvent.ShareAll -> if (session.search == null) share(scope, notes, selectedOnly = false)
        is NotesEvent.DeleteNote -> if (session.selectedIds.isEmpty() && notes.orEmpty().any { it.id == event.id }) {
          session.delete(setOf(event.id))
        }
        NotesEvent.Delete -> session.deleteSelected()
        NotesEvent.Undo -> session.clearPending()
        NotesEvent.DismissError -> {
          session.deleteFailed = false
          shareFailed = false
        }
        NotesEvent.Stop -> {
          shareJob?.cancel()
          session.commitPending()
        }
        NotesEvent.Back -> when {
          session.selectedIds.isNotEmpty() -> session.selectedIds = emptySet()
          session.search != null -> session.search = null
          else -> {
            shareJob?.cancel()
            onBack()
          }
        }
      }
    }
  }

  private fun share(scope: CoroutineScope, notes: List<Note>?, selectedOnly: Boolean) {
    if (shareJob?.isActive == true) return
    val selected = session.selectedIds
    if (selectedOnly != selected.isNotEmpty()) return
    val sharing = notes.orEmpty().filter { !session.isHidden(it.id) && (!selectedOnly || it.id in selected) }
    if (sharing.isEmpty()) return
    session.selectedIds = emptySet()
    shareJob = scope.launch {
      try {
        onShare(sharing)
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: Exception) {
        shareFailed = true
      }
    }
  }

  private fun onNoteClick(id: String, notes: List<Note>?, longPress: Boolean) {
    if (session.isHidden(id) || notes.orEmpty().none { it.id == id }) return
    val selected = session.selectedIds
    when {
      id in selected -> session.selectedIds = selected - id
      longPress || selected.isNotEmpty() -> session.selectedIds = selected + id
      else -> {
        shareJob?.cancel()
        onOpenNote(id)
      }
    }
  }
}
