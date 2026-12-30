package com.quran.data.page.provider

import com.google.common.truth.Truth.assertThat
import com.quran.data.source.MushafType
import org.junit.Test

class QuranDataModuleTest {

  @Test
  fun `warsh names the mushaf whose page numbers it uses`() {
    assertThat(QuranDataModule.provideWarshPageSet().mushafType()).isEqualTo(MushafType.WARSH)
  }

  @Test
  fun `catalog includes the default reciter and the gapless Dosary used by upgrades`() {
    val provider = QuranDataModule.provideWarshPageSet()
    val qaris = provider.getQaris()
    assertThat(qaris.map { it.id }).contains(provider.getDefaultQariId())
    assertThat(qaris.single { it.id == 4 }.isGapless).isTrue()
  }
}
