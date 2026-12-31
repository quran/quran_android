package com.quran.data.page.provider.shemerly

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import org.junit.Test

class ShemerlyDataSourceTest {
  private val quranInfo = QuranInfo(ShemerlyDataSource())

  /** Checked against the page images. Pages 305 and 510 open partway through their first ayah. */
  @Test
  fun `ayahs around a page break are on the page that shows them`() {
    val pages = listOf(
      SuraAyah(25, 72) to 304,
      SuraAyah(25, 73) to 305,
      SuraAyah(50, 33) to 437,
      SuraAyah(50, 34) to 438,
      SuraAyah(89, 23) to 509,
      SuraAyah(89, 24) to 510
    )

    assertThat(pages.map { (ayah, _) -> ayah to quranInfo.getPageFromSuraAyah(ayah.sura, ayah.ayah) })
      .isEqualTo(pages)
  }
}
