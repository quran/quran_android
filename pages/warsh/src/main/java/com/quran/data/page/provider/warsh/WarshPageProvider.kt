package com.quran.data.page.provider.warsh

import com.quran.data.source.DisplaySize
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.pages.common.warsh.WarshPageSizeCalculator
import com.quran.labs.androidquran.pages.data.warsh.WarshDataSource
import com.quran.labs.androidquran.pages.warsh.R
import com.quran.labs.androidquran.pages.warsh.qaris

internal class WarshPageProvider : PageProvider {
  companion object {
    private const val baseUrl = "https://android.quran.com/data"
    private const val warshBaseUrl = "$baseUrl/warsh"
    private const val warshTajweedUrl = "$warshBaseUrl/tajweed"
    private val dataSource by lazy { WarshDataSource() }
  }

  override fun getDataSource() = dataSource

  override fun getPageSizeCalculator(displaySize: DisplaySize) = WarshPageSizeCalculator()

  override fun getImageVersion() = 4

  // pages 1..604, which mobile-sync never maps to another mushaf
  override fun mushafType() = MushafType.WARSH

  override fun getImagesBaseUrl() = "$warshTajweedUrl/"

  override fun getImagesZipBaseUrl() = "$warshTajweedUrl/zips/"

  override fun getPatchBaseUrl() = "$warshTajweedUrl/patches/v"

  override fun getAyahInfoBaseUrl() = "$warshTajweedUrl/databases/ayahinfo/"

  override fun getDatabasesBaseUrl() = "$baseUrl/databases/"

  override fun getAudioDatabasesBaseUrl() = "$warshBaseUrl/databases/audio/"

  override fun getAudioDirectoryName() = "warsh/audio"

  override fun getDatabaseDirectoryName() = "databases"

  override fun getAyahInfoDirectoryName() = "warsh/tajweed/" + getDatabaseDirectoryName()

  override fun getImagesDirectoryName() = "warsh/tajweed"

  override fun getPreviewTitle() = R.string.warsh_title

  override fun getPreviewDescription() = R.string.warsh_description

  override fun getDefaultQariId(): Int = 1

  override fun getQaris() = qaris()
}
