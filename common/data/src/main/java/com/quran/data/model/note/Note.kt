package com.quran.data.model.note

import com.quran.data.model.SuraAyah
import kotlin.time.Instant

data class Note(
  val id: String,
  val body: String,
  val ranges: List<NoteRange>,
  val updatedAt: Instant
) {
  /** Whether any range shares an ayah with the selection from [start] through [end], inclusive. */
  fun overlaps(start: SuraAyah, end: SuraAyah): Boolean {
    return ranges.any { it.start <= end && it.end >= start }
  }

  override fun toString(): String = "Note(id=$id, ranges=$ranges, updatedAt=$updatedAt)"
}

data class NoteRange(val start: SuraAyah, val end: SuraAyah)
