package com.quran.mobile.feature.notes.presenter

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quran.data.dao.NotesDao
import com.quran.data.model.note.NoteBodyException
import com.quran.mobile.feature.notes.NoteEditorDraft
import com.quran.mobile.feature.notes.state.NoteEditorDialog
import com.quran.mobile.feature.notes.state.NoteEditorError
import com.quran.mobile.feature.notes.state.NoteEditorResult
import com.quran.mobile.feature.notes.state.NoteEditorTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal class NoteEditorSession(
  val target: NoteEditorTarget,
  private val notesDao: NotesDao,
  private val appScope: CoroutineScope
) {
  var dialog by mutableStateOf<NoteEditorDialog?>(null)
  var error by mutableStateOf<NoteEditorError?>(null)
  var result by mutableStateOf<NoteEditorResult?>(null)
  var isWriting by mutableStateOf(false)
    private set

  suspend fun load(): NoteEditorDraft? {
    return when (target) {
      is NoteEditorTarget.New -> NoteEditorDraft("", listOf(target.range), null)
      is NoteEditorTarget.Existing -> {
        val note = notesDao.notesFlow().first().find { it.id == target.id } ?: return null
        NoteEditorDraft(note.body, note.ranges, note.updatedAt)
      }
    }
  }

  fun save(body: String) = write(NoteEditorError.SaveFailed) {
    when (target) {
      is NoteEditorTarget.New -> notesDao.addNote(body, target.range.start, target.range.end)
      is NoteEditorTarget.Existing -> notesDao.updateNote(target.id, body)
    }
    true
  }

  fun delete() {
    if (target !is NoteEditorTarget.Existing) return
    write(NoteEditorError.DeleteFailed) { notesDao.deleteNote(target.id) }
  }

  private fun write(failure: NoteEditorError, action: suspend () -> Boolean) {
    if (isWriting || result != null) return
    isWriting = true
    error = null
    appScope.launch {
      try {
        if (action()) {
          result = if (target is NoteEditorTarget.New) NoteEditorResult.NewNoteSaved else NoteEditorResult.Closed
        } else {
          error = NoteEditorError.NoteMissing
        }
      } catch (exception: CancellationException) {
        throw exception
      } catch (exception: NoteBodyException.TooLong) {
        error = NoteEditorError.TooLong(exception.maxLength)
      } catch (exception: NoteBodyException.TooShort) {
        error = NoteEditorError.TooShort(exception.minLength)
      } catch (_: IllegalArgumentException) {
        error = if (target is NoteEditorTarget.Existing && failure == NoteEditorError.SaveFailed) {
          NoteEditorError.NoteMissing
        } else {
          failure
        }
      } catch (_: Exception) {
        error = failure
      } finally {
        isWriting = false
      }
    }
  }
}
