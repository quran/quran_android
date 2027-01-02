package com.quran.labs.feature.autoquran.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class RecentPlaybackRecorderTest {

  @Test
  fun `does not record when item is queued but not playing`() {
    val recorded = mutableListOf<Pair<Int, Int>>()
    val delayedExecutor = FakeDelayedExecutor()
    val recorder = RecentPlaybackRecorder(
      delayedExecutor = delayedExecutor,
      thresholdMs = 3_000L,
      nowMs = { delayedExecutor.nowMs },
      positionProvider = { RecentPlaybackRecorder.Position("sura_2_7", delayedExecutor.nowMs) },
    ) { qariId, sura, _, _ ->
      recorded.add(qariId to sura)
    }

    recorder.onMediaItemTransition(mediaItem("sura_2_7"), isPlaying = false)

    assertThat(recorded).isEmpty()
  }

  @Test
  fun `records after threshold of active playback`() {
    val recorded = mutableListOf<Pair<Int, Int>>()
    val delayedExecutor = FakeDelayedExecutor()
    val recorder = RecentPlaybackRecorder(
      delayedExecutor = delayedExecutor,
      thresholdMs = 3_000L,
      nowMs = { delayedExecutor.nowMs },
      positionProvider = { RecentPlaybackRecorder.Position("sura_2_7", delayedExecutor.nowMs) },
    ) { qariId, sura, _, _ ->
      recorded.add(qariId to sura)
    }

    recorder.onMediaItemTransition(mediaItem("sura_2_7"), isPlaying = true)

    delayedExecutor.advanceTimeBy(2_999L)
    assertThat(recorded).isEmpty()

    delayedExecutor.advanceTimeBy(1L)
    assertThat(recorded).containsExactly(7 to 2)
  }

  @Test
  fun `skipped intermediates are not marked recent`() {
    val recorded = mutableListOf<Pair<Int, Int>>()
    val delayedExecutor = FakeDelayedExecutor()
    val recorder = RecentPlaybackRecorder(
      delayedExecutor = delayedExecutor,
      thresholdMs = 3_000L,
      nowMs = { delayedExecutor.nowMs },
      positionProvider = { RecentPlaybackRecorder.Position("sura_3_7", delayedExecutor.nowMs) },
    ) { qariId, sura, _, _ ->
      recorded.add(qariId to sura)
    }

    recorder.onMediaItemTransition(mediaItem("sura_1_7"), isPlaying = true)
    delayedExecutor.advanceTimeBy(1_000L)

    recorder.onMediaItemTransition(mediaItem("sura_2_7"), isPlaying = true)
    delayedExecutor.advanceTimeBy(1_000L)

    recorder.onMediaItemTransition(mediaItem("sura_3_7"), isPlaying = true)
    delayedExecutor.advanceTimeBy(2_999L)
    assertThat(recorded).isEmpty()

    delayedExecutor.advanceTimeBy(1L)
    assertThat(recorded).containsExactly(7 to 3)
  }

  @Test
  fun `playback time accumulates across pauses`() {
    val recorded = mutableListOf<Pair<Int, Int>>()
    val delayedExecutor = FakeDelayedExecutor()
    val recorder = RecentPlaybackRecorder(
      delayedExecutor = delayedExecutor,
      thresholdMs = 3_000L,
      nowMs = { delayedExecutor.nowMs },
      positionProvider = { RecentPlaybackRecorder.Position("sura_2_7", delayedExecutor.nowMs) },
    ) { qariId, sura, _, _ ->
      recorded.add(qariId to sura)
    }

    recorder.onMediaItemTransition(mediaItem("sura_2_7"), isPlaying = true)
    delayedExecutor.advanceTimeBy(1_000L)

    recorder.onIsPlayingChanged(false)
    delayedExecutor.advanceTimeBy(5_000L)
    assertThat(recorded).isEmpty()

    recorder.onIsPlayingChanged(true)
    delayedExecutor.advanceTimeBy(1_999L)
    assertThat(recorded).isEmpty()

    delayedExecutor.advanceTimeBy(1L)
    assertThat(recorded).containsExactly(7 to 2)
  }

  private fun mediaItem(mediaId: String): MediaItem {
    return MediaItem.Builder()
      .setMediaId(mediaId)
      .build()
  }

  @Test
  fun `saves at the threshold and on pause but never polls during playback`() {
    val fixture = PositionFixture()
    fixture.start()
    fixture.executor.advanceTimeBy(5_000)
    assertThat(fixture.saves.single().second).isTrue()

    fixture.position = fixture.position.copy(positionMs = 120_000)
    fixture.executor.advanceTimeBy(120_000)
    assertThat(fixture.saves).hasSize(1)

    fixture.recorder.onIsPlayingChanged(false)
    assertThat(fixture.saves.last()).isEqualTo(fixture.position to false)
    fixture.recorder.flush()
    fixture.recorder.clear()
    assertThat(fixture.saves).hasSize(2)
  }

  @Test
  fun `seeking while paused saves the destination`() {
    val fixture = PositionFixture()
    fixture.start()
    fixture.executor.advanceTimeBy(5_000)
    fixture.recorder.onIsPlayingChanged(false)

    val destination = fixture.position.copy(positionMs = 60_000)
    fixture.recorder.onPositionDiscontinuity(fixture.position, destination, Player.DISCONTINUITY_REASON_SEEK)
    assertThat(fixture.saves.last()).isEqualTo(destination to false)
  }

  @Test
  fun `transition saves the outgoing position and completion`() {
    val fixture = PositionFixture()
    fixture.start()
    fixture.executor.advanceTimeBy(5_000)
    val outgoing = fixture.position.copy(positionMs = 300_000, completed = true)
    fixture.position = RecentPlaybackRecorder.Position("sura_3_7", 0)

    fixture.recorder.onPositionDiscontinuity(outgoing, fixture.position, Player.DISCONTINUITY_REASON_AUTO_TRANSITION)
    fixture.recorder.onMediaItemTransition(mediaItem("sura_3_7"), true)
    fixture.recorder.onIsPlayingChanged(false)
    fixture.recorder.flush()

    assertThat(fixture.saves).hasSize(2)
    assertThat(fixture.saves.last().first).isEqualTo(outgoing)
  }

  @Test
  fun `flush and seeks preserve the threshold and do not overwrite prepared resume state`() {
    val fixture = PositionFixture()
    fixture.recorder.onMediaItemTransition(mediaItem(fixture.position.mediaId), false)
    fixture.recorder.flush()
    fixture.recorder.onPositionDiscontinuity(
      fixture.position, fixture.position.copy(positionMs = 90_000), Player.DISCONTINUITY_REASON_SEEK
    )
    assertThat(fixture.saves).isEmpty()

    fixture.start()
    fixture.executor.advanceTimeBy(2_000)
    fixture.recorder.flush()
    fixture.recorder.onPositionDiscontinuity(
      fixture.position, fixture.position.copy(positionMs = 90_000), Player.DISCONTINUITY_REASON_SEEK
    )
    fixture.executor.advanceTimeBy(2_999)
    assertThat(fixture.saves).isEmpty()
    fixture.executor.advanceTimeBy(1)
    assertThat(fixture.saves).hasSize(1)
  }

  @Test
  fun `end and error flushes capture the latest state and deduplicate repeated callbacks`() {
    val fixture = PositionFixture()
    fixture.start()
    fixture.executor.advanceTimeBy(5_000)
    fixture.position = fixture.position.copy(positionMs = 299_000)
    fixture.recorder.flush()
    assertThat(fixture.saves.last().first.completed).isFalse()

    fixture.position = fixture.position.copy(positionMs = 300_000, completed = true)
    fixture.recorder.onIsPlayingChanged(false)
    fixture.recorder.onError()
    assertThat(fixture.saves).hasSize(3)
    assertThat(fixture.saves.last().first.completed).isTrue()
  }

  @Test
  fun `restarting playback clears saved completion`() {
    val fixture = PositionFixture()
    fixture.start()
    fixture.executor.advanceTimeBy(5_000)
    fixture.position = fixture.position.copy(positionMs = 300_000, completed = true)
    fixture.recorder.onIsPlayingChanged(false)
    assertThat(fixture.saves.last().first.completed).isTrue()

    fixture.position = fixture.position.copy(positionMs = 0, completed = false)
    fixture.recorder.onIsPlayingChanged(true)
    fixture.recorder.onIsPlayingChanged(false)
    fixture.recorder.flush()

    assertThat(fixture.saves.last()).isEqualTo(fixture.position to false)
  }

  @Test
  fun `a resumed history item saves short playback but preparation alone never overwrites it`() {
    val fixture = PositionFixture()
    fixture.recorder.onMediaItemTransition(mediaItem(fixture.position.mediaId), false, hasHistory = true)
    fixture.recorder.flush()
    assertThat(fixture.saves).isEmpty()

    fixture.recorder.onIsPlayingChanged(true)
    fixture.executor.advanceTimeBy(1_000)
    fixture.position = fixture.position.copy(positionMs = 300_000, completed = true)
    fixture.recorder.onIsPlayingChanged(false)
    assertThat(fixture.saves).containsExactly(fixture.position to false)
  }

  private class PositionFixture {
    val executor = FakeDelayedExecutor()
    var position = RecentPlaybackRecorder.Position("sura_2_7", 5_000)
    val saves = mutableListOf<Pair<RecentPlaybackRecorder.Position, Boolean>>()
    val recorder = RecentPlaybackRecorder(
      delayedExecutor = executor,
      nowMs = { executor.nowMs },
      positionProvider = { position },
    ) { _, _, snapshot, firstRecord -> saves.add(snapshot to firstRecord) }

    fun start() {
      recorder.onMediaItemTransition(MediaItem.Builder().setMediaId(position.mediaId).build(), true)
    }
  }

  private class FakeDelayedExecutor : RecentPlaybackRecorder.DelayedExecutor {
    var nowMs: Long = 0L
      private set

    private val pendingTasks = mutableListOf<ScheduledTask>()

    override fun postDelayed(runnable: Runnable, delayMs: Long) {
      removeCallbacks(runnable)
      pendingTasks.add(ScheduledTask(runnable, nowMs + delayMs))
    }

    override fun removeCallbacks(runnable: Runnable) {
      pendingTasks.removeAll { it.runnable === runnable }
    }

    fun advanceTimeBy(deltaMs: Long) {
      nowMs += deltaMs
      while (true) {
        val nextTask = pendingTasks
          .filter { it.runAtMs <= nowMs }
          .minByOrNull { it.runAtMs }
          ?: return
        pendingTasks.remove(nextTask)
        nextTask.runnable.run()
      }
    }

    private data class ScheduledTask(
      val runnable: Runnable,
      val runAtMs: Long,
    )
  }
}
