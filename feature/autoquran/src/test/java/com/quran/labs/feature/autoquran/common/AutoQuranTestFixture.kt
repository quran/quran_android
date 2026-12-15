package com.quran.labs.feature.autoquran.common

import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import androidx.media3.common.MediaItem
import com.quran.data.model.audio.Qari
import com.quran.data.source.DisplaySize
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.data.source.QuranDataSource
import com.quran.labs.androidquran.common.audio.repository.CurrentQariManager
import com.quran.labs.androidquran.common.audio.util.AudioDecoderCapabilities
import com.quran.labs.androidquran.common.audio.util.QariUtil
import com.quran.labs.androidquran.common.audio.util.QuranAudioExtensionDecider
import java.io.File

internal class AutoQuranTestFixture(context: Context) {
  var onGetQaris: () -> Unit = {}
  var artworkUriRequests = 0
    private set
  var defaultQariId = 1
  var audioDirectory: File? = null
  var audioDirectoryRequests = 0
    private set
  var supportsOpus = true
  var qaris = listOf(
    android.R.string.copy,
    android.R.string.paste,
    android.R.string.cut,
    android.R.string.copy,
  ).mapIndexed { index, nameResource ->
    val id = index + 1
    Qari(
      id = id,
      nameResource = nameResource,
      url = "https://example.com/$id/",
      path = "qari_$id",
      hasGaplessAlternative = false,
      db = if (id == 4) null else "gapless.sqlite",
    )
  }

  private val pageProvider = object : PageProvider {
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
    override fun getQaris(): List<Qari> {
      onGetQaris()
      return qaris
    }
    override fun getDefaultQariId(): Int = defaultQariId
  }

  val recentQariManager = RecentQariManager(context)
  val currentQariManager = CurrentQariManager(context, QariUtil(pageProvider))
  private val audioExtensionDecider = QuranAudioExtensionDecider(object : AudioDecoderCapabilities {
    override fun isOpusSupported(): Boolean = supportsOpus
  })
  val builder = BrowsableSurahBuilder(
    appContext = context,
    pageProvider = pageProvider,
    audioExtensionDecider = audioExtensionDecider,
    downloadedAudioProvider = DownloadedAudioProvider(
      audioDirectory = {
        audioDirectoryRequests++
        audioDirectory?.absolutePath
      },
      audioExtensionDecider = audioExtensionDecider,
    ),
    qariArtworkProvider = QariArtworkProvider(object : ContextWrapper(context) {
      // Both folder and sura item builders request one artwork URI, which reads its authority.
      override fun getPackageName(): String {
        artworkUriRequests++
        return super.getPackageName()
      }
    }),
    recentQariManager = recentQariManager,
    currentQariManager = currentQariManager,
  )
}

internal fun searchRequest(query: String, extras: Bundle? = null): MediaItem = MediaItem.Builder()
  .setRequestMetadata(MediaItem.RequestMetadata.Builder().setSearchQuery(query).setExtras(extras).build())
  .build()
