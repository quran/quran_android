package com.quran.labs.androidquran.data

import android.app.SearchManager
import android.content.pm.ProviderInfo
import android.content.res.Configuration
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.fakes.FakeTranslationsDBAdapter
import com.quran.mobile.translation.model.LocalTranslation
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranDataProviderSearchTest {
  private lateinit var provider: QuranDataProvider
  private val translations = FakeTranslationsDBAdapter()
  private var databaseFile: File? = null

  @Before
  fun setUp() {
    provider = Robolectric.buildContentProvider(QuranDataProvider::class.java).create().get()
    // Initialize the provider's dependencies before replacing the translation catalog.
    query("")?.close()
    provider.translationsDBAdapter = translations
  }

  @After
  fun tearDown() {
    DatabaseHandler.clearDatabaseHandlerIfExists(DATABASE_NAME)
    databaseFile?.delete()
    provider.shutdown()
  }

  @Test
  fun `sura results and suggestions work without downloaded search databases`() {
    assertThat(provider.quranFileUtils.hasArabicSearchDatabase()).isFalse()
    for (text in listOf("kahf", "الكهف")) {
      requireNotNull(query(text)).use { cursor ->
        assertThat(cursor.count).isEqualTo(1)
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(cursor.getInt(1)).isEqualTo(18)
        assertThat(cursor.getInt(2)).isEqualTo(1)
      }
      requireNotNull(query(text, suggestions = true)).use { cursor ->
        assertThat(cursor.moveToFirst()).isTrue()
        val id = cursor.getInt(cursor.getColumnIndexOrThrow(SearchManager.SUGGEST_COLUMN_INTENT_DATA_ID))
        assertThat(QuranDataProvider.suraForSearchResultId(id)).isEqualTo(18)
      }
    }
  }

  @Test
  fun `short Arabic names appear in suggestions`() {
    requireNotNull(query("طه", suggestions = true)).use { cursor ->
      assertThat(cursor.moveToFirst()).isTrue()
      assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(20)
    }
  }

  @Test
  @Config(qualifiers = "ru")
  fun `localized Arabic and English names find the same sura`() {
    val queries = listOf("Бакара" to "Бакара", "البقرة" to "البَقَرَةِ", "baqarah" to "Al-Baqarah")
    for ((text, name) in queries) {
      for (suggestions in listOf(false, true)) {
        requireNotNull(query(text, suggestions)).use { cursor ->
          assertThat(cursor.count).isEqualTo(1)
          assertThat(cursor.moveToFirst()).isTrue()
          assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(2)
          assertThat(cursor.getString(if (suggestions) 1 else 3)).contains(name)
        }
      }
    }
  }

  @Test
  @Config(qualifiers = "en")
  fun `Arabic queries show Arabic sura names in an English UI`() {
    for (suggestions in listOf(false, true)) {
      requireNotNull(query("الكهف", suggestions)).use { cursor ->
        assertThat(cursor.count).isEqualTo(1)
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(18)
        assertThat(cursor.getString(if (suggestions) 1 else 3)).isEqualTo("سُورَةُ الكَهۡفِ")
      }
    }
  }

  @Test
  @Config(qualifiers = "fr")
  fun `names matching multiple languages use the current locale`() {
    val context = requireNotNull(provider.context)
    val expectedName = provider.quranDisplayData.getSuraName(context, 1, true)
    for (suggestions in listOf(false, true)) {
      requireNotNull(query("fatih", suggestions)).use { cursor ->
        assertThat(cursor.count).isEqualTo(1)
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(1)
        assertThat(cursor.getString(if (suggestions) 1 else 3)).isEqualTo(expectedName)
      }
    }
  }

  @Test
  @Config(qualifiers = "ug")
  fun `complete Uyghur names find their sura in results and suggestions`() {
    for (suggestions in listOf(false, true)) {
      requireNotNull(query("نۇھ", suggestions)).use { cursor ->
        assertThat(cursor.count).isEqualTo(1)
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(71)
        assertThat(cursor.getString(if (suggestions) 1 else 3)).contains("نۇھ")
      }
    }
  }

  @Test
  @Config(sdk = [32], qualifiers = "en")
  fun `sura titles follow the query and metadata follows the app locale before Android 13`() {
    // Give the provider its own English resources, independent of the activity's locale.
    val context = requireNotNull(provider.context)
    val configuration = Configuration(context.resources.configuration).apply {
      setLocale(Locale.ENGLISH)
    }
    provider.shutdown()
    provider = QuranDataProvider().apply {
      attachInfo(context.createConfigurationContext(configuration), ProviderInfo().apply {
        authority = QuranDataProvider.SEARCH_URI.authority
      })
    }
    query("")?.close()
    provider.translationsDBAdapter = translations

    val originalLocales = AppCompatDelegate.getApplicationLocales()
    try {
      AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("ar-EG"))
      Robolectric.buildActivity(SearchActivity::class.java).use { controller ->
        val activity = controller.create().get()
        assertThat(provider.context!!.resources.configuration.locales[0].language).isEqualTo("en")
        assertThat(activity.resources.configuration.locales[0].language).isEqualTo("ar")
        val label = "Surah Al-Kahf"
        for (suggestions in listOf(false, true)) {
          requireNotNull(query("kahf", suggestions)).use { cursor ->
            assertThat(cursor.moveToFirst()).isTrue()
            val textColumn = if (suggestions) {
              cursor.getColumnIndexOrThrow(SearchManager.SUGGEST_COLUMN_TEXT_1)
            } else {
              3
            }
            assertThat(cursor.getString(textColumn)).isEqualTo(label)
            if (suggestions) {
              val metadataColumn = cursor.getColumnIndexOrThrow(SearchManager.SUGGEST_COLUMN_TEXT_2)
              assertThat(cursor.getString(metadataColumn))
                .isEqualTo(provider.quranDisplayData.getSuraListMetaString(activity, 18))
            }
          }
        }
      }
    } finally {
      AppCompatDelegate.setApplicationLocales(originalLocales)
    }
  }

  @Test
  fun `sura matches precede verse matches in results and suggestions`() {
    installTranslation()
    for (suggestions in listOf(false, true)) {
      requireNotNull(query("kahf", suggestions)).use { cursor ->
        assertThat(cursor.count).isEqualTo(2)
        assertThat(cursor.moveToFirst()).isTrue()
        assertThat(QuranDataProvider.suraForSearchResultId(cursor.getInt(0))).isEqualTo(18)
        assertThat(cursor.moveToNext()).isTrue()
        assertThat(cursor.getInt(0)).isEqualTo(1)
        if (!suggestions) {
          assertThat(cursor.getInt(1)).isEqualTo(1)
          assertThat(cursor.getInt(2)).isEqualTo(1)
          assertThat(cursor.getString(3)).isEqualTo("A verse mentioning kahf")
        }
      }
    }
  }

  @Test
  fun `ordinary verse searches keep their existing result`() {
    installTranslation()
    requireNotNull(query("mentioning")).use { cursor ->
      assertThat(cursor.count).isEqualTo(1)
      assertThat(cursor.moveToFirst()).isTrue()
      assertThat(cursor.getInt(0)).isEqualTo(1)
      assertThat(cursor.getString(3)).isEqualTo("A verse mentioning kahf")
    }
  }

  @Test
  fun `limited sura suggestions retain the full results shortcut`() {
    requireNotNull(query("al", suggestions = true)).use { cursor ->
      assertThat(cursor.count).isEqualTo(6)
      cursor.moveToLast()
      assertThat(cursor.getInt(0)).isEqualTo(-1)
    }
  }

  @Test
  fun `invalid IDs and the full results shortcut do not identify suras`() {
    for (id in listOf(Int.MIN_VALUE, -116, -1, 0, 1)) {
      assertThat(QuranDataProvider.suraForSearchResultId(id)).isNull()
    }
    assertThat(QuranDataProvider.suraForSearchResultId(-2)).isEqualTo(1)
    assertThat(QuranDataProvider.suraForSearchResultId(-115)).isEqualTo(114)
  }

  private fun query(text: String, suggestions: Boolean = false): Cursor? {
    val uri = if (suggestions) {
      Uri.Builder().scheme("content").authority(QuranDataProvider.SEARCH_URI.authority)
        .appendPath(SearchManager.SUGGEST_URI_PATH_QUERY).build()
    } else {
      QuranDataProvider.SEARCH_URI
    }
    return provider.query(uri, null, null, arrayOf(text), null)
  }

  private fun installTranslation() {
    val directory = provider.quranFileUtils.getQuranDatabaseDirectory().apply { mkdirs() }
    val file = File(directory, DATABASE_NAME)
    databaseFile = file
    SQLiteDatabase.openOrCreateDatabase(file, null).use { database ->
      database.execSQL("CREATE TABLE verses (sura INTEGER, ayah INTEGER, text TEXT)")
      database.execSQL("CREATE TABLE properties (property TEXT, schema_version INTEGER)")
      database.execSQL("INSERT INTO verses VALUES (1, 1, 'A verse mentioning kahf')")
    }
    translations.addTranslation(LocalTranslation(filename = DATABASE_NAME, languageCode = "en"))
  }

  companion object {
    private const val DATABASE_NAME = "sura_search_test.db"
  }
}
