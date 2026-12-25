package com.quran.labs.androidquran.service.util

import android.content.Context
import android.net.ConnectivityManager
import androidx.annotation.OptIn
import androidx.core.content.getSystemService
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceUtil
import androidx.media3.datasource.DataSpec
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.util.QuranSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class AudioStreamPrefetcherTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val server = MockWebServer()
  private lateinit var cache: AudioStreamCache
  private lateinit var prefetcher: AudioStreamPrefetcher

  private lateinit var url: String
  private var sendLength = true

  @Before
  fun setup() {
    QuranSettings.setInstance(null)
    cache = AudioStreamCache(context, QuranSettings.getInstance(context))
    prefetcher = AudioStreamPrefetcher(context, cache)
    server.dispatcher = object : Dispatcher() {
      override fun dispatch(request: RecordedRequest): MockResponse = respond(request)
    }
    server.start()
    url = server.url("/002.mp3").toString()
  }

  @After
  fun tearDown() {
    server.shutdown()
    QuranSettings.setInstance(null)
  }

  @Test
  fun `start of the ayah can be read without the network after a prefetch`() {
    prefetch()

    // ExoPlayer buffers a second of audio before it starts playing
    val length = 1_000 / FRAME_MS * FRAME_BYTES
    assertThat(readFromCache(OFFSET, length))
      .isEqualTo(mp3.copyOfRange(OFFSET, OFFSET + length))
  }

  @Test
  fun `header can be read without the network after a prefetch`() {
    prefetch()

    assertThat(readFromCache(0, 4_096)).isEqualTo(mp3.copyOfRange(0, 4_096))
  }

  @Test
  fun `playback can seek in the file after a prefetch`() {
    prefetch()

    // ExoPlayer opens files without a length, and can only seek if it gets one back
    val dataSource = cache.dataSourceFactory().createDataSource()
    val length = dataSource.open(DataSpec.Builder().setUri(url).build())
    dataSource.close()
    assertThat(length).isEqualTo(mp3.size)
  }

  @Test
  fun `prefetches when playback already cached part of the header`() {
    val dataSource = cache.dataSourceFactory().createDataSource()
    dataSource.open(DataSpec.Builder().setUri(url).build())
    DataSourceUtil.readExactly(dataSource, 1_000)
    dataSource.close()

    prefetch()

    assertThat(isCached(OFFSET)).isTrue()
    assertThat(readFromCache(0, 4_096)).isEqualTo(mp3.copyOfRange(0, 4_096))
  }

  @Test
  fun `second request asks for only a few seconds of audio`() {
    prefetch()

    val ranges = (1..server.requestCount).mapNotNull { server.takeRequest().getHeader("Range") }
    val range = ranges.single { it.startsWith("bytes=$OFFSET-") }
    val end = range.substringAfter('-').toLong()
    assertThat(end - OFFSET).isLessThan(100 * 1024)
  }

  @Test
  fun `repeating a prefetch does not request the audio again`() {
    prefetch()
    prefetch()

    val ranges = (1..server.requestCount).mapNotNull { server.takeRequest().getHeader("Range") }
    assertThat(ranges.count { it.startsWith("bytes=$OFFSET-") }).isEqualTo(1)
  }

  @Test
  fun `does not download the file when its length is unknown`() {
    sendLength = false
    prefetch()

    assertThat(server.requestCount).isEqualTo(1)
    assertThat(isCached(OFFSET)).isFalse()
  }

  @Test
  fun `does not use the network when data saver is on`() {
    val connectivityManager = context.getSystemService<ConnectivityManager>()!!
    shadowOf(connectivityManager)
      .setRestrictBackgroundStatus(ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED)
    prefetch()

    assertThat(server.requestCount).isEqualTo(0)
  }

  @Test
  fun `ignores network errors`() {
    server.shutdown()

    prefetch()
  }

  // DownloadHelper replies on the main looper from its own threads, so keep that looper running
  private fun prefetch() {
    val job = CoroutineScope(Dispatchers.Main).async { prefetcher.prefetch(url, POSITION_MS) }
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30)
    while (!job.isCompleted && System.nanoTime() < deadline) {
      ShadowLooper.idleMainLooper(10, TimeUnit.MILLISECONDS)
    }
    assertThat(job.isCompleted).isTrue()
    assertThat(job.getCompletionExceptionOrNull()).isNull()
  }

  private fun readFromCache(position: Int, length: Int): ByteArray {
    val dataSource = cache.dataSourceFactory()
      .setUpstreamDataSourceFactory(null)
      .createDataSource()
    return try {
      dataSource.open(
        DataSpec.Builder()
          .setUri(url)
          .setPosition(position.toLong())
          .setLength(length.toLong())
          .build()
      )
      DataSourceUtil.readExactly(dataSource, length)
    } finally {
      dataSource.close()
    }
  }

  private fun isCached(position: Int): Boolean {
    return try {
      readFromCache(position, 1)
      true
    } catch (_: IOException) {
      false
    }
  }

  private fun respond(request: RecordedRequest): MockResponse {
    val (start, end) = request.getHeader("Range").orEmpty()
      .removePrefix("bytes=")
      .split('-')
      .let { (it.first().toIntOrNull() ?: 0) to (it.last().toIntOrNull() ?: (mp3.size - 1)) }
    val body = Buffer().write(mp3, start, end - start + 1)
    return if (!sendLength) {
      MockResponse().setChunkedBody(body, 8_192)
    } else if (request.getHeader("Range") == null) {
      MockResponse().setBody(body)
    } else {
      MockResponse().setResponseCode(206)
        .setHeader("Content-Range", "bytes $start-$end/${mp3.size}")
        .setBody(body)
    }
  }

  companion object {
    // 128kbps at 48kHz, so that every frame has the same whole size
    private const val FRAME_BYTES = 384
    private const val FRAME_MS = 24
    private const val POSITION_MS = 120_000L
    private const val OFFSET = 120_000 / FRAME_MS * FRAME_BYTES

    private val mp3 = ByteArray(300_000 / FRAME_MS * FRAME_BYTES) { index ->
      when (index % FRAME_BYTES) {
        0 -> 0xFF
        1 -> 0xFB
        2 -> 0x94
        // tell frames apart
        4 -> index / FRAME_BYTES
        5 -> (index / FRAME_BYTES) shr 8
        else -> 0
      }.toByte()
    }
  }
}
