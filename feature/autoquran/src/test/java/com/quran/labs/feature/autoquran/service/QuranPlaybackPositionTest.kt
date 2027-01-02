package com.quran.labs.feature.autoquran.service

import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.google.common.truth.Truth.assertThat
import com.quran.labs.feature.autoquran.R
import com.quran.labs.feature.autoquran.common.AutoQuranTestFixture
import com.quran.labs.feature.autoquran.common.RecentQariManager
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class QuranPlaybackPositionTest {
  private lateinit var fixture: AutoQuranTestFixture
  private lateinit var service: ServiceController<QuranBrowsableAudioPlaybackService>
  private lateinit var player: ExoPlayer
  private lateinit var controller: MediaSession.ControllerInfo
  private var destroyed = false

  @Before
  fun setUp() {
    val context = RuntimeEnvironment.getApplication()
    fixture = AutoQuranTestFixture(context)
    service = Robolectric.buildService(QuranBrowsableAudioPlaybackService::class.java)
    service.get().surahBuilder = fixture.builder
    service.get().recentQariManager = fixture.recentQariManager
    service.create()
    controller = MediaSession.ControllerInfo.createTestOnlyControllerInfo(
      context.packageName, 0, 0, 0, 0, true, Bundle.EMPTY, true
    )
    player = service.get().onGetSession(controller)!!.player as ExoPlayer
  }

  @After
  fun tearDown() {
    if (!destroyed) service.destroy()
  }

  @Test
  fun `preparation preserves history and short playback saves on seek and pause`() {
    fixture.recentQariManager.recordQari(3, 18, 90_000)
    val before = fixture.recentQariManager.getRecentQaris().single()
    player.setMediaSource(source("sura_18_3"), 90_000)
    player.prepare()
    await { player.playbackState == Player.STATE_READY }
    assertThat(fixture.recentQariManager.getRecentQaris().single()).isEqualTo(before)

    player.play()
    await { player.isPlaying }
    player.seekTo(120_000)
    player.pause()
    await { !player.isPlaying }

    val saved = RecentQariManager(RuntimeEnvironment.getApplication()).getRecentQaris().single()
    assertThat(saved.positionMs).isAtLeast(120_000)
    assertThat(saved.positionMs).isLessThan(121_000)
    assertThat(saved.timestamp).isEqualTo(before.timestamp)
    assertThat(saved.completed).isFalse()
  }

  @Test
  fun `preparing the same paused recording again preserves saved progress`() {
    playFrom(90_000)
    player.pause()
    val saved = fixture.recentQariManager.getRecentQaris().single()
    assertThat(saved.positionMs).isAtLeast(90_000)

    repeat(2) {
      player.setMediaSource(source("sura_18_3"), 0)
      player.prepare()
      await { player.playbackState == Player.STATE_READY }
      assertThat(player.isPlaying).isFalse()
      assertThat(fixture.recentQariManager.getRecentQaris().single()).isEqualTo(saved)
    }

    service.destroy()
    destroyed = true
    assertThat(fixture.recentQariManager.getRecentQaris().single()).isEqualTo(saved)
  }

  @Test
  fun `reselecting the playing recording from recents resumes its active position`() {
    playFrom(180_000, savedPositionMs = 5_000)
    assertThat(fixture.recentQariManager.getRecentQaris().single().positionMs).isEqualTo(5_000)
    val activePosition = player.currentPosition

    val result = service.get().QuranServiceCallback().onSetMediaItems(
      service.get().onGetSession(controller)!!, controller,
      listOf(MediaItem.Builder().setMediaId("recent_18_3").build()),
      C.INDEX_UNSET, C.TIME_UNSET,
    ).get(5, TimeUnit.SECONDS)

    assertThat(result.startPositionMs).isAtLeast(activePosition)
    assertThat(result.startPositionMs).isLessThan(activePosition + 1_000)
    val selectedItem = result.mediaItems[result.startIndex]
    assertThat(selectedItem.mediaId).isEqualTo("sura_18_3")
    player.setMediaSource(source(selectedItem.mediaId, selectedItem.localConfiguration?.tag), result.startPositionMs)
    player.prepare()
    await { player.isPlaying }
    player.pause()

    assertThat(fixture.recentQariManager.getRecentQaris().single().positionMs).isAtLeast(activePosition)
  }

  @Test
  fun `a transition saves the old position even though the player already exposes the next item`() {
    fixture.recentQariManager.recordQari(3, 18, 90_000)
    player.setMediaSources(listOf(source("sura_18_3"), source("sura_19_3")), 0, 90_000)
    player.prepare()
    player.play()
    await { player.isPlaying }

    player.seekTo(1, 60_000)
    player.pause()

    val saved = fixture.recentQariManager.getRecentQaris().single()
    assertThat(saved.lastSura).isEqualTo(18)
    assertThat(saved.positionMs).isAtLeast(90_000)
    assertThat(saved.positionMs).isLessThan(91_000)
    assertThat(saved.completed).isFalse()
  }

  @Test
  fun `a saved position beyond the loaded duration resets once without affecting later seeks`() {
    player.setMediaSource(source("sura_18_3", QuranPlaybackCallback.ResumePosition(400_000)), 400_000)
    player.prepare()
    await { player.playbackState == Player.STATE_READY }
    assertThat(player.currentPosition).isEqualTo(0)

    player.seekTo(60_000)
    await { player.playbackState == Player.STATE_READY }
    assertThat(player.currentPosition).isEqualTo(60_000)
  }

  @Test
  fun `service destruction saves before releasing the player`() {
    playFrom(90_000, savedPositionMs = 60_000)
    val positionBeforeRelease = player.currentPosition
    assertThat(fixture.recentQariManager.getRecentQaris().single().positionMs).isEqualTo(60_000)

    service.destroy()
    destroyed = true

    val saved = RecentQariManager(RuntimeEnvironment.getApplication()).getRecentQaris().single()
    assertThat(saved.positionMs).isAtLeast(positionBeforeRelease)
    assertThat(saved.positionMs).isGreaterThan(60_000)
  }

  @Test
  fun `completion survives stop task removal and service destruction`() {
    playToEnd()
    assertThat(fixture.recentQariManager.getRecentQaris().single().completed).isTrue()

    player.stop()
    assertThat(player.playbackState).isEqualTo(Player.STATE_IDLE)
    service.get().onTaskRemoved(null)
    assertThat(fixture.recentQariManager.getRecentQaris().single().completed).isTrue()

    service.destroy()
    destroyed = true
    val saved = RecentQariManager(RuntimeEnvironment.getApplication()).getRecentQaris().single()
    assertThat(saved.completed).isTrue()
  }

  @Test
  fun `seeking back after completion clears completion even while paused`() {
    playToEnd()
    assertThat(fixture.recentQariManager.getRecentQaris().single().completed).isTrue()

    player.pause()
    player.seekTo(60_000)
    await { player.playbackState == Player.STATE_READY }
    assertThat(player.isPlaying).isFalse()
    player.stop()
    service.destroy()
    destroyed = true

    val saved = RecentQariManager(RuntimeEnvironment.getApplication()).getRecentQaris().single()
    assertThat(saved.completed).isFalse()
    assertThat(saved.positionMs).isEqualTo(60_000)
  }

  @Test
  fun `audio becoming noisy pauses playback and persists its position`() {
    fixture.recentQariManager.recordQari(3, 18, 30_000)
    playFrom(90_000, savedPositionMs = 30_000)
    assertThat(player.audioAttributes.usage).isEqualTo(C.USAGE_MEDIA)
    assertThat(player.audioAttributes.contentType).isEqualTo(C.AUDIO_CONTENT_TYPE_MUSIC)
    val positionBeforeDisconnect = player.currentPosition

    RuntimeEnvironment.getApplication().sendBroadcast(
      Intent(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
    )
    await { !player.isPlaying }

    val saved = fixture.recentQariManager.getRecentQaris().single()
    assertThat(saved.positionMs).isAtLeast(positionBeforeDisconnect)
  }

  @Test
  fun `network errors are reported and play resumes from the saved position`() {
    fixture.recentQariManager.recordQari(3, 18, 30_000)
    player.setMediaSource(source("sura_18_3", uri = "https://example.com/018.mp3"), 90_000)
    player.prepare()
    player.play()
    await { player.isPlaying }

    val controllerFuture = MediaController.Builder(
      RuntimeEnvironment.getApplication(),
      service.get().onGetSession(controller)!!.token,
    ).buildAsync()
    try {
      await { controllerFuture.isDone }
      val mediaController = controllerFuture.get()
      val errors = mutableListOf<PlaybackException>()
      mediaController.addListener(object : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
          errors.add(error)
        }
      })

      service.get().handlePlayerError(
        PlaybackException(
          "Network failure",
          IOException("Offline"),
          PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        )
      )
      await { !player.isPlaying && errors.isNotEmpty() }

      val expectedMessage = RuntimeEnvironment.getApplication()
        .getString(R.string.autoquran_network_playback_error)
      assertThat(errors.last().message).isEqualTo(expectedMessage)
      assertThat(player.currentMediaItem?.mediaId).isEqualTo("sura_18_3")
      assertThat(fixture.recentQariManager.getRecentQaris().single().positionMs)
        .isAtLeast(player.currentPosition)

      mediaController.play()
      await { player.isPlaying }
      assertThat(player.currentPosition).isAtLeast(90_000)
    } finally {
      MediaController.releaseFuture(controllerFuture)
    }
  }

  @Test
  fun `a vanished local file is replaced with streaming audio at the same position`() {
    val audioDirectory = java.nio.file.Files.createTempDirectory("auto-vanished").toFile()
    try {
      fixture.audioDirectory = audioDirectory
      val file = File(audioDirectory, "qari_3/018.mp3").apply {
        requireNotNull(parentFile).mkdirs()
        writeText("audio")
      }
      val localItem = requireNotNull(fixture.builder.child("sura_18_3"))
      assertThat(file.delete()).isTrue()
      fixture.recentQariManager.recordQari(3, 18, 30_000)
      player.setMediaSource(
        source("sura_18_3", uri = requireNotNull(localItem.localConfiguration).uri.toString()),
        90_000,
      )
      player.prepare()
      player.play()
      await { player.isPlaying }

      service.get().handlePlayerError(
        PlaybackException("Missing local file", null, PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
      )
      await {
        player.isPlaying &&
          player.currentMediaItem?.localConfiguration?.uri?.scheme == "https"
      }

      assertThat(player.currentMediaItem?.localConfiguration?.uri.toString())
        .isEqualTo("https://example.com/3/018.mp3")
      assertThat(player.currentPosition).isAtLeast(90_000)
    } finally {
      audioDirectory.deleteRecursively()
    }
  }

  private fun playFrom(positionMs: Long, savedPositionMs: Long = positionMs) {
    fixture.recentQariManager.recordQari(3, 18, savedPositionMs)
    player.setMediaSource(source("sura_18_3"), positionMs)
    player.prepare()
    player.play()
    await { player.isPlaying }
  }

  private fun playToEnd() {
    playFrom(90_000)
    player.seekTo(player.duration)
    await {
      shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS)
      player.playbackState == Player.STATE_ENDED
    }
  }

  private fun source(mediaId: String, tag: Any? = null, uri: String? = null): SilenceMediaSource =
    SilenceMediaSource(300_000_000).apply {
      updateMediaItem(
        mediaItem.buildUpon()
          .setMediaId(mediaId)
          .setTag(tag)
          .apply { if (uri != null) setUri(uri) }
          .build()
      )
    }

  private fun await(condition: () -> Boolean) {
    val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5)
    while (!condition() && System.nanoTime() < deadline) {
      shadowOf(Looper.getMainLooper()).idle()
      Thread.sleep(1)
    }
    assertThat(condition()).isTrue()
  }
}
