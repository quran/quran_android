package com.quran.data.page.provider.warsh.upgrade

import com.quran.common.upgrade.LocalDataUpgrade
import com.quran.data.core.QuranFileManager
import com.quran.data.model.QuranDataStatus
import dev.zacsweers.metro.Inject

class WarshUpgrade @Inject constructor(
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
        // erase old width
        fileManager.removeFilesForWidth(width) { it.replace("/tajweed", "") }
      }
    }
    return updatedDataStatus
  }

  override fun processPatch(quranDataStatus: QuranDataStatus): QuranDataStatus {
    if (quranDataStatus.patchParam == null) {
      // no patch needed, silently leave
      return quranDataStatus
    }

    // if we have a patch and couldn't handle the upgrade ourselves as per the above,
    // let's remove the search database so it gets re-copied from the directory
    // that the patch can upgrade it - this is because the Arabic database is stored
    // in the root directory and in the specific database directory for non-hafs qira'at
    // in other words, /sdcard/quran_android/databases/quran.ar.warsh.db gets there because,
    // whenever it doesn't exist, the logic copies it from /sdcard/quran_android/warsh/..
    //
    // this removal allows the patch upgrade to override this file.
    fileManager.removeOldArabicDatabase()
    return quranDataStatus
  }

  companion object {
    private val widthsToDelete = intArrayOf(1260)
  }
}
