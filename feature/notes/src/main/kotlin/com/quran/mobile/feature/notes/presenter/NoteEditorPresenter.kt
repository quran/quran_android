package com.quran.mobile.feature.notes.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.quran.data.dao.NotesDao
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.mobile.feature.notes.NoteEditorDraft
import com.quran.mobile.feature.notes.state.NoteEditorDialog
import com.quran.mobile.feature.notes.state.NoteEditorError
import com.quran.mobile.feature.notes.state.NoteEditorEvent
import com.quran.mobile.feature.notes.state.NoteEditorResult
import com.quran.mobile.feature.notes.state.NoteEditorState
import com.quran.mobile.feature.notes.state.NoteEditorTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.take

/**
 * Call in the activity composition before launchMolecule, passing AppCoroutineScope for writes.
 * Only edits are saved. A reader reloads the current note after process recreation.
 */
@Composable
internal fun rememberNoteEditorPresenter(
  target: NoteEditorTarget,
  notesDao: NotesDao,
  uthmaniSource: UthmaniAyahTextSource,
  appScope: CoroutineScope
): NoteEditorPresenter {
  val session = retain(target) { NoteEditorSession(target, notesDao, appScope) }
  val draft = rememberSaveable(target, stateSaver = NoteEditorDraft.Saver) {
    mutableStateOf<NoteEditorDraft?>(null)
  }
  return remember(session) { NoteEditorPresenter(session, draft, uthmaniSource) }
}

internal class NoteEditorPresenter(
  private val session: NoteEditorSession,
  draft: MutableState<NoteEditorDraft?>,
  private val uthmaniSource: UthmaniAyahTextSource
) {
  private var draft by draft
  private var readingNote by mutableStateOf<NoteEditorDraft?>(null)
  private val currentNote: NoteEditorDraft?
    get() = draft ?: readingNote.takeUnless { session.error == NoteEditorError.NoteMissing }
  private val canLoad: Boolean
    get() = draft == null && !session.isWriting && session.result == null && session.error == null

  @Composable
  fun present(): NoteEditorState {
    val target = session.target
    val isReading = target is NoteEditorTarget.Existing && target.startReading && draft == null
    if (canLoad) {
      LaunchedEffect(Unit) { load(isReading) }
    }

    val current = currentNote
    val ranges = current?.ranges.orEmpty()
    var arabicText by remember(ranges) { mutableStateOf<String?>(null) }
    LaunchedEffect(ranges) {
      if (ranges.isEmpty()) return@LaunchedEffect
      try {
        arabicText = uthmaniSource.readNoteVersePreview(ranges)
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: Exception) {
        arabicText = null
      }
    }

    return NoteEditorState(
      text = current?.editor,
      ranges = ranges,
      updatedAt = current?.updatedAt,
      arabicText = arabicText,
      isNew = target is NoteEditorTarget.New,
      isReading = isReading,
      isWriting = session.isWriting,
      result = session.result,
      canSave = !session.isWriting && session.result == null && session.dialog == null && draft?.canSave == true,
      minimumLengthHint = draft?.minimumLengthHint,
      dialog = session.dialog,
      error = session.error,
      eventSink = ::handleEvent
    )
  }

  private suspend fun load(isReading: Boolean) {
    try {
      val drafts = session.drafts()
      val source = if (isReading) drafts else drafts.take(1)
      source.collect { note ->
        // Edit or Delete can arrive before recomposition cancels this collection.
        if (!canLoad) return@collect
        if (isReading) readingNote = note else draft = note
        if (note == null) {
          session.dialog = null
          session.error = NoteEditorError.NoteMissing
        }
      }
    } catch (exception: CancellationException) {
      throw exception
    } catch (_: Exception) {
      if (!canLoad) return
      readingNote = null
      session.dialog = null
      session.error = NoteEditorError.LoadFailed
    }
  }

  private fun handleEvent(event: NoteEditorEvent) {
    if (session.isWriting || session.result != null) return
    val dialog = session.dialog
    if (dialog != null) {
      when {
        event == NoteEditorEvent.DismissDialog -> Unit
        event == NoteEditorEvent.ConfirmDiscard && dialog == NoteEditorDialog.DiscardChanges ->
          session.result = NoteEditorResult.Closed
        event == NoteEditorEvent.ConfirmDelete && dialog == NoteEditorDialog.DeleteNote -> session.delete()
        else -> return
      }
      session.dialog = null
      return
    }

    val current = currentNote
    when (event) {
      NoteEditorEvent.Close -> {
        if (draft?.hasChanges == true) {
          session.dialog = NoteEditorDialog.DiscardChanges
        } else {
          session.result = NoteEditorResult.Closed
        }
      }
      NoteEditorEvent.Edit -> draft = current
      NoteEditorEvent.Save -> draft?.takeIf { it.canSave }?.let { session.save(it.body) }
      NoteEditorEvent.Delete -> if (current != null && session.target is NoteEditorTarget.Existing) {
        if (current.minimumLengthHint == null) session.dialog = NoteEditorDialog.DeleteNote
      }
      NoteEditorEvent.DismissError -> {
        session.error = null
        if (current == null) session.result = NoteEditorResult.Closed
      }
      NoteEditorEvent.ConfirmDiscard, NoteEditorEvent.ConfirmDelete, NoteEditorEvent.DismissDialog -> Unit
    }
  }
}
