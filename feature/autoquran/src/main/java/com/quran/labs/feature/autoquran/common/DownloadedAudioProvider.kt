package com.quran.labs.feature.autoquran.common

import com.quran.data.model.audio.Qari
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
import java.io.File

/** Finds complete recordings using the host app's current download directory and supported formats. */
class DownloadedAudioProvider(
  private val audioDirectory: () -> String?,
  private val audioExtensionDecider: AudioExtensionDecider,
) {
  fun fileFor(qari: Qari, sura: Int): File? {
    if (!qari.isGapless) return null
    val root = audioDirectory()?.takeIf { it.isNotBlank() } ?: return null
    val directory = File(root, qari.path)
    return audioExtensionDecider.allowedAudioExtensions(qari)
      .asSequence()
      .map { extension -> File(directory, "${makeThreeDigit(sura)}.$extension") }
      // Downloads keep the .part suffix until complete. Empty files and directories
      // must not be advertised as available for offline playback either.
      .firstOrNull { it.isFile && it.canRead() && it.length() > 0L }
  }
}
