package com.quran.labs.feature.autoquran.common

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaConstants
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class DownloadedAudioTest {
  @get:Rule val temporaryFolder = TemporaryFolder()
  private lateinit var fixture: AutoQuranTestFixture
  private val builder get() = fixture.builder

  @Before
  fun setUp() {
    fixture = AutoQuranTestFixture(RuntimeEnvironment.getApplication()).apply {
      audioDirectory = temporaryFolder.newFolder("audio")
    }
  }

  @Test
  fun `downloaded recordings use the same local file and badge across Auto entry points`() = runTest {
    val file = download("002.mp3")
    fixture.recentQariManager.recordQari(3, 2)

    val items = listOf(
      builder.child("sura_2_3"),
      builder.children("quran_3")[1],
      builder.children(BrowsableSurahBuilder.RECENT_ID).single(),
      builder.search("baqarah by cut").single(),
      builder.resolveForPlayback(searchRequest("baqarah by cut")),
      builder.resolveForPlayback(MediaItem.Builder().setMediaId("sura_2_3").build()),
      builder.expandMediaItem("sura_2_3")[1],
    )
    for (item in items) {
      assertLocal(requireNotNull(item), file, MimeTypes.AUDIO_MPEG)
    }
    assertStreaming(requireNotNull(builder.child("sura_2_1")), "https://example.com/1/002.mp3")
    assertStreaming(builder.children("quran_3")[0], "https://example.com/3/001.mp3")
  }

  @Test
  fun `existing MP3 is used even when streaming prefers Opus`() = runTest {
    enableOpus()
    val file = download("002.mp3")

    assertLocal(requireNotNull(builder.child("sura_2_3")), file, MimeTypes.AUDIO_MPEG)
    assertStreaming(
      requireNotNull(builder.child("sura_1_3")), "https://example.com/opus/001.opus", MimeTypes.AUDIO_OPUS
    )
  }

  @Test
  fun `Opus is preferred when both supported formats are downloaded`() = runTest {
    enableOpus()
    download("002.mp3")
    val opus = download("002.opus")

    assertLocal(requireNotNull(builder.child("sura_2_3")), opus, MimeTypes.AUDIO_OPUS)

    fixture.supportsOpus = false
    assertLocal(requireNotNull(builder.child("sura_2_3")), download("002.mp3"), MimeTypes.AUDIO_MPEG)
  }

  @Test
  fun `unsupported Opus downloads fall back to streaming MP3 without a downloaded badge`() = runTest {
    enableOpus()
    fixture.supportsOpus = false
    download("002.opus")

    assertStreaming(requireNotNull(builder.child("sura_2_3")), "https://example.com/3/002.mp3")
  }

  @Test
  fun `partial downloads empty files and directories are not playable downloads`() = runTest {
    enableOpus()
    download("002.opus.part")
    download("002.mp3.part")
    download("002.opus").writeBytes(byteArrayOf())
    val mp3 = File(requireNotNull(fixture.audioDirectory), "qari_3/002.mp3")
    assertThat(mp3.mkdir()).isTrue()

    assertStreaming(
      requireNotNull(builder.child("sura_2_3")), "https://example.com/opus/002.opus", MimeTypes.AUDIO_OPUS
    )
  }

  @Test
  fun `playback rechecks downloads instead of trusting the browsed URI or badge`() = runTest {
    val file = download("002.mp3")
    val downloadedItem = requireNotNull(builder.child("sura_2_3"))
    assertThat(file.delete()).isTrue()

    val streamingItem = requireNotNull(builder.resolveForPlayback(downloadedItem))
    assertStreaming(streamingItem, "https://example.com/3/002.mp3")

    val restoredFile = download("002.mp3")
    assertLocal(requireNotNull(builder.resolveForPlayback(streamingItem)), restoredFile, MimeTypes.AUDIO_MPEG)
  }

  @Test
  fun `remote fallback bypasses a downloaded file`() = runTest {
    download("002.mp3")

    val remote = requireNotNull(builder.resolveRemoteForPlayback("sura_2_3"))

    assertStreaming(remote, "https://example.com/3/002.mp3")
  }

  @Test
  fun `download directory changes and unavailable storage are respected`() = runTest {
    download("002.mp3")
    fixture.audioDirectory = temporaryFolder.newFolder("moved audio")
    val movedFile = download("002.mp3")
    assertLocal(requireNotNull(builder.child("sura_2_3")), movedFile, MimeTypes.AUDIO_MPEG)

    fixture.audioDirectory = null
    assertStreaming(requireNotNull(builder.child("sura_2_3")), "https://example.com/3/002.mp3")
  }

  @Test
  fun `search counts do not check files and pages check only their recordings`() = runTest {
    download("002.mp3")
    assertThat(builder.searchCount("baqarah")).isEqualTo(3)
    assertThat(fixture.audioDirectoryRequests).isEqualTo(0)

    val lastPage = builder.search("baqarah", page = 1, pageSize = 2)
    assertThat(lastPage.map { it.mediaId }).containsExactly("sura_2_3")
    assertThat(lastPage.single().mediaMetadata.extras?.getLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS))
      .isEqualTo(MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
    assertThat(fixture.audioDirectoryRequests).isEqualTo(1)
    assertThat(builder.search("baqarah", page = 2, pageSize = 2)).isEmpty()
    assertThat(fixture.audioDirectoryRequests).isEqualTo(1)
  }

  private fun enableOpus() {
    fixture.qaris = fixture.qaris.map {
      if (it.id == 3) it.copy(opusUrl = "https://example.com/opus/") else it
    }
  }

  private fun download(name: String): File =
    File(requireNotNull(fixture.audioDirectory), "qari_3/$name").apply {
      parentFile?.mkdirs()
      writeText("audio content")
    }

  private fun assertLocal(item: MediaItem, file: File, mimeType: String) {
    assertThat(item.localConfiguration?.uri).isEqualTo(Uri.fromFile(file))
    assertThat(item.localConfiguration?.mimeType).isEqualTo(mimeType)
    assertThat(item.mediaMetadata.extras?.getLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS))
      .isEqualTo(MediaConstants.EXTRAS_VALUE_STATUS_DOWNLOADED)
  }

  private fun assertStreaming(item: MediaItem, url: String, mimeType: String = MimeTypes.AUDIO_MPEG) {
    assertThat(item.localConfiguration?.uri.toString()).isEqualTo(url)
    assertThat(item.localConfiguration?.mimeType).isEqualTo(mimeType)
    assertThat(item.mediaMetadata.extras?.getLong(MediaConstants.EXTRAS_KEY_DOWNLOAD_STATUS))
      .isEqualTo(MediaConstants.EXTRAS_VALUE_STATUS_NOT_DOWNLOADED)
  }
}
