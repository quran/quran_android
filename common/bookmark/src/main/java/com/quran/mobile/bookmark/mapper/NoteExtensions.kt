package com.quran.mobile.bookmark.mapper

import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteBodyException
import com.quran.data.model.note.NoteRange
import com.quran.shared.persistence.TextLengthBound
import com.quran.shared.persistence.TextLengthField
import com.quran.shared.persistence.TextLengthLimitException
import com.quran.shared.persistence.util.fromPlatform
import com.quran.shared.persistence.model.Note as SyncNote

internal fun SyncNote.fromPlatform(): Note {
  return Note(
    id = id,
    body = body,
    ranges = ranges.map { range ->
      NoteRange(
        SuraAyah(range.startSura, range.startAyah),
        SuraAyah(range.endSura, range.endAyah)
      )
    },
    updatedAt = lastUpdated.fromPlatform()
  )
}

internal inline fun mapNoteBodyErrors(block: () -> Unit) {
  try {
    block()
  } catch (exception: TextLengthLimitException) {
    if (exception.field != TextLengthField.NOTE_BODY) throw exception
    throw when (exception.bound) {
      TextLengthBound.TOO_SHORT -> NoteBodyException.TooShort(exception.limit)
      TextLengthBound.TOO_LONG -> NoteBodyException.TooLong(exception.limit)
    }
  }
}
