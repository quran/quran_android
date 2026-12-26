package com.quran.data.core

import com.quran.data.model.JumpLocation
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.isAt
import dev.zacsweers.metro.Inject
import kotlin.time.Instant

/** The bookmark to offer at [target]: one that's already there, or else the suggested one. */
fun suggestedBookmarkFor(
  target: ReadingBookmarkTarget,
  bookmarks: List<ReadingBookmark>,
  suggestedType: ReadingBookmarkType
): ReadingBookmark {
  val bookmarksHere = bookmarks.filter { it.isAt(target) }
  return bookmarksHere.firstOrNull { it.slot == suggestedType }
    ?: bookmarksHere.maxByOrNull { it.timestamp }
    ?: bookmarks.firstOrNull { it.slot == suggestedType }
    ?: EmptyReadingBookmark(suggestedType, Instant.DISTANT_PAST)
}

class ReadingBookmarkSelector @Inject constructor(private val quranInfo: QuranInfo) {

  fun select(
    location: JumpLocation?,
    bookmarks: List<ReadingBookmark>,
    explicitType: ReadingBookmarkType? = null,
    previousType: ReadingBookmarkType? = null
  ): ReadingBookmarkType {
    val placed = bookmarks.filterNot { it is EmptyReadingBookmark }
    placed.firstOrNull { it.slot == explicitType }?.let { return it.slot }

    if (location is SuraAyah) {
      placed.filterIsInstance<AyahReadingBookmark>()
        .filter { it.asSuraAyah() == location }
        .maxByOrNull { it.timestamp }
        ?.let { return it.slot }
    }

    val page = when (location) {
      is Page -> location.page
      is SuraAyah -> quranInfo.getPageFromSuraAyah(location.sura, location.ayah)
      null -> null
    }
    if (page != null) {
      val pages = placed.map { it to pageOf(it) }
      pages.filter { it.second == page }
        .maxByOrNull { it.first.timestamp }
        ?.let { return it.first.slot }

      val preceding = pages.filter { it.second < page }.sortedByDescending { it.second }
      val closest = preceding.firstOrNull()
      if (closest != null) {
        val distance = page - closest.second
        val runnerUpDistance = preceding.getOrNull(1)?.let { page - it.second }
        val clearChoice = when {
          distance <= 25 -> runnerUpDistance == null || runnerUpDistance - distance >= 3
          // Longer jumps need a second bookmark for comparison and a wider lead.
          distance <= 40 -> runnerUpDistance != null && runnerUpDistance >= 2 * distance
          else -> false
        }
        if (clearChoice) return closest.first.slot
      }
    }

    return placed.firstOrNull { it.slot == previousType }?.slot
      ?: placed.maxByOrNull { it.timestamp }?.slot
      ?: bookmarks.firstOrNull()?.slot
      ?: ReadingBookmarkType.additionOrder.first()
  }

  private fun pageOf(bookmark: ReadingBookmark): Int = when (bookmark) {
    is PageReadingBookmark -> bookmark.page
    is AyahReadingBookmark -> quranInfo.getPageFromSuraAyah(bookmark.sura, bookmark.ayah)
    is EmptyReadingBookmark -> error("Empty bookmarks have no page")
  }
}
