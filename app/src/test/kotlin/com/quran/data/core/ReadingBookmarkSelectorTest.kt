package com.quran.data.core

import com.google.common.truth.Truth.assertThat
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkTarget.Ayah
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.data.model.bookmark.ReadingBookmarkType.ORANGE
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import org.junit.Test
import kotlin.time.Instant

class ReadingBookmarkSelectorTest {
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val selector = ReadingBookmarkSelector(quranInfo)
  private val destination = SuraAyah(2, 255)
  private val destinationPage = quranInfo.getPageFromSuraAyah(2, 255)

  @Test
  fun `explicit placed color wins over exact ayah and recency`() {
    val bookmarks = listOf(page(TEAL, 1), ayah(RED, destination, 10))
    assertThat(selector.select(destination, bookmarks, explicitType = TEAL)).isEqualTo(TEAL)
  }

  @Test
  fun `unplaced explicit color is ignored and latest exact ayah wins`() {
    val bookmarks = listOf(
      ayah(TEAL, destination, 2),
      ayah(RED, destination, 3),
      EmptyReadingBookmark(ORANGE, time(20))
    )
    assertThat(selector.select(destination, bookmarks, explicitType = ORANGE)).isEqualTo(RED)
  }

  @Test
  fun `exact ayah beats a newer bookmark elsewhere on its page`() {
    val bookmarks = listOf(ayah(TEAL, destination), page(RED, destinationPage, 10))
    assertThat(selector.select(destination, bookmarks)).isEqualTo(TEAL)
  }

  @Test
  fun `same page includes ayah bookmarks and uses latest timestamp`() {
    val bookmarks = listOf(page(TEAL, destinationPage), ayah(RED, destination, 10))
    assertThat(selector.select(Page(destinationPage), bookmarks)).isEqualTo(RED)
    assertThat(selector.select(SuraAyah(2, 256), bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `same page beats a nearby predecessor and previous preference`() {
    val bookmarks = listOf(page(TEAL, 100), page(RED, 95, 10))
    assertThat(selector.select(Page(100), bookmarks, previousType = RED)).isEqualTo(TEAL)
  }

  @Test
  fun `closest predecessor wins with a three page advantage even when older`() {
    val bookmarks = listOf(page(TEAL, 90), page(RED, 87, 10), page(ORANGE, 101, 20))
    assertThat(selector.select(Page(100), bookmarks, previousType = RED)).isEqualTo(TEAL)
  }

  @Test
  fun `equal and two page gaps are ambiguous but three is sufficient`() {
    for (gap in 0..3) {
      val bookmarks = listOf(page(TEAL, 90), page(RED, 90 - gap, 10))
      val expected = if (gap == 3) TEAL else RED
      assertThat(selector.select(Page(100), bookmarks)).isEqualTo(expected)
    }
  }

  @Test
  fun `one page back is still ambiguous when another bookmark is two pages back`() {
    val bookmarks = listOf(page(TEAL, 99), page(RED, 98, 10))
    assertThat(selector.select(Page(100), bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `a lone predecessor wins only within twenty five pages`() {
    val bookmarks = listOf(page(TEAL, 75), page(RED, 200, 10))
    assertThat(selector.select(Page(100), bookmarks)).isEqualTo(TEAL)
    assertThat(selector.select(Page(101), bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `opening Al Ankabut suggests Ash Shuara over a newer bookmark in Hud`() {
    val hud = ayah(RED, SuraAyah(11, 50), 10)
    val shuara = ayah(TEAL, SuraAyah(26, 1))
    val ankabut = Page(quranInfo.getPageNumberForSura(29))

    assertThat(selector.select(ankabut, listOf(hud, shuara), previousType = RED)).isEqualTo(TEAL)
  }

  @Test
  fun `at twenty six pages the next closest predecessor must be at least twice as far`() {
    val closest = page(TEAL, 74)
    val twiceAsFar = page(RED, 48, 10)
    val justShort = page(RED, 49, 10)

    assertThat(selector.select(Page(100), listOf(closest, twiceAsFar))).isEqualTo(TEAL)
    assertThat(selector.select(Page(100), listOf(closest, justShort, page(ORANGE, 1)))).isEqualTo(RED)
  }

  @Test
  fun `a clear distance advantage wins at forty pages but not forty one`() {
    val bookmarks = listOf(page(TEAL, 60), page(RED, 10, 10))
    assertThat(selector.select(Page(100), bookmarks)).isEqualTo(TEAL)
    assertThat(selector.select(Page(101), bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `runner up outside the window still prevents an ambiguous selection`() {
    val bookmarks = listOf(page(TEAL, 75), page(RED, 74, 10))
    assertThat(selector.select(Page(100), bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `ayah bookmarks also participate in proximity selection`() {
    val bookmarks = listOf(ayah(TEAL, destination), page(RED, destinationPage - 3, 10))
    assertThat(selector.select(Page(destinationPage + 25), bookmarks)).isEqualTo(TEAL)
  }

  @Test
  fun `previous placed preference beats overall recency when proximity is ambiguous`() {
    val bookmarks = listOf(page(TEAL, 90), page(RED, 89, 10))
    assertThat(selector.select(Page(100), bookmarks, previousType = TEAL)).isEqualTo(TEAL)
  }

  @Test
  fun `cleared preference and bookmarks ahead fall back to latest placed`() {
    val bookmarks = listOf(page(TEAL, 200), page(RED, 201, 10), EmptyReadingBookmark(ORANGE, time(20)))
    assertThat(selector.select(Page(100), bookmarks, previousType = ORANGE)).isEqualTo(RED)
    assertThat(selector.select(null, bookmarks)).isEqualTo(RED)
  }

  @Test
  fun `no placed bookmarks falls back to the first one in use, or else orange`() {
    val bookmarks = listOf(EmptyReadingBookmark(TEAL, time(10)))
    assertThat(selector.select(destination, bookmarks, RED, RED)).isEqualTo(TEAL)
    assertThat(selector.select(null, emptyList())).isEqualTo(ORANGE)
  }

  @Test
  fun `ayah suggestion prefers its bookmark over a newer suggested color on another ayah`() {
    val here = ayah(RED, SuraAyah(1, 5))
    val elsewhere = ayah(TEAL, SuraAyah(1, 3), 10)

    assertThat(suggestedBookmarkFor(Ayah(SuraAyah(1, 5)), listOf(here, elsewhere), TEAL))
      .isEqualTo(here)
  }

  @Test
  fun `ayah suggestion keeps the suggested color when multiple bookmarks are here`() {
    val suggested = ayah(TEAL, destination)
    val newer = ayah(RED, destination, 10)

    assertThat(suggestedBookmarkFor(Ayah(destination), listOf(newer, suggested), TEAL))
      .isEqualTo(suggested)
  }

  @Test
  fun `ayah suggestion uses the newest bookmark here when the suggested color is elsewhere`() {
    val older = ayah(TEAL, destination)
    val newer = ayah(RED, destination, 10)
    val elsewhere = ayah(ORANGE, SuraAyah(2, 256), 20)

    assertThat(suggestedBookmarkFor(Ayah(destination), listOf(newer, older, elsewhere), ORANGE))
      .isEqualTo(newer)
  }

  @Test
  fun `ayah suggestion falls back to the suggested color when no bookmark is here`() {
    val suggested = ayah(TEAL, SuraAyah(1, 5))
    val newer = ayah(RED, SuraAyah(2, 3), 10)

    assertThat(suggestedBookmarkFor(Ayah(SuraAyah(2, 5)), listOf(suggested, newer), TEAL))
      .isEqualTo(suggested)
  }

  @Test
  fun `ayah suggestion does not treat page bookmarks as exact ayah matches`() {
    val samePage = page(RED, destinationPage, 10)
    val suggested = page(TEAL, 1)

    assertThat(suggestedBookmarkFor(Ayah(destination), listOf(samePage, suggested), TEAL))
      .isEqualTo(suggested)
  }

  @Test
  fun `ayah suggestion preserves an empty suggested slot and its name`() {
    val empty = EmptyReadingBookmark(TEAL, time(10), name = "Daily reading")

    assertThat(suggestedBookmarkFor(Ayah(destination), listOf(empty), TEAL)).isEqualTo(empty)
    assertThat(suggestedBookmarkFor(Ayah(destination), emptyList(), ORANGE))
      .isEqualTo(EmptyReadingBookmark(ORANGE, Instant.DISTANT_PAST))
  }

  @Test
  fun `page suggestion prefers a bookmark on the page over the suggested color elsewhere`() {
    val here = page(ORANGE, 50)
    val elsewhere = page(TEAL, 42, 10)

    assertThat(suggestedBookmarkFor(ReadingBookmarkTarget.Page(50), listOf(elsewhere, here), TEAL))
      .isEqualTo(here)
    assertThat(suggestedBookmarkFor(ReadingBookmarkTarget.Page(51), listOf(elsewhere, here), TEAL))
      .isEqualTo(elsewhere)
  }

  @Test
  fun `page suggestion counts either page on screen`() {
    val here = page(RED, 4)
    val elsewhere = page(TEAL, 42, 10)

    assertThat(suggestedBookmarkFor(ReadingBookmarkTarget.Page(3, 4), listOf(elsewhere, here), TEAL))
      .isEqualTo(here)
  }

  @Test
  fun `page suggestion does not treat an ayah bookmark on the page as a page bookmark`() {
    val samePage = ayah(RED, destination, 10)
    val suggested = page(TEAL, 1)

    assertThat(
      suggestedBookmarkFor(ReadingBookmarkTarget.Page(destinationPage), listOf(samePage, suggested), TEAL)
    ).isEqualTo(suggested)
  }

  private fun page(slot: ReadingBookmarkType, page: Int, timestamp: Long = 1) =
    PageReadingBookmark(slot, page, time(timestamp))

  private fun ayah(slot: ReadingBookmarkType, ayah: SuraAyah, timestamp: Long = 1) =
    AyahReadingBookmark(slot, ayah.sura, ayah.ayah, time(timestamp))

  private fun time(seconds: Long) = Instant.fromEpochSeconds(seconds)
}
