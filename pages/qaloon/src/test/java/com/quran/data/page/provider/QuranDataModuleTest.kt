package com.quran.data.page.provider

import com.google.common.truth.Truth.assertThat
import com.quran.data.source.MushafType
import org.junit.Test

class QuranDataModuleTest {

  @Test
  fun `qaloon names the mushaf whose page numbers it uses`() {
    assertThat(QuranDataModule.provideQaloonPageSet().mushafType()).isEqualTo(MushafType.QALOUN)
  }

  @Test
  fun `catalog includes the default reciter`() {
    val provider = QuranDataModule.provideQaloonPageSet()
    assertThat(provider.getQaris().map { it.id }).contains(provider.getDefaultQariId())
  }
}
