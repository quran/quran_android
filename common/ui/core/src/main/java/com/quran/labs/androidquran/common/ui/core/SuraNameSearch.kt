package com.quran.labs.androidquran.common.ui.core

import android.content.Context
import android.content.res.Configuration
import com.quran.mobile.common.ui.core.R
import java.util.Locale
import com.quran.common.search.findSurasByName as matchSuraNames

/**
 * Returns sura numbers and the names and locales that matched, in Quran order.
 * If multiple versions of a name match, uses the current locale's name and locale.
 * Set [exactMatch] to require equality after name normalization in any searched locale.
 */
fun findSuraNameMatches(
  context: Context,
  query: String,
  exactMatch: Boolean = false,
): Map<Int, SuraNameMatch> {
  if (query.isBlank()) return emptyMap()

  val contexts = buildList {
    add(context)
    for (locale in listOf(Locale.forLanguageTag("ar"), Locale.ENGLISH)) {
      val configuration = Configuration(context.resources.configuration).apply {
        setLocale(locale)
      }
      add(context.createConfigurationContext(configuration))
    }
  }
  val names = contexts.map { it.resources.getStringArray(R.array.sura_names).toList() }
  val matches = mutableMapOf<Int, MutableSet<SuraNameMatch>>()
  for ((index, localizedNames) in names.withIndex()) {
    val locale = contexts[index].resources.configuration.locales[0]
    for (sura in matchSuraNames(query, listOf(localizedNames), exactMatch = exactMatch)) {
      matches.getOrPut(sura) { mutableSetOf() }.add(SuraNameMatch(localizedNames[sura - 1], locale))
    }
  }
  return matches.toSortedMap().mapValues { (sura, matchingNames) ->
    matchingNames.singleOrNull() ?: SuraNameMatch(
      names.first()[sura - 1], context.resources.configuration.locales[0]
    )
  }
}

data class SuraNameMatch(val name: String, val locale: Locale)
