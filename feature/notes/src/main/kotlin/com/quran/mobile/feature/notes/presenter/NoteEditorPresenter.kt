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
import com.quran.data.model.QuranText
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
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Call in the activity composition before launchMolecule, passing AppCoroutineScope for writes.
 * Rotation retains the session. Process recreation restores only the draft.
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

  @Composable
  fun present(): NoteEditorState {
    LaunchedEffect(Unit) {
      if (draft != null || session.error != null || session.result != null) return@LaunchedEffect
      try {
        draft = session.load()
        if (draft == null) session.error = NoteEditorError.NoteMissing
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: Exception) {
        session.error = NoteEditorError.LoadFailed
      }
    }

    val current = draft
    val ranges = current?.ranges.orEmpty()
    var arabicText by remember(ranges) { mutableStateOf<String?>(null) }
    LaunchedEffect(ranges) {
      if (ranges.isEmpty()) return@LaunchedEffect
      try {
        val verses = ranges.flatMap { uthmaniSource.getUthmaniVerses(it.start, it.end) }
        arabicText = joinUthmaniVerses(verses).take(MAX_PREVIEW_CHARS).ifEmpty { null }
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
      isNew = session.target is NoteEditorTarget.New,
      isWriting = session.isWriting,
      result = session.result,
      canSave = !session.isWriting && session.result == null && session.dialog == null && current?.canSave == true,
      minimumLengthHint = current?.minimumLengthHint,
      dialog = session.dialog,
      error = session.error,
      eventSink = ::handleEvent
    )
  }

  private fun joinUthmaniVerses(verses: List<QuranText>): String {
    if (verses.size < 2) return verses.firstOrNull()?.text.orEmpty().trim()
    // The mushaf font draws the ayah ornament around bare Arabic-Indic digits.
    val numbers = DecimalFormat("0", DecimalFormatSymbols(Locale.ROOT).apply { zeroDigit = '٠' })
    return verses.joinToString(" ") { "${it.text.trim()} ${numbers.format(it.ayah)}" }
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

    val current = draft
    when (event) {
      NoteEditorEvent.Close -> {
        if (current?.hasChanges == true) {
          session.dialog = NoteEditorDialog.DiscardChanges
        } else {
          session.result = NoteEditorResult.Closed
        }
      }
      NoteEditorEvent.Save -> if (current?.canSave == true) session.save(current.body)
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

  private companion object {
    const val MAX_PREVIEW_CHARS = 1_024
  }
}
