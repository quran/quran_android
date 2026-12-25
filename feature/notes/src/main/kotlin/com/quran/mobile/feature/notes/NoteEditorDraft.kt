package com.quran.mobile.feature.notes

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.text.TextRange
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteRange
import kotlin.time.Instant

internal class NoteEditorDraft(
  private val loadedBody: String,
  val ranges: List<NoteRange>,
  val updatedAt: Instant?,
  val editor: TextFieldState = TextFieldState(loadedBody)
) {
  val body: String get() = editor.text.toString()

  private val trimmed by derivedStateOf { body.trim() }
  val hasChanges by derivedStateOf { trimmed != loadedBody.trim() }

  val canSave: Boolean
    get() = hasChanges && trimmed.length >= MIN_LENGTH

  val minimumLengthHint: Int?
    get() = MIN_LENGTH.takeIf { hasChanges && trimmed.length in 1 until MIN_LENGTH }

  companion object {
    private const val MIN_LENGTH = 6

    val Saver = listSaver<NoteEditorDraft?, Any>(
      save = { draft ->
        if (draft == null) return@listSaver emptyList()
        val ranges = draft.ranges.flatMap { (start, end) ->
          listOf(start.sura, start.ayah, end.sura, end.ayah)
        }.toIntArray()
        val selection = draft.editor.selection
        listOf(
          draft.loadedBody, draft.body, selection.start, selection.end,
          ranges, draft.updatedAt?.toString().orEmpty()
        )
      },
      restore = { saved ->
        NoteEditorDraft(
          loadedBody = saved[0] as String,
          editor = TextFieldState(saved[1] as String, TextRange(saved[2] as Int, saved[3] as Int)),
          ranges = (saved[4] as IntArray).asList().chunked(4) { (sura, ayah, endSura, endAyah) ->
            NoteRange(SuraAyah(sura, ayah), SuraAyah(endSura, endAyah))
          },
          updatedAt = (saved[5] as String).takeIf { it.isNotEmpty() }?.let(Instant::parse)
        )
      }
    )
  }
}
