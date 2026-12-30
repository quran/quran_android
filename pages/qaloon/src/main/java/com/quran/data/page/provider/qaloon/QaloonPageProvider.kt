package com.quran.data.page.provider.qaloon

import com.quran.data.source.DisplaySize
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.labs.androidquran.pages.qaloon.R
import com.quran.labs.androidquran.pages.qaloon.qaris

internal class QaloonPageProvider : PageProvider {
  companion object {
    private val baseUrl = "https://files.quran.app/"
    private val qaloonBaseUrl = "$baseUrl/qaloon"
    private val qaloonKingFahdBaseUrl = "$qaloonBaseUrl/kingfahd"
    private val dataSource by lazy { QaloonDataSource() }
  }

  override fun getDataSource() = dataSource

  override fun getPageSizeCalculator(displaySize: DisplaySize): PageSizeCalculator =
    QaloonPageSizeCalculator()

  override fun getImageVersion() = 1

  // pages 1..604, which mobile-sync never maps to another mushaf
  override fun mushafType() = MushafType.QALOUN

  override fun getImagesBaseUrl() = "$qaloonKingFahdBaseUrl/"

  override fun getImagesZipBaseUrl() = "$qaloonKingFahdBaseUrl/zips/"

  override fun getPatchBaseUrl() = "$qaloonKingFahdBaseUrl/patches/v"

  override fun getAyahInfoBaseUrl() = "$qaloonKingFahdBaseUrl/databases/ayahinfo/"

  override fun getDatabasesBaseUrl() = "$baseUrl/databases/"

  override fun getAudioDatabasesBaseUrl() = "$qaloonBaseUrl/databases/audio/"

  override fun getAudioDirectoryName() = "qaloon/audio"

  override fun getDatabaseDirectoryName() = "databases"

  override fun getAyahInfoDirectoryName() = "qaloon/kingfahd/" + getDatabaseDirectoryName()

  override fun getImagesDirectoryName() = "qaloon/kingfahd"

  override fun getPreviewTitle() = R.string.qaloon_title

  override fun getPreviewDescription() = R.string.qaloon_description

  override fun getDefaultQariId(): Int = 2

  override fun getQaris() = qaris()
}
