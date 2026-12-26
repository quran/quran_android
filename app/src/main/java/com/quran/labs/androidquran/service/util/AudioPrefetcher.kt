package com.quran.labs.androidquran.service.util

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpUtil
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DownloadHelper
import androidx.media3.exoplayer.offline.DownloadRequest
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.suspendCancellableCoroutine
import timber.log.Timber
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

interface AudioPrefetcher {
  /**
   * Caches what is needed to start streaming [url] from [positionMs] without waiting on the network.
   */
  suspend fun prefetch(url: String, positionMs: Long)
}

/**
 * Prefetches into [AudioStreamCache], which playback reads from.
 *
 * To start in the middle of a file, ExoPlayer opens it from the top to read the header, then drops
 * that connection and opens another one at the offset for the position. This caches both pieces, so
 * that playback only has to go to the network for what comes after them.
 */
@OptIn(UnstableApi::class)
@ContributesBinding(AppScope::class)
@Inject
class AudioStreamPrefetcher(
  @ApplicationContext private val appContext: Context,
  private val audioStreamCache: AudioStreamCache
) : AudioPrefetcher {

  override suspend fun prefetch(url: String, positionMs: Long) {
    if (isDataSaverOn()) {
      return
    }

    try {
      val hasHeader = runInterruptible(Dispatchers.IO) { cacheHeader(url) }
      // without a range, this would download the entire sura
      val range = (if (hasHeader) byteRange(url, positionMs) else null) ?: return
      val dataSpec = DataSpec.Builder()
        .setUri(url)
        .setPosition(range.offset)
        .setLength(range.length)
        .build()
      val dataSource = audioStreamCache.dataSourceFactory().createDataSourceForDownloading()
      runInterruptible(Dispatchers.IO) { CacheWriter(dataSource, dataSpec, null, null).cache() }
    } catch (exception: IOException) {
      // playback will make its own requests and report any errors
      Timber.d(exception, "unable to prefetch audio")
    }
  }

  /**
   * Caches the start of the file along with the length of the file, which is needed to seek in it.
   *
   * This asks for a range instead of closing the connection part way through the file, since the
   * server would keep sending until it hears about it, and the connection could not be reused.
   */
  private fun cacheHeader(url: String): Boolean {
    val dataSource = audioStreamCache.dataSourceFactory().createDataSourceForDownloading()
    val dataSpec = DataSpec.Builder().setUri(url).setLength(HEADER_BYTES).build()
    val key = dataSource.cacheKeyFactory.buildCacheKey(dataSpec)

    val cachedLength = ContentMetadata.getContentLength(dataSource.cache.getContentMetadata(key))
    if (cachedLength != LENGTH_UNSET) {
      // this only requests what is missing, which is nothing after the first time
      val header = dataSpec.subrange(0, minOf(HEADER_BYTES, cachedLength))
      CacheWriter(dataSource, header, null, null).cache()
      return true
    }

    try {
      dataSource.open(dataSpec)
      val contentRange = dataSource.responseHeaders["Content-Range"]?.firstOrNull()
      val length = HttpUtil.getDocumentSize(contentRange)
      if (length == LENGTH_UNSET) {
        return false
      }
      // set this before caching any audio, because playback can't seek in cached audio without it
      dataSource.cache.applyContentMetadataMutations(
        key, ContentMetadataMutations.setContentLength(ContentMetadataMutations(), length)
      )
      DataSourceUtil.readToEnd(dataSource)
      return true
    } finally {
      dataSource.close()
    }
  }

  private suspend fun byteRange(url: String, positionMs: Long): DownloadRequest.ByteRange? {
    val helper = DownloadHelper.Factory()
      .setDataSourceFactory(audioStreamCache.dataSourceFactory())
      .create(MediaItem.fromUri(url.toUri()))
    return try {
      suspendCancellableCoroutine { continuation ->
        helper.prepare(object : DownloadHelper.Callback {
          override fun onPrepared(helper: DownloadHelper, tracksInfoAvailable: Boolean) {
            val request = helper.getDownloadRequest(null, positionMs, PREFETCH_DURATION_MS)
            continuation.resume(request.byteRange)
          }

          override fun onPrepareError(helper: DownloadHelper, e: IOException) {
            continuation.resumeWithException(e)
          }
        })
      }
    } finally {
      helper.release()
    }
  }

  private fun isDataSaverOn(): Boolean {
    val connectivityManager = appContext.getSystemService<ConnectivityManager>() ?: return false
    return connectivityManager.isActiveNetworkMetered &&
        connectivityManager.restrictBackgroundStatus ==
        ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED
  }

  companion object {
    private const val LENGTH_UNSET = C.LENGTH_UNSET.toLong()

    // covers the metadata and the first few frames, which is what ExoPlayer reads to get ready
    private const val HEADER_BYTES = 64L * 1024L

    // enough to cover connecting for the audio that comes after it
    private const val PREFETCH_DURATION_MS = 4_000L
  }
}
