package com.quran.common.search

import java.text.Normalizer

/** Matches a query against bodies prepared with [foldNoteTextForSearch]. */
class NoteTextQuery(query: String) {
  private val needle = foldNoteTextForSearch(query)

  fun matches(foldedBody: String): Boolean = needle.isNotEmpty() && foldedBody.contains(needle)
}

/** Folds note text for substring search, preserving words and punctuation except Markdown emphasis. */
fun foldNoteTextForSearch(text: String): String = buildString(text.length) {
  text.forEachFoldedChar { _, char -> append(char) }
}

private inline fun String.forEachFoldedChar(emit: (sourceIndex: Int, folded: Char) -> Unit) {
  for (index in indices) {
    val char = this[index]
    val folded = when (char) {
      '*', '_', 'ـ', in '\u0300'..'\u036f' -> continue
      // Invisible joiners and direction marks.
      in '\u200b'..'\u200f', in '\u202a'..'\u202e', in '\u2060'..'\u2069', '\ufeff' -> continue
      '\n', '\u00a0' -> ' '
      'ı' -> 'i'
      'ς' -> 'σ'
      'أ', 'إ', 'آ', 'ٱ' -> 'ا'
      'ؤ' -> 'و'
      'ئ', 'ى', 'ی' -> 'ي'
      'ک' -> 'ك'
      'ۂ' -> 'ہ'
      'ۓ' -> 'ے'
      'ۀ' -> 'ە'
      in '\u0600'..'\u06ff', in '\u0898'..'\u08ff' -> {
        if (char.category == CharCategory.NON_SPACING_MARK) continue
        char
      }
      else -> if (char.code < 128 || !char.isLetter()) char else char.withoutAccent()
    }
    emit(index, folded.lowercaseChar())
  }
}

private fun Char.withoutAccent(): Char {
  // Keep decompositions such as Indic vowel signs intact.
  val parts = Normalizer.normalize(toString(), Normalizer.Form.NFD)
  return if (parts.length > 1 && parts[1] in '\u0300'..'\u036f') parts[0] else this
}
