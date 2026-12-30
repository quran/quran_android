package com.quran.data.page.provider.qaloon.upgrade

import com.quran.common.upgrade.LocalDataUpgrade
import com.quran.data.core.QuranFileManager
import com.quran.data.model.QuranDataStatus
import dev.zacsweers.metro.Inject

class QaloonUpgrade @Inject constructor(
  private val fileManager: QuranFileManager
) : LocalDataUpgrade {

  override fun processData(quranDataStatus: QuranDataStatus): QuranDataStatus {
    val updatedDataStatus = if (!quranDataStatus.havePages()) {
      val haveImages = fileManager.upgradeNonAudioFiles(
        quranDataStatus.portraitWidth,
        quranDataStatus.landscapeWidth,
        quranDataStatus.totalPages
      )
      quranDataStatus.copy(havePortrait = haveImages, haveLandscape = haveImages)
    } else {
      quranDataStatus
    }

    if (!updatedDataStatus.havePages()) {
      widthsToDelete.forEach { width ->
        // erase old width for the older set of pages
        fileManager.removeFilesForWidth(width) { it.replace("/kingfahd", "") }
      }
    }

    return updatedDataStatus
  }

  override fun processPatch(quranDataStatus: QuranDataStatus): QuranDataStatus {
    return quranDataStatus
  }

  companion object {
    private val widthsToDelete = intArrayOf(320, 480, 512, 800, 1024, 1260)
  }
}
