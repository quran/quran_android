package com.quran.labs.feature.autoquran.service

import android.media.session.PlaybackState
import android.os.Bundle
import android.os.Looper
import android.provider.MediaStore
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.truth.Truth.assertThat
import com.quran.labs.feature.autoquran.R
import com.quran.labs.feature.autoquran.common.AutoQuranTestFixture
import com.quran.labs.feature.autoquran.common.BrowsableSurahBuilder
import com.quran.labs.feature.autoquran.common.searchRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Resetter
import org.robolectric.shadows.ShadowMediaSession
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
    callback = QuranPlaybackCallback(context, fixture.builder, scope)
    player = ExoPlayer.Builder(context)
      .setMediaSourceFactory(object : MediaSource.Factory by DefaultMediaSourceFactory(context) {
        override fun createMediaSource(mediaItem: MediaItem): MediaSource =
          SilenceMediaSource(300_000_000).apply { updateMediaItem(mediaItem) }
      }).build()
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
  fun `recent browse IDs round trip and resume while ordinary selections start fresh`() = runTest {
    fixture.recentQariManager.recordQari(3, 18, 90_000)
    val recent = fixture.builder.children(BrowsableSurahBuilder.RECENT_ID).single()
    assertThat(recent.mediaId).isEqualTo("recent_18_3")
    assertThat(fixture.builder.child(recent.mediaId)?.mediaId).isEqualTo(recent.mediaId)

    val resumed = setItems(listOf(recent))
    assertThat(resumed.mediaItems).hasSize(114)
    assertThat(resumed.startIndex).isEqualTo(17)
    assertThat(resumed.startPositionMs).isEqualTo(90_000)
    assertThat(resumed.mediaItems[17].mediaId).isEqualTo("sura_18_3")

    val fresh = setItems(listOf(MediaItem.Builder().setMediaId("sura_18_3").build()))
    assertThat(fresh.startPositionMs).isEqualTo(C.TIME_UNSET)
    assertThat(setItems(listOf(recent), 0, 0).startPositionMs).isEqualTo(0)
    assertThat(setItems(listOf(recent), 0, 12_000).startPositionMs).isEqualTo(12_000)
  }

  @Test
  fun `resumption skips stale entries and resolves the current download source`() {
    val audioDirectory = java.nio.file.Files.createTempDirectory("auto-resume").toFile()
    try {
      fixture.audioDirectory = audioDirectory
      val file = java.io.File(audioDirectory, "qari_3/018.mp3").apply {
        requireNotNull(parentFile).mkdirs()
        writeText("audio")
      }
      fixture.recentQariManager.recordQari(3, 18, 90_000)
      fixture.recentQariManager.recordQari(99, 18)
      fixture.recentQariManager.recordQari(4, 18)
      fixture.recentQariManager.recordQari(1, 115)

      val resumed = resume()
      assertThat(resumed.startIndex).isEqualTo(17)
      assertThat(resumed.startPositionMs).isEqualTo(90_000)
      assertThat(resumed.mediaItems[17].localConfiguration?.uri).isEqualTo(android.net.Uri.fromFile(file))
      file.delete()
      assertThat(resume().mediaItems[17].localConfiguration?.uri.toString())
        .isEqualTo("https://example.com/3/018.mp3")
    } finally {
      audioDirectory.deleteRecursively()
    }
  }

  @Test
  fun `partial downloads are streamed when the service resolves playback`() {
    val audioDirectory = java.nio.file.Files.createTempDirectory("auto-partial").toFile()
    try {
      fixture.audioDirectory = audioDirectory
      val partialFile = java.io.File(audioDirectory, "qari_3/001.mp3.part")
      requireNotNull(partialFile.parentFile).mkdirs()
      partialFile.writeText("partial")

      val result = setItems(listOf(MediaItem.Builder().setMediaId("sura_1_3").build()))

      assertThat(result.mediaItems[result.startIndex].localConfiguration?.uri.toString())
        .isEqualTo("https://example.com/3/001.mp3")
    } finally {
      audioDirectory.deleteRecursively()
    }
  }

  @Test
  fun `only actual completion advances resumption and the last sura never wraps`() {
    fixture.recentQariManager.recordQari(3, 18, 299_000)
    assertThat(resume().startPositionMs).isEqualTo(299_000)
    assertThat(resume().startIndex).isEqualTo(17)

    fixture.recentQariManager.updatePosition(3, 18, 300_000, completed = true)
    assertThat(resume().startIndex).isEqualTo(18)
    assertThat(resume().startPositionMs).isEqualTo(0)
    val replay = setItems(listOf(MediaItem.Builder().setMediaId("recent_18_3").build()))
    assertThat(replay.startIndex).isEqualTo(17)
    assertThat(replay.startPositionMs).isEqualTo(0)

    fixture.recentQariManager.recordQari(3, 114, 30_000, completed = true)
    assertThat(resume().startIndex).isEqualTo(113)
    assertThat(resume().startPositionMs).isEqualTo(0)
  }

  @Test
  fun `metadata resumption returns one item without changing playback or history`() {
    fixture.recentQariManager.recordQari(3, 18, 90_000)
    val before = fixture.recentQariManager.getRecentQaris()

    val result = resume(isForPlayback = false)

    assertThat(result.mediaItems.map { it.mediaId }).containsExactly("sura_18_3")
    assertThat(result.startIndex).isEqualTo(0)
    assertThat(result.startPositionMs).isEqualTo(90_000)
    assertThat(player.mediaItemCount).isEqualTo(0)
    assertThat(player.playWhenReady).isFalse()
    assertThat(fixture.recentQariManager.getRecentQaris()).isEqualTo(before)
  }

  @Test
  fun `resumption with no valid history fails cleanly`() {
    val error = assertThrows(ExecutionException::class.java) { resume() }
    assertThat(error.cause).isInstanceOf(UnsupportedOperationException::class.java)
    fixture.recentQariManager.recordQari(99, 18)
    val stale = assertThrows(ExecutionException::class.java) { resume() }
    assertThat(stale.cause).isInstanceOf(UnsupportedOperationException::class.java)
  }

  @Test
  fun `play on a new session restores saved playback through Media3`() {
    fixture.recentQariManager.recordQari(3, 18, 90_000)
    val controllerFuture = MediaController.Builder(RuntimeEnvironment.getApplication(), session.token).buildAsync()
    try {
      awaitMainLooper { controllerFuture.isDone }
      controllerFuture.get().play()
      awaitMainLooper { player.isPlaying }
      player.pause()

      assertThat(player.mediaItemCount).isEqualTo(114)
      assertThat(player.currentMediaItem?.mediaId).isEqualTo("sura_18_3")
      assertThat(player.currentPosition).isAtLeast(90_000)
      assertThat(player.currentPosition).isLessThan(91_000)
    } finally {
      MediaController.releaseFuture(controllerFuture)
    }
  }

  private fun resume(isForPlayback: Boolean = true): MediaSession.MediaItemsWithStartPosition =
    callback.onPlaybackResumption(session, controller, isForPlayback).get(5, TimeUnit.SECONDS)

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

  @Test
  @Config(shadows = [PlaybackStateRecordingSession::class])
  fun `legacy requests publish a transient platform error without changing playback`() {
    val context = RuntimeEnvironment.getApplication()
    val states = PlaybackStateRecordingSession.states
    val queue = listOf("sura_18_3", "sura_36_3").map {
      MediaItem.Builder().setMediaId(it).setUri("https://example.com/$it.mp3").build()
    }
    player.setMediaItems(queue, 1, 1234L)
    player.playWhenReady = true
    shadowOf(Looper.getMainLooper()).idle()
    val previousState = states.last().state

    assertThrows(ExecutionException::class.java) {
      setItems(listOf(searchRequest("baqarah by unknown")))
    }
    shadowOf(Looper.getMainLooper()).idle()

    val error = states.filter { !it.errorMessage.isNullOrEmpty() }.single()
    assertThat(error.errorMessage.toString())
      .isEqualTo(context.getString(R.string.autoquran_no_matching_recording))
    assertThat(error.state).isEqualTo(previousState)
    assertThat(error.state).isNotEqualTo(PlaybackState.STATE_ERROR)
    assertThat((0 until player.mediaItemCount).map { player.getMediaItemAt(it) })
      .containsExactlyElementsIn(queue).inOrder()
    assertThat(player.currentMediaItemIndex).isEqualTo(1)
    assertThat(player.currentPosition).isEqualTo(1234L)
    assertThat(player.playWhenReady).isTrue()
    assertThat(player.playerError).isNull()
    // Media3 clears the transient platform error after notifying controllers.
    assertThat(states.last().errorMessage).isNull()
  }

  @Test
  fun `modern controllers receive one no match error for set and add requests`() {
    val context = RuntimeEnvironment.getApplication()
    val errors = mutableListOf<SessionError>()
    val controllerFuture = MediaController.Builder(context, session.token)
      .setListener(object : MediaController.Listener {
        override fun onError(controller: MediaController, sessionError: SessionError) {
          errors.add(sessionError)
        }
      }).buildAsync()
    try {
      awaitMainLooper { controllerFuture.isDone }
      val mediaController = controllerFuture.get(0, TimeUnit.SECONDS)

      mediaController.setMediaItem(searchRequest("no match"))
      awaitMainLooper { errors.size == 1 }
      mediaController.addMediaItems(listOf(searchRequest("baqarah"), searchRequest("no match")))
      awaitMainLooper { errors.size == 2 }
      mediaController.setMediaItems(listOf(searchRequest("baqarah"), searchRequest("no match")))
      awaitMainLooper { errors.size == 3 }

      assertThat(errors.map { it.code }).containsExactly(
        SessionError.ERROR_BAD_VALUE, SessionError.ERROR_BAD_VALUE, SessionError.ERROR_BAD_VALUE
      )
      assertThat(errors.map { it.message }.distinct())
        .containsExactly(context.getString(R.string.autoquran_no_matching_recording))

      mediaController.setMediaItem(searchRequest("Qaf by cut"))
      awaitMainLooper { player.mediaItemCount == 114 }
      assertThat(player.currentMediaItem?.mediaId).isEqualTo("sura_50_3")
      assertThat(errors).hasSize(3)

      fixture.onGetQaris = { throw IllegalStateException("Lookup failed") }
      assertThrows(ExecutionException::class.java) {
        callback.onAddMediaItems(
          session, session.connectedControllers.single(), listOf(searchRequest("baqarah"))
        ).get(5, TimeUnit.SECONDS)
      }
      shadowOf(Looper.getMainLooper()).idle()
      assertThat(errors).hasSize(3)
    } finally {
      MediaController.releaseFuture(controllerFuture)
    }
  }

  private fun awaitMainLooper(condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!condition() && System.nanoTime() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(1)
    }
    assertThat(condition()).isTrue()
  }

  /** Captures Media3's outgoing platform state; Robolectric's controllers do not receive it. */
  @Implements(android.media.session.MediaSession::class)
  class PlaybackStateRecordingSession : ShadowMediaSession() {
    @Implementation
    protected fun setPlaybackState(state: PlaybackState?) {
      state?.let(states::add)
    }

    companion object {
      val states = mutableListOf<PlaybackState>()

      @Resetter
      @JvmStatic
      fun clearStates() = states.clear()
    }
  }

  private fun setItems(
    items: List<MediaItem>,
    startIndex: Int = C.INDEX_UNSET,
    startPositionMs: Long = C.TIME_UNSET,
  ): MediaSession.MediaItemsWithStartPosition = callback.onSetMediaItems(
    session, controller, items, startIndex, startPositionMs
  ).get(5, TimeUnit.SECONDS)
}
