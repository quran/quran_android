package com.quran.labs.androidquran.ui.translation

import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.note.Note

data class AyahIndicators(
  val readingBookmarks: List<AyahReadingBookmark> = emptyList(),
  val collections: List<Tag> = emptyList(),
  val highlight: HighlightColor? = null,
  val noteCount: Int = 0
)

/** Only ayat on the tracked pages are candidates, even if a note spans the whole Quran. */
fun ayahIndicators(
  bookmarks: List<Bookmark>,
  tags: List<Tag>,
  highlights: List<Highlight>,
  readingBookmarks: List<ReadingBookmark>,
  notes: List<Note>,
  pageAyat: Set<SuraAyah>
): Map<SuraAyah, AyahIndicators> {
  val tagsById = tags.associateBy { it.id }
  val collections = bookmarks.mapNotNull { bookmark ->
    val sura = bookmark.sura ?: return@mapNotNull null
    val ayah = bookmark.ayah ?: return@mapNotNull null
    val key = SuraAyah(sura, ayah)
    if (key !in pageAyat) return@mapNotNull null
    key to bookmark.tags.mapNotNull { tagsById[it] }
  }.toMap()
  val pins = readingBookmarks.filterIsInstance<AyahReadingBookmark>()
    .filter { it.asSuraAyah() in pageAyat }
    .groupBy { it.asSuraAyah() }
  val colors = highlights.filter { it.suraAyah in pageAyat }.associate { it.suraAyah to it.color }
  val noteCounts = pageAyat.associateWith { ayah ->
    notes.count { it.overlaps(ayah, ayah) }
  }.filterValues { it > 0 }

  return (collections.keys + pins.keys + colors.keys + noteCounts.keys).associateWith { suraAyah ->
    AyahIndicators(
      readingBookmarks = pins[suraAyah].orEmpty().sortedBy { it.slot },
      collections = collections[suraAyah].orEmpty(),
      highlight = colors[suraAyah],
      noteCount = noteCounts[suraAyah] ?: 0
    )
  }
}
