package com.quran.labs.feature.autoquran.service

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionError
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.quran.labs.feature.autoquran.common.BrowsableSurahBuilder
import com.quran.labs.feature.autoquran.common.RecentQariManager
import com.quran.labs.feature.autoquran.di.QuranAutoInjector
import com.quran.mobile.di.QuranApplicationComponentProvider
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

@OptIn(UnstableApi::class)
class QuranBrowsableAudioPlaybackService : MediaLibraryService() {
  @Inject
  lateinit var surahBuilder: BrowsableSurahBuilder

  @Inject
  lateinit var recentQariManager: RecentQariManager

  private var mediaSession: MediaLibrarySession? = null

  private val playerListener = PlayerEventListener()
  private val quranAudioAttributes = AudioAttributes.Builder()
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .setUsage(C.USAGE_MEDIA)
    .build()

  private val failedLocalFallbacks = mutableSetOf<String>()
  private var pendingNetworkResume: NetworkResume? = null

  private val exoPlayer: ExoPlayer by lazy {
    val mediaSourceFactory = DefaultMediaSourceFactory(this)
      .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(3))
    ExoPlayer.Builder(this).setMediaSourceFactory(mediaSourceFactory).build().apply {
      setAudioAttributes(quranAudioAttributes, true)
      setHandleAudioBecomingNoisy(true)
      addListener(playerListener)
    }
  }

  private val rootMediaItem: MediaItem by lazy {
    MediaItem.Builder()
      .setMediaId(BrowsableSurahBuilder.ROOT_ID)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setIsBrowsable(true)
          .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
          .setIsPlayable(false)
          .build()
      )
      .build()
  }

  private val recentRootMediaItem: MediaItem by lazy {
    MediaItem.Builder()
      .setMediaId(BrowsableSurahBuilder.RECENT_ID)
      .setMediaMetadata(
        MediaMetadata.Builder()
          .setIsBrowsable(true)
          .setMediaType(MediaMetadata.MEDIA_TYPE_MIXED)
          .setIsPlayable(false)
          .build()
      )
      .build()
  }

  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
  private var recentPlaybackRecorder: RecentPlaybackRecorder? = null

  private fun buildRecentPlaybackRecorder(): RecentPlaybackRecorder {
    val handler = Handler(exoPlayer.applicationLooper)
    val delayedExecutor = object : RecentPlaybackRecorder.DelayedExecutor {
      override fun postDelayed(runnable: Runnable, delayMs: Long) {
        handler.postDelayed(runnable, delayMs)
      }

      override fun removeCallbacks(runnable: Runnable) {
        handler.removeCallbacks(runnable)
      }
    }

    return RecentPlaybackRecorder(delayedExecutor, positionProvider = ::playbackPosition) { qariId, sura, position, firstRecord ->
      if (::recentQariManager.isInitialized) {
        if (firstRecord) {
          recentQariManager.recordQari(qariId, sura, position.positionMs, position.completed)
          scope.launch {
            val recentCount = surahBuilder.children(BrowsableSurahBuilder.RECENT_ID).size
            mediaSession?.notifyChildrenChanged(
              BrowsableSurahBuilder.RECENT_ID, recentCount, null
            )
            mediaSession?.notifyChildrenChanged(
              BrowsableSurahBuilder.ROOT_ID, if (recentCount > 0) 2 else 1, null
            )
          }
        } else {
          recentQariManager.updatePosition(qariId, sura, position.positionMs, position.completed)
        }
      }
    }
  }

  private fun playbackPosition(): RecentPlaybackRecorder.Position? {
    val item = exoPlayer.currentMediaItem ?: return null
    return RecentPlaybackRecorder.Position(
      item.mediaId, exoPlayer.currentPosition,
      completed = exoPlayer.playbackState == Player.STATE_ENDED,
    )
  }

  private data class NetworkResume(
    val mediaId: String,
    val index: Int,
    val positionMs: Long,
  )

  internal fun handlePlayerError(error: PlaybackException) {
    recentPlaybackRecorder?.onError()
    val item = exoPlayer.currentMediaItem ?: return
    val mediaId = item.mediaId
    val index = exoPlayer.currentMediaItemIndex
    val positionMs = exoPlayer.currentPosition
    val action = PlayerErrorHandler.action(
      error.errorCode,
      item.localConfiguration?.uri?.scheme,
      mediaId,
      failedLocalFallbacks,
    )

    when (action) {
      PlayerErrorHandler.Action.FALLBACK_TO_REMOTE -> {
        failedLocalFallbacks.add(mediaId)
        scope.launch {
          try {
            val remoteItem = surahBuilder.resolveRemoteForPlayback(mediaId)
              ?: throw IllegalStateException("Unable to resolve remote audio for $mediaId")
            withContext(Dispatchers.Main.immediate) {
              if (
                exoPlayer.currentMediaItemIndex != index ||
                exoPlayer.currentMediaItem?.mediaId != mediaId
              ) {
                return@withContext
              }
              exoPlayer.replaceMediaItem(index, remoteItem)
              exoPlayer.prepare()
              exoPlayer.seekTo(index, positionMs)
              exoPlayer.play()
            }
          } catch (cancelled: CancellationException) {
            throw cancelled
          } catch (failure: Exception) {
            Timber.e(failure, "Unable to fall back to streaming for mediaId=$mediaId")
            withContext(Dispatchers.Main.immediate) {
              if (
                exoPlayer.currentMediaItemIndex == index &&
                exoPlayer.currentMediaItem?.mediaId == mediaId
              ) {
                showNetworkPlaybackError(error, mediaId, index, positionMs)
              }
            }
          }
        }
      }
      PlayerErrorHandler.Action.PAUSE_WITH_ERROR ->
        showNetworkPlaybackError(error, mediaId, index, positionMs)
      PlayerErrorHandler.Action.IGNORE -> Unit
    }
  }

  private fun showNetworkPlaybackError(
    error: PlaybackException,
    mediaId: String,
    index: Int,
    positionMs: Long,
  ) {
    pendingNetworkResume = NetworkResume(mediaId, index, positionMs)
    Timber.e(error, "Streaming playback failed for mediaId=$mediaId")
    exoPlayer.pause()
    mediaSession?.setPlaybackException(
      PlaybackException(
        getString(R.string.autoquran_network_playback_error),
        error,
        error.errorCode,
      )
    )
  }

  override fun onCreate() {
    super.onCreate()
    val injector = (application as? QuranApplicationComponentProvider)
      ?.provideQuranApplicationComponent() as? QuranAutoInjector
    if (injector == null) {
      Timber.e("Unable to inject QuranBrowsableAudioPlaybackService (component missing or wrong type)")
    } else {
      injector.inject(this)
    }

    recentPlaybackRecorder = buildRecentPlaybackRecorder()
    mediaSession = MediaLibrarySession.Builder(this, exoPlayer, QuranServiceCallback()).build()
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    recentPlaybackRecorder?.flush()
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    recentPlaybackRecorder?.flush()
    recentPlaybackRecorder?.clear()
    scope.cancel()
    val mediaSession = mediaSession
    if (mediaSession != null) {
      exoPlayer.removeListener(playerListener)
      exoPlayer.release()
      mediaSession.release()
      this.mediaSession = null
    } else {
      exoPlayer.apply {
        removeListener(playerListener)
        release()
      }
    }
    super.onDestroy()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? =
    mediaSession

  private inner class PlayerEventListener : Player.Listener {
    private var checkedResumeItem: MediaItem? = null

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
      recentPlaybackRecorder?.onPositionDiscontinuity(
        RecentPlaybackRecorder.Position(
          oldPosition.mediaItem?.mediaId.orEmpty(), oldPosition.positionMs,
          completed = reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
        ),
        RecentPlaybackRecorder.Position(
          newPosition.mediaItem?.mediaId.orEmpty(), newPosition.positionMs,
        ),
        reason,
      )
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
      if (pendingNetworkResume?.let { it.mediaId != mediaItem?.mediaId } == true) {
        pendingNetworkResume = null
        mediaSession?.setPlaybackException(null)
      }
      if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) return
      val hasHistory = ::recentQariManager.isInitialized && recentQariManager.getRecentQaris().any {
        mediaItem?.mediaId == "sura_${it.lastSura}_${it.qariId}"
      }
      recentPlaybackRecorder?.onMediaItemTransition(mediaItem, exoPlayer.isPlaying, hasHistory)
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
      recentPlaybackRecorder?.onIsPlayingChanged(isPlaying)
    }

    override fun onPlayerError(error: PlaybackException) {
      handlePlayerError(error)
    }

    override fun onEvents(player: Player, events: Player.Events) {
      checkResumePosition()
      if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) && player.playbackState == Player.STATE_ENDED) {
        recentPlaybackRecorder?.flush()
      }
    }

    private fun checkResumePosition() {
      val item = exoPlayer.currentMediaItem ?: return
      val resume = item.localConfiguration?.tag as? QuranPlaybackCallback.ResumePosition ?: return
      val duration = exoPlayer.duration
      if (item === checkedResumeItem || duration <= 0) return
      checkedResumeItem = item
      // ExoPlayer can clamp an out-of-range seek to the end before STATE_READY.
      if (resume.positionMs >= duration) exoPlayer.seekTo(0)
    }
  }

  internal inner class QuranServiceCallback(
    private val scope: CoroutineScope = this@QuranBrowsableAudioPlaybackService.scope,
  ) : QuranPlaybackCallback(this@QuranBrowsableAudioPlaybackService, surahBuilder, scope) {
    @Suppress("DEPRECATION")
    override fun onPlayerCommandRequest(
      session: MediaSession,
      controller: MediaSession.ControllerInfo,
      playerCommand: Int,
    ): Int {
      val resume = pendingNetworkResume
      if (
        playerCommand == Player.COMMAND_PLAY_PAUSE &&
        resume != null &&
        resume.index == exoPlayer.currentMediaItemIndex &&
        resume.mediaId == exoPlayer.currentMediaItem?.mediaId &&
        !exoPlayer.playWhenReady
      ) {
        pendingNetworkResume = null
        session.setPlaybackException(null)
        exoPlayer.prepare()
        exoPlayer.seekTo(resume.index, resume.positionMs)
        exoPlayer.play()
      }
      return super.onPlayerCommandRequest(session, controller, playerCommand)
    }

    override fun onSetMediaItems(
      mediaSession: MediaSession,
      controller: MediaSession.ControllerInfo,
      mediaItems: List<MediaItem>,
      startIndex: Int,
      startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
      if (mediaItems.singleOrNull()?.mediaId?.startsWith("recent_") == true) {
        // This callback runs on the player looper, before the asynchronous history lookup.
        recentPlaybackRecorder?.flush()
      }
      return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
    }

    override fun onGetLibraryRoot(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      params: LibraryParams?
    ): ListenableFuture<LibraryResult<MediaItem>> {
      if (params?.isRecent == true) {
        val recentParams = LibraryParams.Builder()
          .setRecent(true)
          .build()
        return Futures.immediateFuture(
          LibraryResult.ofItem(recentRootMediaItem, recentParams)
        )
      }
      val rootExtras = Bundle().apply {
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
      }
      val libraryParams = LibraryParams.Builder().setExtras(rootExtras).build()
      return Futures.immediateFuture(LibraryResult.ofItem(rootMediaItem, libraryParams))
    }

    override fun onGetItem(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      mediaId: String
    ): ListenableFuture<LibraryResult<MediaItem>> {
      return scope.callbackFuture {
        runCatching {
          val item = if (mediaId == BrowsableSurahBuilder.ROOT_ID) {
            rootMediaItem
          } else {
            surahBuilder.child(mediaId)
          }
          if (item == null) {
            LibraryResult.ofError(SessionError.ERROR_BAD_VALUE)
          } else {
            LibraryResult.ofItem(item, LibraryParams.Builder().build())
          }
        }.getOrElse { t ->
          if (t is CancellationException) throw t
          Timber.e(t, "onGetItem failed for mediaId=$mediaId")
          LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
        }
      }
    }

    override fun onGetChildren(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      parentId: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
      Timber.d("onGetChildren(parentId=$parentId page=$page pageSize=$pageSize)")
      return scope.callbackFuture {
        runCatching {
          val children = surahBuilder.children(parentId).page(page, pageSize)
          LibraryResult.ofItemList(children, LibraryParams.Builder().build())
        }.getOrElse { t ->
          if (t is CancellationException) throw t
          Timber.e(t, "onGetChildren failed for parentId=$parentId")
          // Important: always respond, otherwise Android Auto can show an infinite spinner.
          LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
        }
      }
    }

    override fun onSearch(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      query: String,
      params: LibraryParams?
    ): ListenableFuture<LibraryResult<Void>> {
      return scope.callbackFuture {
        runCatching {
          session.notifySearchResultChanged(browser, query, surahBuilder.searchCount(query), params)
          LibraryResult.ofVoid(params)
        }.getOrElse { t ->
          if (t is CancellationException) throw t
          Timber.e(t, "onSearch failed for query=$query")
          LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
        }
      }
    }

    override fun onGetSearchResult(
      session: MediaLibrarySession,
      browser: MediaSession.ControllerInfo,
      query: String,
      page: Int,
      pageSize: Int,
      params: LibraryParams?
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
      return scope.callbackFuture {
        runCatching {
          val items = surahBuilder.search(query, page, pageSize)
          LibraryResult.ofItemList(items, LibraryParams.Builder().build())
        }.getOrElse { t ->
          if (t is CancellationException) throw t
          Timber.e(t, "onGetSearchResult failed for query=$query")
          LibraryResult.ofError(SessionError.ERROR_UNKNOWN)
        }
      }
    }
  }

}
