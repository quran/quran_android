package com.quran.labs.androidquran.model.translation

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.QuranFileConstants
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ArabicDatabaseUtilsTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  private val quranFileUtils: QuranFileUtils by lazy {
    val fakePageProvider = FakePageProvider()
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val pageSizeCalculator = fakePageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    val quranScreenInfo = QuranScreenInfo(context, display, pageSizeCalculator)
    QuranFileUtils(context, fakePageProvider, quranScreenInfo)
  }

  @Test
  fun `Uthmani reads strip only the prefixed basmallah and sharing keeps its full text`() = runTest {
    val source = ArabicDatabaseUtils(context, QuranInfo(MadaniDataSource()), quranFileUtils)
    val directory = quranFileUtils.getQuranDatabaseDirectory().apply { mkdirs() }
    val file = File(directory, QuranFileConstants.ARABIC_DATABASE)
    val arabicTable = DatabaseHandler.ARABIC_TEXT_TABLE
    val shareTable = DatabaseHandler.SHARE_TEXT_TABLE
    val basmallah = ArabicDatabaseUtils.AR_BASMALLAH
    val fatiha = ArabicDatabaseUtils.AR_BASMALLAH_IN_TEXT
    val verse = "uthmani one two three four"
    val opening = if (QuranFileConstants.ARABIC_SHARE_TEXT_HAS_BASMALLAH) "$fatiha $verse" else verse
    try {
      SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
        database.execSQL("CREATE TABLE properties (property TEXT, value INTEGER)")
        database.execSQL("CREATE TABLE $arabicTable (sura INTEGER, ayah INTEGER, text TEXT)")
        database.execSQL("CREATE TABLE $shareTable (sura INTEGER, ayah INTEGER, text TEXT)")
        val rows = "(rowid, sura, ayah, text) VALUES (1, 1, 1, ?), (8, 2, 1, ?)"
        database.execSQL("INSERT INTO $arabicTable $rows", arrayOf(fatiha, opening))
        database.execSQL("INSERT INTO $shareTable $rows", arrayOf(basmallah, "$basmallah share"))
      }

      val first = SuraAyah(1, 1)
      val second = SuraAyah(2, 1)
      val requested = setOf(second, first, SuraAyah(1, 8), SuraAyah(2, 2))
      assertThat(source.getUthmaniVerses(first, second)).containsExactly(
        QuranText(1, 1, fatiha), QuranText(2, 1, verse)
      ).inOrder()
      assertThat(source.getUthmaniVerses(requested)).containsExactly(first, fatiha, second, verse)
      assertThat(source.getAyahTextForAyat(listOf(1, 8))).containsExactly(
        1, fatiha, 8, "uthmani one two three"
      )

      val usesShareTable = QuranFileConstants.ARABIC_SHARE_TABLE == shareTable
      val sharedFirst = if (usesShareTable) basmallah else fatiha
      val sharedSecond = when {
        usesShareTable -> "$basmallah share"
        QuranFileConstants.ARABIC_SHARE_TEXT_HAS_BASMALLAH -> opening
        else -> "$basmallah $verse"
      }
      assertThat(source.getSharedVerses(first, second)).containsExactly(
        QuranText(1, 1, sharedFirst), QuranText(2, 1, sharedSecond)
      ).inOrder()
    } finally {
      DatabaseHandler.clearDatabaseHandlerIfExists(file.name)
      file.delete()
    }
  }

  @Test
  fun `Uthmani reads return empty results without opening a missing database`() = runTest {
    val source = object : ArabicDatabaseUtils(context, QuranInfo(MadaniDataSource()), quranFileUtils) {
      override fun getArabicDatabaseHandler(): DatabaseHandler? = throw AssertionError("Missing database opened")
    }
    val first = SuraAyah(1, 1)
    assertThat(source.getUthmaniVerses(first, first)).isEmpty()
    assertThat(source.getUthmaniVerses(setOf(first))).isEmpty()
  }

  @Test
  fun `Uthmani batch reads full verses beyond the SQLite argument limit without aliasing absent ayat`() = runTest {
    val info = QuranInfo(MadaniDataSource())
    val source = ArabicDatabaseUtils(context, info, quranFileUtils)
    val directory = quranFileUtils.getQuranDatabaseDirectory().apply { mkdirs() }
    val file = File(directory, QuranFileConstants.ARABIC_DATABASE)
    val table = DatabaseHandler.ARABIC_TEXT_TABLE
    val last = info.getSuraAyahFromAyahId(1200)
    try {
      SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
        database.execSQL("CREATE TABLE $table (sura INTEGER, ayah INTEGER, text TEXT)")
        database.execSQL("CREATE TABLE properties (property TEXT, value INTEGER)")
        val insert = "INSERT INTO $table (rowid, sura, ayah, text) VALUES"
        database.execSQL("$insert (8, 2, 1, 'first verse')")
        database.execSQL("$insert (1200, ${last.sura}, ${last.ayah}, 'one two three four five')")
      }
      val requested = (1..1200).mapTo(mutableSetOf(), info::getSuraAyahFromAyahId)
      requested += SuraAyah(1, 8)
      requested += SuraAyah(115, 1)
      val first = SuraAyah(2, 1)
      assertThat(source.getUthmaniVerses(requested)).containsExactly(
        first, "first verse",
        last, "one two three four five"
      )
    } finally {
      DatabaseHandler.clearDatabaseHandlerIfExists(file.name)
      file.delete()
    }
  }

  @Test
  fun testHydrateAyahText() {
    val arabicDatabaseUtils = getArabicDatabaseUtils()

    val bookmarks = mutableListOf(
      Bookmark("bookmark-1", 1, 1, 1),
      Bookmark("bookmark-2", null, null, 3),
      Bookmark("bookmark-3", 114, 6, 604),
    )

    val result = arabicDatabaseUtils.hydrateAyahText(bookmarks)
    assertThat(result).hasSize(3)

    assertThat(result[0].ayahText).isNotEmpty()
    assertThat(result[1].ayahText).isNull()
    assertThat(result[2].ayahText).isNotEmpty()

    assertThat(result).isNotSameInstanceAs(bookmarks)
  }

  @Test
  fun testHydrateAyahTextEmpty() {
    val arabicDatabaseUtils = getArabicDatabaseUtils()

    val bookmarks = mutableListOf(Bookmark("bookmark-1", null, null, 3))

    val result = arabicDatabaseUtils.hydrateAyahText(bookmarks)
    assertThat(result).hasSize(1)
    assertThat(result[0].ayahText).isNull()
    assertThat(result).isSameInstanceAs(bookmarks)
  }

  private fun getArabicDatabaseUtils(): ArabicDatabaseUtils {
    return object : ArabicDatabaseUtils(context,
      QuranInfo(MadaniDataSource()),
      quranFileUtils) {

      // safe: getAyahTextForAyat() is also overridden, so the handler is never called
      override fun getArabicDatabaseHandler(): DatabaseHandler? = null

      override fun getAyahTextForAyat(ayat: List<Int>): Map<Int, String> {
        return ayat.map { ayahId -> ayahId to "verse $ayahId" }.toMap()
      }
    }
  }

  @Test
  fun testGetFirstFewWordsFromAyah() {
    val total = ArabicDatabaseUtils.NUMBER_OF_WORDS
    for (i in 1 until total) {
      val text = makeText(i)
      assertThat(ArabicDatabaseUtils.getFirstFewWordsFromAyah(4, 1, text)).isSameInstanceAs(text)
    }

    val veryLongString = makeText(100)
    assertThat(ArabicDatabaseUtils.getFirstFewWordsFromAyah(4, 1, veryLongString))
      .isEqualTo(makeText(4))
  }

  private fun makeText(words: Int): String {
    return (0 until words).joinToString(" ") { "word$it" }
  }

  @Test
  fun testGetAyahWithoutBasmallah() {
    val basmallah = ArabicDatabaseUtils.AR_BASMALLAH

    val original = "$basmallah first ayah"
    assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(1, 1, original)).isSameInstanceAs(original)
    assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(9, 1, original)).isSameInstanceAs(original)
    assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(4, 4, original)).isSameInstanceAs(original)

    assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(4, 1, original)).isEqualTo("first ayah")
    assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(4, 1, "first ayah")).isEqualTo("first ayah")
  }

  @Test
  fun `the basmallah spelled with a shadda before suras 95 and 97 is removed`() {
    val basmallah = "\u0628\u0651\u0650سۡمِ ٱللَّهِ ٱلرَّحۡمَـٰنِ ٱلرَّحِیمِ"
    for (sura in listOf(95, 97)) {
      val text = "$basmallah one two three four five"
      assertThat(ArabicDatabaseUtils.getAyahWithoutBasmallah(sura, 1, text)).isEqualTo("one two three four five")
      assertThat(ArabicDatabaseUtils.getFirstFewWordsFromAyah(sura, 1, text)).isEqualTo("one two three four")
    }
  }

}
