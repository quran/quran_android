package com.quran.labs.feature.autoquran.service

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.util.concurrent.ListenableFuture
import com.quran.labs.feature.autoquran.R
import com.quran.labs.feature.autoquran.common.BrowsableSurahBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import timber.log.Timber

@OptIn(UnstableApi::class)
internal open class QuranPlaybackCallback(
  private val context: Context,
  private val surahBuilder: BrowsableSurahBuilder,
  private val scope: CoroutineScope,
) : MediaLibrarySession.Callback {

  override fun onAddMediaItems(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    mediaItems: List<MediaItem>
  ): ListenableFuture<List<MediaItem>> {
    return scope.callbackFuture {
      runCatching {
        mediaItems.map { request ->
          surahBuilder.resolveForPlayback(request) ?: throw NoMatchingRecordingException()
        }
      }.getOrElse { error ->
        if (error is CancellationException) throw error
        reportFailure(mediaSession, controller, error, "onAddMediaItems")
        throw error
      }
    }
  }

  override fun onSetMediaItems(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    mediaItems: List<MediaItem>,
    startIndex: Int,
    startPositionMs: Long
  ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
    if (mediaItems.size != 1) {
      return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
    }

    return scope.callbackFuture {
      runCatching {
        val request = mediaItems.single()
        val item = surahBuilder.resolveForPlayback(request)
          ?: throw NoMatchingRecordingException()
        val items = surahBuilder.expandMediaItem(item.mediaId)
        val index = items.indexOfFirst { it.mediaId == item.mediaId }
        check(index >= 0) { "Resolved recording is missing from the queue" }
        val recent = surahBuilder.recentPlayback(request.mediaId)
        if (recent != null && (startIndex == C.INDEX_UNSET || startPositionMs == C.TIME_UNSET)) {
          val positionMs = if (recent.completed) 0 else recent.positionMs.coerceAtLeast(0)
          resumedItems(items, index, positionMs)
        } else {
          val positionMs = if (startIndex == C.INDEX_UNSET) C.TIME_UNSET else startPositionMs
          MediaSession.MediaItemsWithStartPosition(items, index, positionMs)
        }
      }.getOrElse { error ->
        if (error is CancellationException) throw error
        reportFailure(mediaSession, controller, error, "onSetMediaItems")
        // A failed request must not replace the current queue with an empty one.
        throw error
      }
    }
  }

  override fun onPlaybackResumption(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    isForPlayback: Boolean,
  ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = scope.callbackFuture {
    val recent = surahBuilder.recentPlayback() ?: throw UnsupportedOperationException()
    val sura = if (recent.completed) (recent.lastSura + 1).coerceAtMost(114) else recent.lastSura
    val mediaId = "sura_${sura}_${recent.qariId}"
    val positionMs = if (recent.completed) 0 else recent.positionMs.coerceAtLeast(0)
    if (isForPlayback) {
      resumedItems(surahBuilder.expandMediaItem(mediaId), sura - 1, positionMs)
    } else {
      val item = surahBuilder.child(mediaId) ?: throw UnsupportedOperationException()
      MediaSession.MediaItemsWithStartPosition(listOf(item), 0, positionMs)
    }
  }

  private fun resumedItems(items: List<MediaItem>, index: Int, positionMs: Long): MediaSession.MediaItemsWithStartPosition {
    // Keep the requested position until the recording's actual duration is known.
    val queue = items.toMutableList()
    queue[index] = queue[index].buildUpon().setTag(ResumePosition(positionMs)).build()
    return MediaSession.MediaItemsWithStartPosition(queue, index, positionMs)
  }

  internal data class ResumePosition(val positionMs: Long)

  private fun reportFailure(
    mediaSession: MediaSession,
    controller: MediaSession.ControllerInfo,
    error: Throwable,
    operation: String,
  ) {
    if (error is NoMatchingRecordingException) {
      Timber.w(error, "%s failed", operation)
      // A failed future alone is ignored by legacy voice controllers. Report a nonfatal
      // error as well, without changing the player's queue or playback state.
      mediaSession.sendError(
        controller,
        SessionError(SessionError.ERROR_BAD_VALUE, context.getString(R.string.autoquran_no_matching_recording)),
      )
    } else {
      Timber.e(error, "%s failed", operation)
    }
  }

  private class NoMatchingRecordingException : IllegalArgumentException("No matching recording")
}
