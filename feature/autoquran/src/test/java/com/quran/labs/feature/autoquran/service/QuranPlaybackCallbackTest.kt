package com.quran.labs.feature.autoquran.service

import android.os.Bundle
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import com.google.common.truth.Truth.assertThat
import com.quran.labs.feature.autoquran.common.AutoQuranTestFixture
import com.quran.labs.feature.autoquran.common.searchRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class QuranPlaybackCallbackTest {
  private lateinit var fixture: AutoQuranTestFixture
  private lateinit var scope: CoroutineScope
  private lateinit var callback: QuranPlaybackCallback
  private lateinit var player: ExoPlayer
  private lateinit var session: MediaSession
  private lateinit var controller: MediaSession.ControllerInfo

  @Before
  fun setUp() {
    val context = RuntimeEnvironment.getApplication()
    fixture = AutoQuranTestFixture(context)
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    callback = QuranPlaybackCallback(fixture.builder, scope)
    player = ExoPlayer.Builder(context).build()
    session = MediaSession.Builder(context, player).setCallback(callback).build()
    controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
      context.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true
    )
  }

  @After
  fun tearDown() {
    scope.cancel()
    session.release()
    player.release()
  }

  @Test
  fun `setting a voice sura request expands the queue at the resolved sura`() {
    fixture.currentQariManager.setCurrentQari(2)

    val result = setItems(listOf(searchRequest("baqarah")))

    assertThat(result.mediaItems).hasSize(114)
    assertThat(result.startIndex).isEqualTo(1)
    assertThat(result.mediaItems[result.startIndex].mediaId).isEqualTo("sura_2_2")
    assertThat(result.mediaItems[result.startIndex].localConfiguration?.uri.toString())
      .isEqualTo("https://example.com/2/002.mp3")
    assertThat(result.mediaItems.last().mediaId).isEqualTo("sura_114_2")
  }

  @Test
  fun `setting a voice reciter request starts at their last played sura`() {
    fixture.recentQariManager.recordQari(3, 36)

    val result = setItems(listOf(searchRequest("cut")))

    assertThat(result.mediaItems).hasSize(114)
    assertThat(result.startIndex).isEqualTo(35)
    assertThat(result.mediaItems[result.startIndex].mediaId).isEqualTo("sura_36_3")
  }

  @Test
  fun `combined text and legacy voice requests expand the requested reciters queue`() {
    val legacyRequest = searchRequest("unparsed voice phrase", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Qaf")
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })
    for (request in listOf(searchRequest("Qaf by cut"), legacyRequest)) {
      val result = setItems(listOf(request))

      assertThat(result.mediaItems).hasSize(114)
      assertThat(result.startIndex).isEqualTo(49)
      assertThat(result.mediaItems[result.startIndex].mediaId).isEqualTo("sura_50_3")
      assertThat(result.mediaItems.last().mediaId).isEqualTo("sura_114_3")
    }
  }

  @Test
  fun `partial metadata expands the queue at the sura and reciter specified by the query`() {
    fixture.currentQariManager.setCurrentQari(2)
    fixture.recentQariManager.recordQari(3, 36)
    val artistRequest = searchRequest("baqarah", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_ARTIST, "cut")
    })
    val titleRequest = searchRequest("cut", Bundle().apply {
      putString(MediaStore.EXTRA_MEDIA_TITLE, "Qaf")
    })

    for ((request, sura) in listOf(artistRequest to 2, titleRequest to 50)) {
      val result = setItems(listOf(request))

      assertThat(result.mediaItems).hasSize(114)
      assertThat(result.startIndex).isEqualTo(sura - 1)
      assertThat(result.mediaItems[result.startIndex].mediaId).isEqualTo("sura_${sura}_3")
    }
  }

  @Test
  fun `adding search requests resolves individual recordings without expanding the queue`() {
    val items = callback.onAddMediaItems(
      session, controller,
      listOf(searchRequest("baqarah"), MediaItem.Builder().setMediaId("sura_18_3").build())
    ).get(5, TimeUnit.SECONDS)

    assertThat(items.map { it.mediaId }).containsExactly("sura_2_1", "sura_18_3").inOrder()
    assertThat(items.all { it.localConfiguration != null }).isTrue()
  }

  @Test
  fun `setting multiple requests preserves their order and start position`() {
    val result = setItems(
      listOf(searchRequest("baqarah"), MediaItem.Builder().setMediaId("sura_18_3").build()),
      startIndex = 1,
      startPositionMs = 1234L,
    )

    assertThat(result.mediaItems.map { it.mediaId })
      .containsExactly("sura_2_1", "sura_18_3").inOrder()
    assertThat(result.startIndex).isEqualTo(1)
    assertThat(result.startPositionMs).isEqualTo(1234L)
  }

  @Test
  fun `explicit selections preserve their requested position when expanding`() {
    val result = setItems(
      listOf(MediaItem.Builder().setMediaId("sura_18_3").build()),
      startIndex = 0,
      startPositionMs = 1234L,
    )

    assertThat(result.startIndex).isEqualTo(17)
    assertThat(result.startPositionMs).isEqualTo(1234L)
    assertThat(result.mediaItems[result.startIndex].mediaId).isEqualTo("sura_18_3")
  }

  @Test
  fun `an unset start index uses the resolved suras default position`() {
    val result = setItems(listOf(searchRequest("baqarah")), startPositionMs = 1234L)

    assertThat(result.startIndex).isEqualTo(1)
    assertThat(result.startPositionMs).isEqualTo(C.TIME_UNSET)
  }

  @Test
  fun `unmatched searches fail instead of returning an empty replacement queue`() {
    for (query in listOf("no match", "baqarah by unknown")) {
      val error = assertThrows(ExecutionException::class.java) {
        setItems(listOf(searchRequest(query)))
      }
      assertThat(error.cause).isInstanceOf(IllegalArgumentException::class.java)
    }

    assertThat(setItems(listOf(searchRequest("baqarah"))).mediaItems).hasSize(114)
  }

  @Test
  fun `unmatched requests in a list fail instead of shifting the start index`() {
    val requests = listOf(searchRequest("no match"), searchRequest("baqarah"))
    val addError = assertThrows(ExecutionException::class.java) {
      callback.onAddMediaItems(session, controller, requests).get(5, TimeUnit.SECONDS)
    }
    val setError = assertThrows(ExecutionException::class.java) {
      setItems(requests, startIndex = 1)
    }

    assertThat(addError.cause).isInstanceOf(IllegalArgumentException::class.java)
    assertThat(setError.cause).isInstanceOf(IllegalArgumentException::class.java)
  }

  private fun setItems(
    items: List<MediaItem>,
    startIndex: Int = C.INDEX_UNSET,
    startPositionMs: Long = C.TIME_UNSET,
  ): MediaSession.MediaItemsWithStartPosition = callback.onSetMediaItems(
    session, controller, items, startIndex, startPositionMs
  ).get(5, TimeUnit.SECONDS)
}
