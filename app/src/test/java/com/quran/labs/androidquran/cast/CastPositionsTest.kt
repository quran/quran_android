package com.quran.labs.androidquran.cast

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class CastPositionsTest {

  // ayah starts in ms: index 0 is the basmala, then ayah 1, 2, 3, 4
  private val timings = longArrayOf(0L, 1000L, 5000L, 9000L, 12000L)
  private val timingOf: (Int) -> Long = { timings[it] }
  // entries 0 (basmala) to 4 (ayah 4): the count is the ayah count plus one
  private val timingCount = 5

  @Test
  fun `position before the first ayah is ayah 1`() {
    assertThat(CastPositions.ayahAt(0L, timingOf, timingCount)).isEqualTo(1)
  }

  @Test
  fun `position inside an ayah is that ayah`() {
    assertThat(CastPositions.ayahAt(6000L, timingOf, timingCount)).isEqualTo(2)
  }

  @Test
  fun `position exactly at an ayah start is that ayah`() {
    assertThat(CastPositions.ayahAt(9000L, timingOf, timingCount)).isEqualTo(3)
  }

  @Test
  fun `position past the last ayah start is the last ayah`() {
    assertThat(CastPositions.ayahAt(99_999L, timingOf, timingCount)).isEqualTo(4)
  }

  @Test
  fun `single ayah surah is always ayah 1`() {
    assertThat(CastPositions.ayahAt(500L, timingOf, 2)).isEqualTo(1)
  }

  @Test
  fun `gapless stream address names only the surah`() {
    val url = CastPositions.streamUrl(
      "https://example.com/reciter/", "mp3", gapless = true, sura = 2, ayah = 255
    )
    assertThat(url).isEqualTo("https://example.com/reciter/002.mp3")
  }

  @Test
  fun `gapped stream address names the surah and ayah`() {
    val url = CastPositions.streamUrl(
      "https://example.com/reciter/", "mp3", gapless = false, sura = 2, ayah = 255
    )
    assertThat(url).isEqualTo("https://example.com/reciter/002255.mp3")
  }

  @Test
  fun `stream address keeps the file extension`() {
    val url = CastPositions.streamUrl(
      "https://example.com/reciter/", "opus", gapless = false, sura = 114, ayah = 6
    )
    assertThat(url).isEqualTo("https://example.com/reciter/114006.opus")
  }
}
