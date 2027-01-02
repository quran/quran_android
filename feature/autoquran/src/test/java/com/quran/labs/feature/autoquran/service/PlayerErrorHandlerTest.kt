package com.quran.labs.feature.autoquran.service

import androidx.media3.common.PlaybackException
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerErrorHandlerTest {
  @Test
  fun `a missing local recording falls back only once`() {
    val missingFileError = PlayerErrorHandler.action(
      PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, "file", MEDIA_ID, emptySet()
    )
    val subsequentFailure = PlayerErrorHandler.action(
      PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, "https", MEDIA_ID, setOf(MEDIA_ID)
    )

    assertThat(missingFileError).isEqualTo(PlayerErrorHandler.Action.FALLBACK_TO_REMOTE)
    assertThat(subsequentFailure).isEqualTo(PlayerErrorHandler.Action.PAUSE_WITH_ERROR)
    assertThat(
      PlayerErrorHandler.action(
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, "file", MEDIA_ID, setOf(MEDIA_ID)
      )
    ).isEqualTo(PlayerErrorHandler.Action.PAUSE_WITH_ERROR)
  }

  @Test
  fun `network IO failures pause and file not found on a remote item is ignored`() {
    assertThat(
      PlayerErrorHandler.action(
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT, "https", MEDIA_ID, emptySet()
      )
    ).isEqualTo(PlayerErrorHandler.Action.PAUSE_WITH_ERROR)
    assertThat(
      PlayerErrorHandler.action(
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, "https", MEDIA_ID, emptySet()
      )
    ).isEqualTo(PlayerErrorHandler.Action.IGNORE)
  }

  @Test
  fun `non IO failures do not trigger network handling`() {
    assertThat(
      PlayerErrorHandler.action(
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, "https", MEDIA_ID, emptySet()
      )
    ).isEqualTo(PlayerErrorHandler.Action.IGNORE)
  }

  private companion object {
    const val MEDIA_ID = "sura_1_3"
  }
}
