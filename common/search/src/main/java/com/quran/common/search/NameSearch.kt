package com.quran.common.search

import java.text.Normalizer

/**
 * Normalizes names for substring matching, ignoring case, marks, and separators.
 * Callers should treat an empty normalized query as having no matches.
 */
fun normalizeNameForSearch(name: String): String {
  // Preserve letters from other Arabic-script languages while stripping Unicode marks.
  return Normalizer.normalize(name, Normalizer.Form.NFKD)
    .lowercase()
    .replace('ى', 'ا')
    .replace('ة', 'ه')
    .filter {
      // Indic vowel signs and viramas are marks, not letters, but they are
      // part of the name (e.g. Bengali আল-ফাতিহা) and must be kept. Marks
      // only, so Indic punctuation like the danda (।) stays ignored.
      (it.isLetterOrDigit() ||
        (it.code in 0x0900..0x0DFF &&
          (it.category == CharCategory.NON_SPACING_MARK ||
            it.category == CharCategory.COMBINING_SPACING_MARK ||
            it.category == CharCategory.ENCLOSING_MARK))) &&
        it != 'ʿ' && it != 'ʾ' && it != 'ـ'
    }
}
