package com.quran.labs.androidquran.model.translation

import android.content.Context
import android.database.Cursor
import androidx.annotation.VisibleForTesting
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.source.ArabicShareTextSource
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.data.QuranDataProvider
import com.quran.labs.androidquran.data.QuranFileConstants
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.database.DatabaseHandler.Companion.getDatabaseHandler
import com.quran.labs.androidquran.database.DatabaseUtils.closeCursor
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import dev.zacsweers.metro.binding
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@ContributesBinding(AppScope::class, binding = binding<ArabicShareTextSource>())
@ContributesBinding(AppScope::class, binding = binding<UthmaniAyahTextSource>())
@SingleIn(AppScope::class)
open class ArabicDatabaseUtils @Inject internal constructor(
  @param:ApplicationContext private val appContext: Context,
  private val quranInfo: QuranInfo,
  private val quranFileUtils: QuranFileUtils
) : ArabicShareTextSource, UthmaniAyahTextSource {
  private enum class VerseFormat(val table: String) {
    SHARE(QuranFileConstants.ARABIC_SHARE_TABLE),
    UTHMANI(DatabaseHandler.ARABIC_TEXT_TABLE)
  }

  private var arabicDatabaseHandler: DatabaseHandler? = null

  // open only for testing
  @VisibleForTesting
  internal open fun getArabicDatabaseHandler(): DatabaseHandler? {
    if (arabicDatabaseHandler == null) {
      try {
        arabicDatabaseHandler = getDatabaseHandler(
          appContext.applicationContext, QuranDataProvider.QURAN_ARABIC_DATABASE, quranFileUtils
        )
      } catch (e: Exception) {
        // ignore
      }
    }
    return arabicDatabaseHandler
  }

  override suspend fun hasArabicSearchDatabase(): Boolean = withContext(Dispatchers.IO) {
    quranFileUtils.hasArabicSearchDatabase()
  }

  override suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah): List<QuranText> = withContext(Dispatchers.IO) {
    queryVerses(start, end, VerseFormat.SHARE)
  }

  override suspend fun getSharedVerses(ayahs: Set<SuraAyah>): Map<SuraAyah, String> = withContext(Dispatchers.IO) {
    queryVerses(ayahs, VerseFormat.SHARE)
  }

  override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText> =
    withContext(Dispatchers.IO) {
      if (!quranFileUtils.hasArabicSearchDatabase()) return@withContext emptyList()
      queryVerses(start, end, VerseFormat.UTHMANI)
    }

  override suspend fun getUthmaniVerses(ayahs: Set<SuraAyah>): Map<SuraAyah, String> =
    withContext(Dispatchers.IO) {
      if (!quranFileUtils.hasArabicSearchDatabase()) return@withContext emptyMap()
      queryVerses(ayahs, VerseFormat.UTHMANI)
    }

  private fun queryVerses(ayahs: Set<SuraAyah>, format: VerseFormat): Map<SuraAyah, String> {
    // An ayah past the end of a sura would otherwise use an id in the next sura.
    val ids = ayahs.filter { it.ayah in 1..quranInfo.getNumberOfAyahs(it.sura) }.map { it.id(quranInfo) }
    if (ids.isEmpty()) return emptyMap()
    val handler = getArabicDatabaseHandler() ?: return emptyMap()
    return buildMap {
      for (batch in ids.chunked(900)) {
        handler.getVersesByIds(batch, format.table)?.use { cursor ->
          while (cursor.moveToNext()) {
            val verse = cursor.verse(format)
            val key = SuraAyah(verse.sura, verse.ayah)
            if (key in ayahs) put(key, verse.text)
          }
        }
      }
    }
  }

  fun getVerses(start: SuraAyah, end: SuraAyah): Single<List<QuranText>> =
    Single.fromCallable { queryVerses(start, end, VerseFormat.SHARE) }.subscribeOn(Schedulers.io())

  private fun queryVerses(start: SuraAyah, end: SuraAyah, format: VerseFormat): List<QuranText> {
    val verses: MutableList<QuranText> = ArrayList()
    var cursor: Cursor? = null
    try {
      val arabicDatabaseHandler = getArabicDatabaseHandler()
      cursor = arabicDatabaseHandler?.getVerses(
        start.sura, start.ayah,
        end.sura, end.ayah, format.table
      )
      while (cursor?.moveToNext() == true) {
        verses.add(cursor.verse(format))
      }
    } catch (e: Exception) {
      // no op
    } finally {
      closeCursor(cursor)
    }
    return verses
  }

  private fun Cursor.verse(format: VerseFormat): QuranText {
    val sura = getInt(1)
    val ayah = getInt(2)
    if (format == VerseFormat.UTHMANI) {
      return QuranText(sura, ayah, getAyahWithoutBasmallah(sura, ayah, getString(3)))
    }
    val prefix = if (!QuranFileConstants.ARABIC_SHARE_TEXT_HAS_BASMALLAH && ayah == 1 && sura != 9 && sura != 1) {
      "$AR_BASMALLAH "
    } else {
      ""
    }
    return QuranText(sura, ayah, prefix + getString(3))
  }

  fun hydrateAyahText(bookmarks: MutableList<Bookmark>): List<Bookmark> {
    val ayahIds = bookmarks.filter { !it.isPageBookmark() }
      .map { quranInfo.getAyahId(it.sura!!, it.ayah!!) }

    return if (ayahIds.isEmpty()) bookmarks else mergeBookmarksWithAyahText(
      bookmarks,
      getAyahTextForAyat(ayahIds)
    )
  }

  fun getAyahTextForSuraAyahs(suraAyahs: Collection<SuraAyah>): Map<SuraAyah, String> {
    val suraAyahsById = suraAyahs.associateBy { suraAyah ->
      quranInfo.getAyahId(suraAyah.sura, suraAyah.ayah)
    }
    return if (suraAyahsById.isEmpty()) {
      emptyMap()
    } else {
      getAyahTextForAyat(suraAyahsById.keys.toList())
        .mapNotNull { (ayahId, text) ->
          suraAyahsById[ayahId]?.let { suraAyah -> suraAyah to text }
        }
        .toMap()
    }
  }

  open fun getAyahTextForAyat(ayat: List<Int>): Map<Int, String> {
    val result: MutableMap<Int, String> = HashMap(ayat.size)
    val arabicDatabaseHandler = getArabicDatabaseHandler()
    if (arabicDatabaseHandler != null) {
      var cursor: Cursor? = null
      try {
        cursor = arabicDatabaseHandler.getVersesByIds(ayat, QuranFileConstants.ARABIC_SHARE_TABLE)
        while (cursor!!.moveToNext()) {
          val id = cursor.getInt(0)
          val sura = cursor.getInt(1)
          val ayah = cursor.getInt(2)
          val text = cursor.getString(3)
          result[id] =
            getFirstFewWordsFromAyah(sura, ayah, text)
        }
      } finally {
        closeCursor(cursor)
      }
    }
    return result
  }

  private fun mergeBookmarksWithAyahText(
    bookmarks: MutableList<Bookmark>, ayahMap: Map<Int, String>
  ): List<Bookmark> {
    val result: MutableList<Bookmark>
    if (ayahMap.isEmpty()) {
      result = bookmarks
    } else {
      result = ArrayList(bookmarks.size)
      var i = 0
      val bookmarksSize = bookmarks.size
      while (i < bookmarksSize) {
        val bookmark = bookmarks[i]
        var toAdd: Bookmark
        if (bookmark.isPageBookmark()) {
          toAdd = bookmark
        } else {
          val ayahText = ayahMap[quranInfo.getAyahId(
            bookmark.sura!!,
            bookmark.ayah!!
          )]
          toAdd = if (ayahText == null) bookmark else bookmark.withAyahText(ayahText)
        }
        result.add(toAdd)
        i++
      }
    }
    return result
  }

  companion object {
    const val AR_BASMALLAH: String = com.quran.data.core.AR_BASMALLAH
    const val AR_BASMALLAH_IN_TEXT: String = com.quran.data.core.AR_BASMALLAH_IN_TEXT

    @VisibleForTesting
    const val NUMBER_OF_WORDS: Int = 4

    fun getFirstFewWordsFromAyah(sura: Int, ayah: Int, text: String): String {
      val ayahText = getAyahWithoutBasmallah(sura, ayah, text)
      var start = 0
      var i = 0
      while (i < NUMBER_OF_WORDS && start > -1) {
        start = ayahText.indexOf(' ', start + 1)
        i++
      }
      return if (start > 0) ayahText.substring(0, start) else ayahText
    }

    fun getAyahWithoutBasmallah(sura: Int, ayah: Int, ayahText: String): String =
      com.quran.data.core.getAyahWithoutBasmallah(sura, ayah, ayahText)
  }
}
