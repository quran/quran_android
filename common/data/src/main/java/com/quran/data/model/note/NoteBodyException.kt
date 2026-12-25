package com.quran.data.model.note

/** Limits apply to the trimmed body in UTF-16 code units. */
sealed class NoteBodyException(message: String) : IllegalArgumentException(message) {
  class TooShort(val minLength: Int) :
    NoteBodyException("Notes need at least $minLength characters.")

  class TooLong(val maxLength: Int) :
    NoteBodyException("Notes can't be longer than $maxLength characters.")
}
