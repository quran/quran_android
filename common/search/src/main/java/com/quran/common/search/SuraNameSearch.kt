package com.quran.common.search

/**
 * Returns distinct one-based sura numbers in Quran order for a name or part of a name.
 * Each list in [suraNames] contains names in sura order, for example one list per language.
 * Set [exactMatch] to require equality after name normalization.
 */
fun findSurasByName(
  query: String,
  suraNames: List<List<String>>,
  exactMatch: Boolean = false,
): List<Int> {
  val normalizedQuery = normalizeNameForSearch(query)
  return if (normalizedQuery.isEmpty()) {
    emptyList()
  } else {
    suraNames.flatMap { names ->
      names.mapIndexedNotNull { index, name ->
        val normalizedName = normalizeNameForSearch(name)
        (index + 1).takeIf {
          if (exactMatch) normalizedName == normalizedQuery else normalizedName.contains(normalizedQuery)
        }
      }
    }.distinct().sorted()
  }
}
