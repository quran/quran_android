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
    .filter { it.isLetterOrDigit() && it != 'ʿ' && it != 'ʾ' && it != 'ـ' }
}
