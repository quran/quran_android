package com.quran.mobile.feature.notes.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.quran.data.dao.NotesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.source.ArabicShareTextSource
import kotlinx.coroutines.CancellationException

internal data class NotesState(
  val notes: List<Note>?,
  val arabicText: Map<SuraAyah, String>,
  val eventSink: (NotesEvent) -> Unit
)

internal sealed interface NotesEvent {
  data class OpenNote(val id: String) : NotesEvent
  data class OpenAyah(val ayah: SuraAyah) : NotesEvent
  data object Back : NotesEvent
}

internal class NotesPresenter(
  notesDao: NotesDao,
  private val arabicSource: ArabicShareTextSource,
  private val onOpenNote: (String) -> Unit,
  private val onOpenAyah: (SuraAyah) -> Unit,
  private val onBack: () -> Unit
) {
  private val notesFlow = notesDao.notesFlow()

  @Composable
  fun present(): NotesState {
    val notes by notesFlow.collectAsState(null)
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

    return NotesState(notes, arabicText) { event ->
      when (event) {
        is NotesEvent.OpenNote -> onOpenNote(event.id)
        is NotesEvent.OpenAyah -> onOpenAyah(event.ayah)
        NotesEvent.Back -> onBack()
      }
    }
  }
}
