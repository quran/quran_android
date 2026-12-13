package com.quran.common.search

import java.text.Normalizer

/**
 * Returns distinct one-based sura numbers in Quran order for a name or part of a name.
 * Each list in [suraNames] contains names in sura order, for example one list per language.
 */
fun findSurasByName(query: String, suraNames: List<List<String>>): List<Int> {
  val normalizedQuery = normalizeSuraName(query)
  return if (normalizedQuery.isEmpty()) {
    emptyList()
  } else {
    suraNames.flatMap { names ->
      names.mapIndexedNotNull { index, name ->
        (index + 1).takeIf { normalizeSuraName(name).contains(normalizedQuery) }
      }
    }.distinct().sorted()
  }
}

private fun normalizeSuraName(name: String): String {
  // Preserve letters from other Arabic-script languages while stripping Unicode marks.
  return Normalizer.normalize(name, Normalizer.Form.NFKD)
    .lowercase()
    .replace('ى', 'ا')
    .filter { it.isLetterOrDigit() && it != 'ʿ' && it != 'ʾ' && it != 'ـ' }
}
