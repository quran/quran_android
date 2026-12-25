package com.quran.labs.feature.autoquran.common

import android.provider.MediaStore
import androidx.media3.common.MediaItem
import com.quran.common.search.normalizeNameForSearch

internal data class AudioSearchQuery(val suraName: String?, val qariName: String?)

/** Recognizes sura prefixes and explicit "sura by reciter" or "سورة بصوت قارئ" queries. */
internal fun parseAudioSearchQuery(query: String): AudioSearchQuery? {
  val words = query.trim().split(Regex("\\s+"))
  val separator = words.indexOfFirst {
    normalizeNameForSearch(it) in setOf("by", "بصوت")
  }
  if (separator == -1) {
    return stripSuraPrefix(query)?.let { AudioSearchQuery(suraName = it, qariName = null) }
  }

  // Keep empty sides as constraints so incomplete requests cannot play unrelated audio.
  val suraName = words.take(separator).joinToString(" ")
  return AudioSearchQuery(
    suraName = stripSuraPrefix(suraName) ?: suraName,
    qariName = words.drop(separator + 1).joinToString(" "),
  )
}

/** Media3 metadata and legacy voice extras take precedence over parsed query fields. */
internal fun MediaItem.audioSearchQuery(
  findSuraMatches: (String) -> Set<Int>,
  findQariMatches: (String) -> Set<Int>,
  isExactSuraName: (String) -> Boolean,
): AudioSearchQuery? {
  val query = requestMetadata.searchQuery.orEmpty()
  val parsed = parseAudioSearchQuery(query)
  val extras = requestMetadata.extras
  val title = mediaMetadata.title?.toString()?.takeIf { it.isNotBlank() }
    ?: extras?.getString(MediaStore.EXTRA_MEDIA_TITLE)?.takeIf { it.isNotBlank() }
  var suraName = title?.let { stripSuraPrefix(it) ?: it } ?: parsed?.suraName
  var qariName = mediaMetadata.artist?.toString()?.takeIf { it.isNotBlank() }
    ?: extras?.getString(MediaStore.EXTRA_MEDIA_ARTIST)?.takeIf { it.isNotBlank() }
    ?: parsed?.qariName

  // Treat catalog aliases as repeated hints, but preserve an exact sura query
  // when only the reciter is supplied: a sura name may also occur in a reciter's name.
  if (parsed == null && query.isNotBlank()) {
    if (suraName == null && qariName != null) {
      if (isExactSuraName(query) || !matchesHint(query, qariName, findQariMatches)) {
        suraName = query
      }
    } else if (qariName == null && suraName != null && !matchesHint(query, suraName, findSuraMatches)) {
      qariName = query
    }
  }
  return if (suraName == null && qariName == null) null else {
    AudioSearchQuery(suraName, qariName)
  }
}

private fun matchesHint(query: String, hint: String, findMatches: (String) -> Set<Int>): Boolean {
  val queryMatches = findMatches(query)
  return queryMatches.isNotEmpty() && findMatches(hint).any { it in queryMatches }
}

private fun stripSuraPrefix(query: String): String? {
  val words = query.trim().split(Regex("\\s+"), limit = 2)
  val prefix = words.first()
  // Match English keywords literally so Turkish "Şûrâ" remains a sura name.
  return if (
    prefix.lowercase() in setOf("sura", "surah") ||
    normalizeNameForSearch(prefix) == normalizeNameForSearch("سورة")
  ) {
    words.getOrElse(1) { "" }
  } else {
    null
  }
}
