package com.quran.labs.androidquran.service.util

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File

/**
 * The on-disk cache of streamed audio. This is shared, since what [AudioPrefetcher] writes is only
 * useful if playback reads it back using the same cache and the same keys.
 */
@OptIn(UnstableApi::class)
@SingleIn(AppScope::class)
@Inject
class AudioStreamCache(
  @ApplicationContext private val appContext: Context,
  private val quranSettings: QuranSettings
) {
  // only one SimpleCache can exist per directory
  private val cache by lazy {
    SimpleCache(
      File(appContext.cacheDir, STREAM_CACHE_DIR),
      LeastRecentlyUsedCacheEvictor(STREAM_CACHE_SIZE_BYTES),
      StandaloneDatabaseProvider(appContext)
    )
  }

  fun dataSourceFactory(): CacheDataSource.Factory {
    return CacheDataSource.Factory()
      .setCache(cache)
      .setCacheKeyFactory(cacheKeyFactory())
      .setUpstreamDataSourceFactory(
        DefaultDataSource.Factory(appContext, DefaultHttpDataSource.Factory())
      )
      .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
  }

  private fun cacheKeyFactory(): CacheKeyFactory {
    return CacheKeyFactory { dataSpec ->
      val baseKey = dataSpec.key ?: dataSpec.uri.toString()
      "$baseKey|audio_revision=${quranSettings.currentAudioRevision}"
    }
  }

  companion object {
    private const val STREAM_CACHE_DIR = "audio_stream_cache"
    private const val STREAM_CACHE_SIZE_BYTES = 128L * 1024L * 1024L
  }
}
