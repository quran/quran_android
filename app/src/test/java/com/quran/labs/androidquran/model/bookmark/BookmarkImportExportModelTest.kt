package com.quran.labs.androidquran.model.bookmark

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.BackupReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.labs.BaseTestExtension
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.importdata.BookmarkBackupImportNormalizer
import com.quran.mobile.bookmark.importdata.MobileSyncImportData
import com.quran.mobile.bookmark.importdata.MobileSyncImportReadingBookmark
import com.quran.mobile.bookmark.importdata.MobileSyncImportResult
import com.quran.mobile.bookmark.importdata.MobileSyncImporter
import com.quran.mobile.bookmark.importdata.toPersistenceImportData
import com.quran.mobile.bookmark.model.ReadingBookmarkPageMapper
import com.quran.mobile.bookmark.time.DefaultMobileSyncTimestampProvider
import io.reactivex.rxjava3.observers.TestObserver
import kotlinx.coroutines.test.runTest
import okio.Buffer
import okio.buffer
import okio.source
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.IOException
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkImportExportModelTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private lateinit var bookmarksDao: FakeBookmarksDao
  private lateinit var recentPagesDao: FakeRecentPagesDao
  private lateinit var readingBookmarksDao: FakeReadingBookmarksDao
  private lateinit var settings: FakeSettings
  private lateinit var quranInfo: QuranInfo
  private lateinit var mobileSyncImporter: FakeMobileSyncImporter
  private lateinit var bookmarkImportExportModel: BookmarkImportExportModel

  @Before
  fun setUp() {
    bookmarksDao = FakeBookmarksDao()
    recentPagesDao = FakeRecentPagesDao()
    readingBookmarksDao = FakeReadingBookmarksDao()
    settings = FakeSettings()
    quranInfo = QuranInfo(MadaniDataSource())
    mobileSyncImporter = FakeMobileSyncImporter()
    clearFileProviderCache()
    val pageMapper = ReadingBookmarkPageMapper(
      settings = settings,
      pageProviders = mapOf("madani" to FakePageProvider()),
      fallbackPageType = "madani"
    )
    bookmarkImportExportModel = BookmarkImportExportModel(
      context,
      BookmarkJsonModel(),
      bookmarksDao,
      recentPagesDao,
      readingBookmarksDao,
      pageMapper,
      BookmarkBackupImportNormalizer(
        pageMapper,
        DefaultMobileSyncTimestampProvider()
      ),
      mobileSyncImporter
    )
  }

  /**
   * FileProvider caches path strategies in a static map keyed by authority. When Robolectric
   * runs multiple export tests in sequence, each test gets a different external-files temp
   * directory, but the cached strategy still points to the first test's directory. Clearing
   * the cache before each test forces FileProvider to re-initialize with the current directory.
   */
  private fun clearFileProviderCache() {
    try {
      val cacheField = FileProvider::class.java.getDeclaredField("sCache")
      cacheField.isAccessible = true
      @Suppress("UNCHECKED_CAST")
      val cache = cacheField.get(null) as? MutableMap<*, *>
      cache?.clear()
    } catch (_: Exception) {
      // If the field is renamed in a future AndroidX version the tests will still run;
      // they may fail for a different reason, at which point this helper needs updating.
    }
  }

  @Test
  fun testReadBookmarks() {
    val buffer = Buffer().writeUtf8(TAGS_JSON)
    val testObserver = TestObserver<BookmarkData>()
    bookmarkImportExportModel.readBookmarks(buffer)
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)
    testObserver.assertValueCount(1)
    testObserver.assertNoErrors()
    assertThat(testObserver.values()[0].readingBookmarks).isEmpty()
    assertThat(testObserver.values()[0].tags.map { tag -> tag.id })
      .containsExactly("1", "2", "3")
  }

  @Test
  fun testReadInvalidBookmarks() {
    val testObserver = TestObserver<BookmarkData>()

    val source = Buffer()
    source.writeUtf8(")")

    bookmarkImportExportModel.readBookmarks(source)
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)
    testObserver.assertValueCount(0)
    testObserver.assertError(IOException::class.java)
  }

  @Test
  fun testExportBookmarksWithDataProducesUri() {
    val ayahBookmark = Bookmark("1", 2, 255, 50, System.currentTimeMillis() / 1000)
    bookmarksDao.setTags(
      listOf(
        Tag("1", "Export Tag"),
        Tag("2", "Another Tag")
      )
    )
    bookmarksDao.setBookmarks(
      listOf(
        ayahBookmark,
        Bookmark("2", null, null, 51, System.currentTimeMillis())
      )
    )
    recentPagesDao.setRecentPages(
      listOf(
        RecentPage(50, Instant.fromEpochSeconds(1000)),
        RecentPage(51, Instant.fromEpochSeconds(900))
      )
    )
    readingBookmarksDao.setReadingBookmark(
      PageReadingBookmark(ReadingBookmarkType.ORANGE, 42, Instant.fromEpochSeconds(1234))
    )

    val testObserver = TestObserver<Uri>()
    bookmarkImportExportModel.exportBookmarksObservable()
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)

    testObserver.assertNoErrors()
    testObserver.assertValueCount(1)
    assertThat(testObserver.values()[0]).isNotNull()

    val exportedData = BookmarkJsonModel().fromJson(backupFile().source().buffer())
    assertThat(exportedData.bookmarks).containsExactly(ayahBookmark.copy(isFavorite = true))
    assertThat(exportedData.recentPages)
      .containsExactly(
        RecentPage(50, Instant.fromEpochSeconds(1000)),
        RecentPage(51, Instant.fromEpochSeconds(900))
      )
      .inOrder()
    assertThat(exportedData.pageType).isEqualTo("madani")
    assertThat(exportedData.readingBookmarks).containsExactly(
      BackupReadingBookmark(
        slot = ReadingBookmarkType.ORANGE,
        type = BackupReadingBookmark.TYPE_PAGE,
        page = 42,
        timestamp = Instant.fromEpochSeconds(1234)
      )
    )
  }

  @Test
  fun jsonRoundTripPreservesFavoritesAndCustomCollections() = runTest {
    val favorites = bookmarksDao.tags().single { it.isDefault }.id
    val study = bookmarksDao.addTag("Study")
    bookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 1), setOf(study))
    bookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 2), setOf(favorites))
    bookmarksDao.replaceAyahBookmarkCollections(SuraAyah(2, 3), setOf(favorites, study))

    bookmarkImportExportModel.exportBookmarksObservable().blockingGet()
    val backup = backupFile().source().buffer().use { source ->
      bookmarkImportExportModel.readBookmarks(source).blockingGet()
    }
    assertThat(backup.tags.map { it.id }).containsExactly(study)
    assertThat(backup.bookmarks.flatMap { it.tags }).containsExactly(study, study)
    assertThat(backup.bookmarks.associate { it.ayah to it.isFavorite })
      .containsExactly(1, false, 2, true, 3, true)

    importData(backup)

    val memberships = importedData().toPersistenceImportData(context).collectionBookmarks
    assertThat(memberships.map { it.ayah to it.collectionName })
      .containsExactly(1 to "Study", 2 to "Favorites", 3 to "Favorites", 3 to "Study")
  }

  @Test
  fun jsonRoundTripKeepsWhenAnAyahJoinedEachCollection() = runTest {
    val favorites = bookmarksDao.tags().single { it.isDefault }.id
    bookmarksDao.setTags(listOf(Tag("7", "Duas"), Tag("8", "Study")))
    bookmarksDao.setBookmarks(
      listOf(
        Bookmark("2:201", 2, 201, 31, 1_000L, listOf("7", "8")),
        Bookmark("2:255", 2, 255, 42, 5_000L, listOf("7"))
      )
    )
    bookmarksDao.setAddedDate("2:201", "7", 2_000L)
    bookmarksDao.setAddedDate("2:201", favorites, 3_000L)

    bookmarkImportExportModel.exportBookmarksObservable().blockingGet()
    val backup = backupFile().source().buffer().use { source ->
      bookmarkImportExportModel.readBookmarks(source).blockingGet()
    }
    val exported = backup.bookmarks.associateBy { it.ayah }
    assertThat(exported.getValue(201).tagTimestamps).containsExactly("7", 2_000L)
    assertThat(exported.getValue(201).favoriteTimestamp).isEqualTo(3_000L)
    assertThat(exported.getValue(255).tagTimestamps).isNull()
    assertThat(exported.getValue(255).favoriteTimestamp).isNull()

    importData(backup)

    val memberships = importedData().toPersistenceImportData(context).collectionBookmarks
    assertThat(memberships.map { Triple(it.ayah, it.collectionName, it.lastUpdated.epochSeconds) })
      .containsExactly(
        Triple(201, "Favorites", 3_000L),
        Triple(201, "Duas", 2_000L),
        Triple(201, "Study", 1_000L),
        Triple(255, "Favorites", 5_000L),
        Triple(255, "Duas", 5_000L)
      )
  }

  @Test
  fun legacyJsonRestoresTaggedAndUntaggedAyahsToFavorites() {
    // v3.6.5 exports used numeric IDs and had no collection metadata or Favorites flag.
    val json = """
      {
        "tags": [{"id":7,"name":"Study"}],
        "bookmarks": [
          {"id":1,"sura":2,"ayah":1,"page":2,"timestamp":1700000000,"tags":[7]},
          {"id":2,"sura":2,"ayah":2,"page":2,"timestamp":1700000001,"tags":[]}
        ],
        "recentPages": []
      }
    """.trimIndent()
    val backup = bookmarkImportExportModel.readBookmarks(Buffer().writeUtf8(json)).blockingGet()

    importData(backup)

    val memberships = importedData().toPersistenceImportData(context).collectionBookmarks
    assertThat(memberships.map { Triple(it.ayah, it.collectionName, it.lastUpdated.epochSeconds) })
      .containsExactly(
        Triple(1, "Favorites", 1_700_000_000L),
        Triple(1, "Study", 1_700_000_000L),
        Triple(2, "Favorites", 1_700_000_001L)
      )
  }

  @Test
  fun testExportBookmarksNumbersBookmarkIdsForOlderVersions() {
    // mobile-sync ids are "sura:ayah"; older app versions restore backup ids as numbers
    bookmarksDao.setTags(listOf(Tag("7", "Export Tag")))
    bookmarksDao.setBookmarks(
      listOf(
        Bookmark("2:255", 2, 255, 42, 2_000L, listOf("7")),
        Bookmark("1:1", 1, 1, 1, 1_000L)
      )
    )

    val testObserver = TestObserver<Uri>()
    bookmarkImportExportModel.exportBookmarksObservable()
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)
    testObserver.assertNoErrors()

    val json = backupFile().readText()
    assertThat(json).doesNotContain("2:255")
    val exportedData = BookmarkJsonModel().fromJson(Buffer().writeUtf8(json))
    assertThat(exportedData.bookmarks.map { bookmark -> bookmark.id.toLongOrNull() })
      .containsNoneOf(null, 0L)
    assertThat(exportedData.bookmarks.map { bookmark -> bookmark.id }.toSet()).hasSize(2)
    assertThat(
      exportedData.bookmarks.map { bookmark -> Triple(bookmark.sura, bookmark.ayah, bookmark.tags) }
    ).containsExactly(Triple(2, 255, listOf("7")), Triple(1, 1, emptyList<String>()))
  }

  @Test
  fun testExportBookmarksWithAyahReadingBookmarkIncludesResolvedPage() {
    val sura = 2
    val ayah = 255
    val page = quranInfo.getPageFromSuraAyah(sura, ayah)
    readingBookmarksDao.setReadingBookmark(
      AyahReadingBookmark(ReadingBookmarkType.ORANGE, sura, ayah, Instant.fromEpochSeconds(1234))
    )

    val testObserver = TestObserver<Uri>()
    bookmarkImportExportModel.exportBookmarksObservable()
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)

    testObserver.assertNoErrors()
    testObserver.assertValueCount(1)

    val exportedData = BookmarkJsonModel().fromJson(backupFile().source().buffer())
    assertThat(exportedData.readingBookmarks).containsExactly(
      BackupReadingBookmark(
        slot = ReadingBookmarkType.ORANGE,
        type = BackupReadingBookmark.TYPE_AYAH,
        sura = sura,
        ayah = ayah,
        page = page,
        timestamp = Instant.fromEpochSeconds(1234)
      )
    )
  }

  @Test
  fun testExportBookmarksCsvWithDataProducesUri() {
    bookmarksDao.setTags(listOf(Tag("1", "CSV Tag")))
    bookmarksDao.setBookmarks(
      listOf(Bookmark("1", 1, 1, 1, 1_700_000_000L, tags = listOf("1")))
    )
    recentPagesDao.setRecentPages(listOf(RecentPage(12, Instant.fromEpochMilliseconds(1_700_000_000_123L))))
    readingBookmarksDao.setReadingBookmark(
      PageReadingBookmark(ReadingBookmarkType.ORANGE, 12, Instant.fromEpochMilliseconds(1_699_999_999_456L))
    )

    val testObserver = TestObserver<Uri>()
    bookmarkImportExportModel.exportBookmarksCSVObservable()
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)

    testObserver.assertNoErrors()
    testObserver.assertValueCount(1)
    assertThat(testObserver.values()[0]).isNotNull()
    assertThat(csvBackupFile().readText()).isEqualTo(
      "type, sura, ayah, page, timestamp, tags, slot \n" +
        "bookmark, 1, 1, 1, 1700000000, CSV Tag, \n" +
        "recent,,, 12, 1700000000,, \n" +
        "reading_bookmark, null, null, 12, 1699999999,, ORANGE \n"
    )
  }

  @Test
  fun testExportBookmarksCsvWithAyahReadingBookmarkIncludesResolvedPage() {
    val sura = 2
    val ayah = 255
    val page = quranInfo.getPageFromSuraAyah(sura, ayah)
    readingBookmarksDao.setReadingBookmark(
      AyahReadingBookmark(ReadingBookmarkType.ORANGE, sura, ayah, Instant.fromEpochSeconds(999))
    )

    val testObserver = TestObserver<Uri>()
    bookmarkImportExportModel.exportBookmarksCSVObservable()
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)

    testObserver.assertNoErrors()
    testObserver.assertValueCount(1)
    assertThat(csvBackupFile().readText()).isEqualTo(
      "type, sura, ayah, page, timestamp, tags, slot \n" +
        "reading_bookmark, 2, 255, $page, 999,, ORANGE \n"
    )
  }

  @Test
  fun testExportBookmarksCsvWithOnlyRecentPagesKeepsHeader() {
    val sink = Buffer()

    BookmarkJsonModel().toCSV(
      sink,
      BookmarkData(recentPages = listOf(RecentPage(12, Instant.fromEpochSeconds(1000))))
    )

    assertThat(sink.readUtf8()).isEqualTo(
      "type, sura, ayah, page, timestamp, tags, slot \n" +
        "recent,,, 12, 1000,, \n"
    )
  }

  @Test
  fun testExportBookmarksCsvSeparatesMultipleTagsAndLeavesUntaggedEmpty() {
    val sink = Buffer()

    BookmarkJsonModel().toCSV(
      sink,
      BookmarkData(
        tags = listOf(Tag("1", "First"), Tag("2", "Second"), Tag("3", "Third")),
        bookmarks = listOf(
          Bookmark("1", 1, 1, 1, 1000, tags = listOf("1", "2", "3")),
          Bookmark("2", 2, 255, 42, 2000),
          Bookmark("3", 3, 1, 50, 3000, tags = listOf("missing", "2"))
        )
      )
    )

    assertThat(sink.readUtf8()).isEqualTo(
      "type, sura, ayah, page, timestamp, tags, slot \n" +
        "bookmark, 1, 1, 1, 1000, First|Second|Third, \n" +
        "bookmark, 2, 255, 42, 2000, , \n" +
        "bookmark, 3, 1, 50, 3000, Second, \n"
    )
  }

  @Test
  fun testImportDeduplicatesTagNames() {
    importData(
      BookmarkData(
        tags = listOf(Tag("99", "Existing"), Tag("100", "Existing")),
        bookmarks = listOf(
          Bookmark(
            "1",
            2,
            255,
            50,
            1000,
            tags = listOf("100")
          )
        )
      )
    )

    val importedData = importedData()
    assertThat(importedData.collections.map { collection -> collection.name }).containsExactly("Existing")
    assertThat(importedData.collectionBookmarks.single().collectionName).isEqualTo("Existing")
  }

  @Test
  fun testImportCreatesMissingTagName() {
    importData(
      BookmarkData(
        tags = listOf(Tag("99", "Missing")),
        bookmarks = listOf(
          Bookmark(
            "1",
            2,
            255,
            50,
            1000,
            tags = listOf("99")
          )
        )
      )
    )

    val importedData = importedData()
    assertThat(importedData.collections.map { collection -> collection.name }).containsExactly("Missing")
    assertThat(importedData.collections.single().timestampMillis).isGreaterThan(0)
    assertThat(importedData.bookmarks.single().sura).isEqualTo(2)
    assertThat(importedData.bookmarks.single().ayah).isEqualTo(255)
    assertThat(importedData.bookmarks.single().timestampMillis).isEqualTo(1_000_000)
    assertThat(importedData.collectionBookmarks.single().timestampMillis).isEqualTo(1_000_000)
  }

  @Test
  fun testImportNormalizesLegacyMillisecondTimestamps() {
    val bookmarkTimestampMillis = 1_700_000_001_000L
    val recentTimestampMillis = 1_700_000_002_000L
    val readingBookmarkTimestampMillis = 1_700_000_003_000L
    val page = 50
    val oldPageBookmarksTagName = "Old Page Bookmarks"

    importData(
      BookmarkData(
        tags = listOf(Tag("99", "Imported Tag")),
        bookmarks = listOf(
          Bookmark(
            id = "1",
            sura = null,
            ayah = null,
            page = page,
            timestamp = bookmarkTimestampMillis,
            tags = listOf("99")
          )
        ),
        recentPages = listOf(RecentPage(page, Instant.fromEpochMilliseconds(recentTimestampMillis))),
        readingBookmarks = listOf(
          BackupReadingBookmark(
            slot = ReadingBookmarkType.ORANGE,
            type = BackupReadingBookmark.TYPE_PAGE,
            page = page,
            timestamp = Instant.fromEpochMilliseconds(readingBookmarkTimestampMillis)
          )
        )
      )
    )

    val importedData = importedData()
    val oldPageCollection = importedData.collections.single { collection ->
      collection.name == oldPageBookmarksTagName
    }
    val readingBookmark = importedData.readingBookmarks.single() as MobileSyncImportReadingBookmark.Page

    assertThat(importedData.collectionBookmarks.map { link -> link.timestampMillis })
      .containsExactly(bookmarkTimestampMillis, bookmarkTimestampMillis)
    assertThat(oldPageCollection.timestampMillis).isEqualTo(bookmarkTimestampMillis)
    assertThat(importedData.readingSessions.single().timestampMillis)
      .isEqualTo(recentTimestampMillis)
    assertThat(readingBookmark.timestampMillis).isEqualTo(readingBookmarkTimestampMillis)
  }

  @Test
  @Config(qualifiers = "ar")
  fun testImportConvertsPageBookmarkToAyahBookmarkWithOldPageBookmarkTag() {
    val page = 50
    val originalTagName = "Imported Tag"
    val oldPageBookmarksTagName = "Old Page Bookmarks"
    assertThat(context.getString(R.string.old_page_bookmarks)).isNotEqualTo(oldPageBookmarksTagName)

    importData(
      BookmarkData(
        tags = listOf(Tag("99", originalTagName)),
        bookmarks = listOf(
          Bookmark(
            "1",
            null,
            null,
            page,
            1000,
            tags = listOf("99")
          )
        )
      )
    )

    val pageBounds = quranInfo.getPageBounds(page)
    val importedData = importedData()

    assertThat(importedData.bookmarks).isEmpty()
    assertThat(importedData.collectionBookmarks.map { link -> link.sura to link.ayah }.distinct())
      .containsExactly(pageBounds[0] to pageBounds[1])
    assertThat(importedData.collections.map { collection -> collection.name })
      .containsExactly(originalTagName, oldPageBookmarksTagName)
      .inOrder()
    assertThat(importedData.collectionBookmarks.map { link -> link.collectionName })
      .containsExactly(originalTagName, oldPageBookmarksTagName)
    assertThat(mobileSyncImporter.deleteExisting).isFalse()
    assertThat(mobileSyncImporter.trackHistory).isFalse()
  }

  @Test
  fun testImportUsesBackupTagIdsOnlyAsLookupKeys() {
    val page = 50
    val backupTagId = "old-page-bookmarks"
    val originalTagName = "Imported Tag"
    val oldPageBookmarksTagName = "Old Page Bookmarks"

    importData(
      BookmarkData(
        tags = listOf(Tag(backupTagId, originalTagName)),
        bookmarks = listOf(
          Bookmark(
            id = "1",
            sura = null,
            ayah = null,
            page = page,
            timestamp = 1000,
            tags = listOf(backupTagId)
          )
        )
      )
    )

    val importedData = importedData()

    assertThat(importedData.collections.map { collection -> collection.name })
      .containsExactly(originalTagName, oldPageBookmarksTagName)
    assertThat(importedData.collectionBookmarks.map { link -> link.collectionName })
      .containsExactly(originalTagName, oldPageBookmarksTagName)
  }

  @Test
  fun testImportRecentPagesKeepsBackupOrder() {
    importData(
      BookmarkData(
        recentPages = listOf(
          RecentPage(50, Instant.fromEpochSeconds(1000)),
          RecentPage(51, Instant.fromEpochSeconds(900))
        )
      )
    )

    val importedPages = importedData().readingSessions.map { session ->
      quranInfo.getPageFromSuraAyah(session.sura, session.ayah)
    }
    assertThat(importedPages).containsExactly(50, 51).inOrder()
    assertThat(importedData().readingSessions.map { session -> session.timestampMillis })
      .containsExactly(1_000_000L, 900_000L)
      .inOrder()
  }

  @Test
  fun testImportReadingBookmark() {
    importData(
      BookmarkData(
        readingBookmarks = listOf(
          BackupReadingBookmark(
            slot = ReadingBookmarkType.ORANGE,
            type = BackupReadingBookmark.TYPE_AYAH,
            sura = 2,
            ayah = 255,
            page = 50,
            timestamp = Instant.fromEpochSeconds(1000)
          )
        )
      )
    )

    val readingBookmark = importedData().readingBookmarks.single() as MobileSyncImportReadingBookmark.Ayah
    assertThat(readingBookmark.sura).isEqualTo(2)
    assertThat(readingBookmark.ayah).isEqualTo(255)
    assertThat(readingBookmark.timestampMillis).isEqualTo(1_000_000)
  }

  private fun importData(data: BookmarkData) {
    val testObserver = TestObserver<Boolean>()
    bookmarkImportExportModel.importBookmarksObservable(data)
      .subscribe(testObserver)
    BaseTestExtension.awaitTerminalEvent(testObserver)

    testObserver.assertNoErrors()
    testObserver.assertValue(true)
    testObserver.assertComplete()
  }

  private fun importedData(): MobileSyncImportData = requireNotNull(mobileSyncImporter.importedData)

  private fun backupFile(): File =
    File(File(context.getExternalFilesDir(null), "backups"), "quran_android.backup")

  private fun csvBackupFile(): File =
    File(File(context.getExternalFilesDir(null), "backups"), "quran_android.backup.csv")

  private class FakeMobileSyncImporter : MobileSyncImporter {
    var importedData: MobileSyncImportData? = null
      private set
    var deleteExisting: Boolean? = null
      private set
    var trackHistory: Boolean? = null
      private set

    override suspend fun importData(
      data: MobileSyncImportData,
      deleteExisting: Boolean,
      trackHistory: Boolean
    ): MobileSyncImportResult {
      importedData = data
      this.deleteExisting = deleteExisting
      this.trackHistory = trackHistory
      return MobileSyncImportResult(
        bookmarksImported = data.bookmarks.size,
        collectionsImported = data.collections.size,
        collectionBookmarksImported = data.collectionBookmarks.size,
        readingSessionsImported = data.readingSessions.size,
        readingBookmarkImported = 0
      )
    }
  }

  companion object {
    private const val TAGS_JSON =
      "{\"bookmarks\":[],\"tags\":[{\"id\":1,\"name\":\"First\"}," +
        "{\"id\":2,\"name\":\"Second\"},{\"id\":3,\"name\":\"Third\"}]}"
  }
}
