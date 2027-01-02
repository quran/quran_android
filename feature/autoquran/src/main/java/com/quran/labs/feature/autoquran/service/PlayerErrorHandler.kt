package com.quran.labs.feature.autoquran.service

import androidx.media3.common.PlaybackException

internal object PlayerErrorHandler {
  enum class Action {
    FALLBACK_TO_REMOTE,
    PAUSE_WITH_ERROR,
    IGNORE,
  }

  fun action(
    errorCode: Int,
    uriScheme: String?,
    mediaId: String,
    fellBackOnce: Set<String>,
  ): Action {
    if (uriScheme == "file") {
      return if (mediaId in fellBackOnce) {
        Action.PAUSE_WITH_ERROR
      } else {
        Action.FALLBACK_TO_REMOTE
      }
    }
    if (
      errorCode in ioErrorCodeRange &&
      (errorCode != PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND || mediaId in fellBackOnce)
    ) {
      return Action.PAUSE_WITH_ERROR
    }
    return Action.IGNORE
  }

  private val ioErrorCodeRange = 2000..2999 // Media3 reserves 2xxx playback errors for I/O.
}
