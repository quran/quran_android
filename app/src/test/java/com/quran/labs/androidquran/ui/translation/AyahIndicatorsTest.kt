package com.quran.labs.androidquran.ui.translation

import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import org.junit.Test
import kotlin.time.Instant

class AyahIndicatorsTest {
  private val timestamp = Instant.fromEpochSeconds(1)

  @Test
  fun `all ranges count across suras without counting a note twice where they overlap`() {
    val page = setOf(
      SuraAyah(112, 3), SuraAyah(112, 4), SuraAyah(113, 1),
      SuraAyah(113, 2), SuraAyah(113, 3), SuraAyah(113, 4), SuraAyah(113, 5)
    )
    val note = note(
      "a",
      NoteRange(SuraAyah(112, 4), SuraAyah(113, 2)),
      NoteRange(SuraAyah(113, 1), SuraAyah(113, 3)),
      NoteRange(SuraAyah(113, 5), SuraAyah(113, 5))
    )

    val result = ayahIndicators(emptyList(), emptyList(), emptyList(), emptyList(), listOf(note), page)

    assertThat(result.mapValues { it.value.noteCount }).containsExactly(
      SuraAyah(112, 4), 1, SuraAyah(113, 1), 1, SuraAyah(113, 2), 1,
      SuraAyah(113, 3), 1, SuraAyah(113, 5), 1
    )
  }

  @Test
  fun `long ranges and ayat missing from this mushaf only count the ayat on the page`() {
    val page = setOf(SuraAyah(1, 6), SuraAyah(1, 7), SuraAyah(2, 1))
    val notes = listOf(
      note("a", NoteRange(SuraAyah(1, 1), SuraAyah(114, 6))),
      note("b", NoteRange(SuraAyah(1, 7), SuraAyah(1, 8))),
      note("c", NoteRange(SuraAyah(1, 8), SuraAyah(1, 8))),
      note("d", NoteRange(SuraAyah(1, 7), SuraAyah(2, 2)))
    )

    val result = ayahIndicators(emptyList(), emptyList(), emptyList(), emptyList(), notes, page)

    assertThat(result.mapValues { it.value.noteCount }).containsExactly(
      SuraAyah(1, 6), 1, SuraAyah(1, 7), 3, SuraAyah(2, 1), 2
    )
  }

  @Test
  fun `notes share an ayah with reading bookmarks, collections and a highlight`() {
    val ayah = SuraAyah(2, 1)
    val tag = Tag("tag", "Review")
    val pin = AyahReadingBookmark(ReadingBookmarkType.TEAL, 2, 1, timestamp)
    val result = ayahIndicators(
      bookmarks = listOf(Bookmark("bookmark", 2, 1, 2, tags = listOf(tag.id))),
      tags = listOf(tag),
      highlights = listOf(Highlight(ayah, HighlightColor.BLUE, timestamp)),
      readingBookmarks = listOf(pin),
      notes = listOf(note("a", NoteRange(ayah, ayah))),
      pageAyat = setOf(ayah)
    )

    assertThat(result).containsExactly(
      ayah, AyahIndicators(listOf(pin), listOf(tag), HighlightColor.BLUE, noteCount = 1)
    )
  }

  private fun note(id: String, vararg ranges: NoteRange) =
    Note(id, "Text", ranges.toList(), timestamp)
}
