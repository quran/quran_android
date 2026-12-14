package com.quran.common.search

/**
 * Returns distinct one-based sura numbers in Quran order for a name or part of a name.
 * Each list in [suraNames] contains names in sura order, for example one list per language.
 */
fun findSurasByName(query: String, suraNames: List<List<String>>): List<Int> {
  val normalizedQuery = normalizeNameForSearch(query)
  return if (normalizedQuery.isEmpty()) {
    emptyList()
  } else {
    suraNames.flatMap { names ->
      names.mapIndexedNotNull { index, name ->
        (index + 1).takeIf { normalizeNameForSearch(name).contains(normalizedQuery) }
      }
    }.distinct().sorted()
  }
}
