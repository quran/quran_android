package com.quran.mobile.feature.qarilist.fakes

import com.quran.data.model.audio.Qari
import com.quran.data.source.DisplaySize
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.data.source.QuranDataSource

class FakePageProvider(private val qaris: List<Qari>) : PageProvider {
  override fun getQaris(): List<Qari> = qaris
  override fun getDefaultQariId(): Int = qaris.first().id

  override fun getDataSource(): QuranDataSource = throw NotImplementedError()
  override fun getPageSizeCalculator(displaySize: DisplaySize): PageSizeCalculator =
    throw NotImplementedError()
  override fun getImageVersion(): Int = throw NotImplementedError()
  override fun mushafType(): MushafType = throw NotImplementedError()
  override fun getImagesBaseUrl(): String = throw NotImplementedError()
  override fun getImagesZipBaseUrl(): String = throw NotImplementedError()
  override fun getPatchBaseUrl(): String = throw NotImplementedError()
  override fun getAyahInfoBaseUrl(): String = throw NotImplementedError()
  override fun getDatabasesBaseUrl(): String = throw NotImplementedError()
  override fun getAudioDatabasesBaseUrl(): String = throw NotImplementedError()
  override fun getAudioDirectoryName(): String = throw NotImplementedError()
  override fun getDatabaseDirectoryName(): String = throw NotImplementedError()
  override fun getAyahInfoDirectoryName(): String = throw NotImplementedError()
  override fun getImagesDirectoryName(): String = throw NotImplementedError()
  override fun getPreviewTitle(): Int = throw NotImplementedError()
  override fun getPreviewDescription(): Int = throw NotImplementedError()
}
