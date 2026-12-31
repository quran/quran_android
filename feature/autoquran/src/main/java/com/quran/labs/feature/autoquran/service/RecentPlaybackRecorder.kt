package com.quran.labs.feature.autoquran.service

import android.os.SystemClock
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

internal class RecentPlaybackRecorder(
  private val delayedExecutor: DelayedExecutor,
  private val thresholdMs: Long = RECENT_PLAYBACK_THRESHOLD_MS,
  private val nowMs: () -> Long = { SystemClock.elapsedRealtime() },
  private val positionProvider: () -> Position?,
  private val onSave: (qariId: Int, sura: Int, position: Position, firstRecord: Boolean) -> Unit,
) {

  private var currentCandidate: RecentPlaybackCandidate? = null
  private var remainingThresholdMs = thresholdMs
  private var countdownStartedAtMs: Long? = null
  private var recordedCurrent = false
  private var hasHistory = false
  private var hasPlayed = false
  private var lastSavedPosition: Position? = null
  private val countdownRunnable = Runnable {
    countdownStartedAtMs = null
    remainingThresholdMs = 0L
    savePosition(positionProvider())
  }

  fun onMediaItemTransition(mediaItem: MediaItem?, isPlaying: Boolean, hasHistory: Boolean = false) {
    stopCountdown()

    currentCandidate = RecentPlaybackCandidate.from(mediaItem)
    remainingThresholdMs = thresholdMs
    recordedCurrent = false
    this.hasHistory = hasHistory
    hasPlayed = isPlaying
    lastSavedPosition = null

    if (isPlaying) {
      startCountdownIfNeeded()
    }
  }

  fun onIsPlayingChanged(isPlaying: Boolean) {
    if (isPlaying) {
      hasPlayed = true
      if (lastSavedPosition?.completed == true) {
        savePosition(positionProvider(), preserveCompletion = false)
      }
      startCountdownIfNeeded()
    } else {
      stopCountdown()
      savePosition(positionProvider())
    }
  }

  fun onPositionDiscontinuity(oldPosition: Position, newPosition: Position, reason: Int) {
    val wasCounting = countdownStartedAtMs != null
    stopCountdown()
    if (oldPosition.mediaId == newPosition.mediaId && reason != Player.DISCONTINUITY_REASON_REMOVE) {
      // A seek (or repeat) saves the destination, including while paused.
      savePosition(newPosition, preserveCompletion = false)
      if (wasCounting) startCountdownIfNeeded()
    } else {
      // Replacements can keep the same media ID. Preserve the outgoing position until
      // onMediaItemTransition resets playback eligibility for the replacement.
      savePosition(oldPosition)
    }
  }

  fun flush() {
    val wasCounting = countdownStartedAtMs != null
    stopCountdown()
    savePosition(positionProvider())
    if (wasCounting) startCountdownIfNeeded()
  }

  fun onError() {
    flush()
  }

  fun clear() {
    stopCountdown()
    currentCandidate = null
    remainingThresholdMs = thresholdMs
    recordedCurrent = false
    hasHistory = false
    hasPlayed = false
    lastSavedPosition = null
  }

  private fun startCountdownIfNeeded() {
    if (currentCandidate == null || recordedCurrent || countdownStartedAtMs != null) return
    if (remainingThresholdMs <= 0L) {
      savePosition(positionProvider())
      return
    }

    countdownStartedAtMs = nowMs()
    delayedExecutor.postDelayed(countdownRunnable, remainingThresholdMs)
  }

  private fun stopCountdown() {
    val startedAtMs = countdownStartedAtMs
    if (startedAtMs != null) {
      remainingThresholdMs = (remainingThresholdMs - (nowMs() - startedAtMs)).coerceAtLeast(0L)
      countdownStartedAtMs = null
    }
    delayedExecutor.removeCallbacks(countdownRunnable)
  }

  private fun savePosition(position: Position?, preserveCompletion: Boolean = true) {
    val candidate = currentCandidate ?: return
    if (position == null || position.mediaId != "sura_${candidate.sura}_${candidate.qariId}") return
    if (remainingThresholdMs > 0L && !(hasHistory && hasPlayed)) return

    val normalized = position.copy(
      positionMs = position.positionMs.coerceAtLeast(0),
      // Stopping changes STATE_ENDED to STATE_IDLE without restarting the recording.
      completed = position.completed || (preserveCompletion && lastSavedPosition?.completed == true),
    )
    val firstRecord = !recordedCurrent && remainingThresholdMs <= 0L
    if (!firstRecord && normalized == lastSavedPosition) return
    if (firstRecord) recordedCurrent = true
    lastSavedPosition = normalized
    onSave(candidate.qariId, candidate.sura, normalized, firstRecord)
  }

  internal data class Position(
    val mediaId: String,
    val positionMs: Long,
    val completed: Boolean = false,
  )

  private data class RecentPlaybackCandidate(
    val sura: Int,
    val qariId: Int,
  ) {
    companion object {
      fun from(mediaItem: MediaItem?): RecentPlaybackCandidate? {
        val mediaId = mediaItem?.mediaId ?: return null
        if (!mediaId.startsWith("sura_")) return null

        val parts = mediaId.split("_")
        if (parts.size != 3) return null

        val sura = parts[1].toIntOrNull() ?: return null
        val qariId = parts[2].toIntOrNull() ?: return null
        return RecentPlaybackCandidate(sura = sura, qariId = qariId)
      }
    }
  }

  internal interface DelayedExecutor {
    fun postDelayed(runnable: Runnable, delayMs: Long)
    fun removeCallbacks(runnable: Runnable)
  }

  companion object {
    const val RECENT_PLAYBACK_THRESHOLD_MS = 5_000L
  }
}
