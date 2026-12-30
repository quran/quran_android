package com.quran.data.page.provider.qaloon.upgrade

import android.content.Context
import com.quran.common.upgrade.PreferencesUpgrade
import com.quran.data.core.QuranFileManager
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.Settings
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.pageinfo.mapper.AyahMapper
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class QaloonPreferencesUpgrade @Inject constructor(
  private val settings: Settings,
  private val bookmarksDao: BookmarksDao,
  private val ayahMapper: AyahMapper,
  private val fileManager: QuranFileManager
) : PreferencesUpgrade {
  private val scope = MainScope()

  override fun upgrade(context: Context, from: Int, to: Int): Boolean {
    if (from <= 2140) {
      scope.launch {
        withContext(Dispatchers.IO) {
          settings.setAyahTextSize(settings.translationTextSize())
        }
      }
    }

    if (from <= 1510) {
      // remove the old Arabic database since the search text had tashkeel
      fileManager.removeOldArabicDatabase()

      scope.launch {
        withContext(Dispatchers.IO) {
          // remove the old gapped Hudhayfi audio files if they exist
          val gappedDirectoryToRemove = fileManager.audioFileDirectory() + "0"
          val file = File(gappedDirectoryToRemove)
          if (file.exists() && file.isDirectory) {
            file.deleteRecursively()
          }
        }
      }
    }

    return if (from <= 1400) {
      scope.launch(Dispatchers.Main.immediate) {
        // map the bookmarks from kufi to madani counting
        withContext(Dispatchers.IO) {
          val ayahBookmarks = bookmarksDao.bookmarks()
            // ignore page bookmarks, since pages remain as is
            .filter { !it.isPageBookmark() }

          val mappedAyahBookmarks = ayahBookmarks.map { it.toMadani() }
          val changes = ayahBookmarks.zip(mappedAyahBookmarks)
            .filter { (old, new) -> old.sura != new.sura || old.ayah != new.ayah }

          // replace any bookmark that changes due to kufi to madani mapping
          if (changes.isNotEmpty()) {
            val toRemove = changes.map { (old, _) -> old }
            bookmarksDao.removeBookmarks(toRemove)

            val changedSuraAyahs = changes.map { (_, new) ->
              SuraAyah(new.sura!!, new.ayah!!)
            }.toSet()

            // do not drop categories in edge case where 2 bookmarks map to the same target
            val map = mappedAyahBookmarks
              .groupBy { SuraAyah(it.sura!!, it.ayah!!) }
              .filterKeys { it in changedSuraAyahs }

            for (suraAyah in map.keys) {
              val bookmarks = map[suraAyah].orEmpty()
              bookmarksDao.replaceAyahBookmarkCollections(suraAyah, bookmarks.flatMap { it.tags }.toSet())
            }
          }

          // new pages already have the page number and info, so don't overlay
          settings.setShouldOverlayPageInfo(false)
          // write the updated version now.
          settings.setVersion(to)
        }
      }
      false
    } else {
      true
    }
  }

  private fun Bookmark.toMadani(): Bookmark {
    val currentSura = (sura ?: 1).coerceIn(1, 114)
    val currentAyah = ayah ?: 1
    val mappings = ayahMapper.reverseMapAyah(SuraAyah(currentSura, currentAyah))
    val (sura, ayah) = mappings.first()
    return copy(sura = sura, ayah = ayah)
  }
}
