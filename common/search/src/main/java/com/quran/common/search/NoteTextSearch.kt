package com.quran.common.search

import java.text.Normalizer

/** Matches a query against bodies prepared with [foldNoteTextForSearch]. */
class NoteTextQuery(query: String) {
  internal val needle = foldNoteTextForSearch(query)

  fun matches(foldedBody: String): Boolean = needle.isNotEmpty() && foldedBody.contains(needle)
}

/** Keeps offsets into the displayed text so it can be searched repeatedly without folding it again. */
class NoteTextIndex(private val text: String) {
  private val offsets = IntArray(text.length)
  private val folded = buildString(text.length) {
    text.forEachFoldedChar { index, char ->
      offsets[length] = index
      append(char)
    }
  }

  /** UTF-16 offset of the first match in the original text, or null if there is none. */
  fun firstMatchStart(query: NoteTextQuery): Int? =
    if (query.needle.isEmpty()) null else offsets.getOrNull(folded.indexOf(query.needle))

  /** Non-overlapping UTF-16 ranges in reading order, including marks on the last matched letter. */
  fun matchRanges(query: NoteTextQuery): List<IntRange> {
    val needle = query.needle
    if (needle.isEmpty()) return emptyList()
    return buildList {
      var start = folded.indexOf(needle)
      while (start >= 0) {
        var end = offsets[start + needle.lastIndex] + 1
        while (end < text.length && text[end].belongsToPreviousLetter()) end++
        add(offsets[start] until end)
        start = folded.indexOf(needle, start + needle.length)
      }
    }
  }
}

/** Folds note text for substring search, preserving words and punctuation except Markdown emphasis. */
fun foldNoteTextForSearch(text: String): String = buildString(text.length) {
  text.forEachFoldedChar { _, char -> append(char) }
}

private inline fun String.forEachFoldedChar(emit: (sourceIndex: Int, folded: Char) -> Unit) {
  for (index in indices) {
    val char = this[index]
    if (char.isNoteMark()) continue
    val folded = when (char) {
      '*', '_' -> continue
      // Invisible joiners and direction marks.
      in '\u200b'..'\u200f', in '\u202a'..'\u202e', in '\u2060'..'\u2069', '\ufeff' -> continue
      '\n', '\u00a0' -> ' '
      'ı' -> 'i'
      'ς' -> 'σ'
      'أ', 'إ', 'آ', 'ٱ' -> 'ا'
      'ؤ' -> 'و'
      'ة' -> 'ه'
      'ئ', 'ى', 'ی' -> 'ي'
      'ک' -> 'ك'
      'ۂ' -> 'ہ'
      'ۓ' -> 'ے'
      'ۀ' -> 'ە'
      else -> if (char.code < 128 || char.isArabic() || !char.isLetter()) char else char.withoutAccent()
    }
    emit(index, folded.lowercaseChar())
  }
}

private fun Char.isArabic() = this in '\u0600'..'\u06ff' || this in '\u0898'..'\u08ff'

private fun Char.isNoteMark() = this == 'ـ' || this in '\u0300'..'\u036f' ||
    (isArabic() && category == CharCategory.NON_SPACING_MARK)

private fun Char.belongsToPreviousLetter() = this == 'ـ' ||
    category == CharCategory.NON_SPACING_MARK || category == CharCategory.COMBINING_SPACING_MARK

private fun Char.withoutAccent(): Char {
  // Keep decompositions such as Indic vowel signs intact.
  val parts = Normalizer.normalize(toString(), Normalizer.Form.NFD)
  return if (parts.length > 1 && parts[1] in '\u0300'..'\u036f') parts[0] else this
}
