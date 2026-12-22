package com.quran.mobile.feature.notes.presenter

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quran.data.dao.NotesDao
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

internal class NotesSession(
  private val notesDao: NotesDao,
  private val appScope: CoroutineScope
) {
  var selectedIds by mutableStateOf(emptySet<String>())
  var search by mutableStateOf<TextFieldState?>(null)
  var deleteFailed by mutableStateOf(false)
  private var pendingIds by mutableStateOf(emptySet<String>())
  private var deletingIds by mutableStateOf(emptySet<String>())
  private var timeout: Job? = null
  val pendingCount get() = pendingIds.size
  val hasHiddenNotes get() = pendingIds.isNotEmpty() || deletingIds.isNotEmpty()

  val notes = notesDao.notesFlow().onEach { notes ->
    if (selectedIds.isEmpty() && !hasHiddenNotes) return@onEach
    val ids = notes.mapTo(mutableSetOf()) { it.id }
    selectedIds = selectedIds.intersect(ids)
    pendingIds = pendingIds.intersect(ids)
    // A successful write can return before the list reflects it.
    deletingIds = deletingIds.intersect(ids)
  }

  fun isHidden(id: String) = id in pendingIds || id in deletingIds

  fun deleteSelected() {
    delete(selectedIds)
    selectedIds = emptySet()
  }

  fun delete(ids: Set<String>) {
    val newIds = ids - pendingIds - deletingIds
    if (newIds.isEmpty()) return
    deleteFailed = false
    pendingIds += newIds
    timeout?.cancel()
    timeout = appScope.launch(Dispatchers.Main.immediate) {
      delay(UNDO_DURATION_MS)
      timeout = null
      commitPending()
    }
  }

  fun clearPending() {
    timeout?.cancel()
    timeout = null
    pendingIds = emptySet()
  }

  fun commitPending() {
    val ids = pendingIds
    if (ids.isEmpty()) return
    deletingIds += ids
    clearPending()
    appScope.launch(Dispatchers.Main.immediate) {
      for (id in ids) {
        val deleted = try {
          notesDao.deleteNote(id)
        } catch (exception: CancellationException) {
          throw exception
        } catch (_: Exception) {
          false
        }
        if (!deleted) {
          deletingIds -= id
          deleteFailed = true
        }
      }
    }
  }

  private companion object {
    // Match BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS.
    const val UNDO_DURATION_MS = 4_000L
  }
}
