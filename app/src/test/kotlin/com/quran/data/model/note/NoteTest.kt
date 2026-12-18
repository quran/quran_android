package com.quran.data.model.note

import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import org.junit.Test
import kotlin.time.Instant

class NoteTest {
  private val note = Note(
    id = "1",
    body = "private",
    ranges = listOf(
      NoteRange(SuraAyah(2, 10), SuraAyah(2, 12)),
      NoteRange(SuraAyah(2, 285), SuraAyah(3, 2))
    ),
    updatedAt = Instant.fromEpochSeconds(1_000)
  )

  @Test
  fun `overlap includes both endpoints and a selection containing a whole range`() {
    assertThat(note.overlaps(SuraAyah(2, 8), SuraAyah(2, 10))).isTrue()
    assertThat(note.overlaps(SuraAyah(2, 12), SuraAyah(2, 14))).isTrue()
    assertThat(note.overlaps(SuraAyah(1, 7), SuraAyah(2, 13))).isTrue()
  }

  @Test
  fun `a single ayah inside a later range can be on either side of a sura boundary`() {
    assertThat(note.overlaps(SuraAyah(2, 286), SuraAyah(2, 286))).isTrue()
    assertThat(note.overlaps(SuraAyah(3, 1), SuraAyah(3, 1))).isTrue()
  }

  @Test
  fun `the gap between ranges and adjacent ayat do not overlap`() {
    assertThat(note.overlaps(SuraAyah(2, 1), SuraAyah(2, 9))).isFalse()
    assertThat(note.overlaps(SuraAyah(2, 13), SuraAyah(2, 284))).isFalse()
    assertThat(note.overlaps(SuraAyah(3, 3), SuraAyah(3, 4))).isFalse()
  }

  @Test
  fun `string representation omits the body`() {
    assertThat(note.toString()).doesNotContain(note.body)
  }
}
