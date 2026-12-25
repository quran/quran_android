package com.quran.mobile.bookmark.migration

import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppCoroutineScope
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.importdata.MobileSyncImportBookmark
import com.quran.mobile.bookmark.importdata.MobileSyncImportCollection
import com.quran.mobile.bookmark.importdata.MobileSyncImportCollectionBookmark
import com.quran.mobile.bookmark.importdata.MobileSyncImportData
import com.quran.mobile.bookmark.importdata.MobileSyncImportReadingBookmark
import com.quran.mobile.bookmark.importdata.MobileSyncImportReadingSession
import com.quran.mobile.bookmark.importdata.MobileSyncImporterImpl
import com.quran.mobile.bookmark.model.BookmarksDaoImpl
import com.quran.mobile.bookmark.model.RepositoryBackedTestBookmarkCollectionsState
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.model.AyahReadingBookmark
import com.quran.shared.persistence.model.Mushaf
import com.quran.shared.persistence.model.PageReadingBookmark
import com.quran.shared.persistence.model.ReadingBookmarkSlot
import com.quran.shared.persistence.repository.bookmark.repository.BookmarksRepositoryImpl
import com.quran.shared.persistence.repository.collection.repository.CollectionsRepositoryImpl
import com.quran.shared.persistence.repository.collectionbookmark.repository.CollectionBookmarksRepositoryImpl
import com.quran.shared.persistence.repository.readingbookmark.repository.ReadingBookmarksRepositoryImpl
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MobileSyncImporterImplTest {

  private lateinit var mobileSyncDatabase: MobileSyncDatabase
  private lateinit var importer: MobileSyncImporterImpl
  private lateinit var bookmarksDao: BookmarksDaoImpl
  private lateinit var appCoroutineScope: AppCoroutineScope

  @Before
  fun setUp() {
    val context = RuntimeEnvironment.getApplication().applicationContext as Context
    context.deleteDatabase("user_data.db")
    mobileSyncDatabase = MobileSyncDatabase(context)
    appCoroutineScope = AppCoroutineScope()
    val collectionsRepository = CollectionsRepositoryImpl(mobileSyncDatabase.database.synced)
    val collectionBookmarksRepository =
      CollectionBookmarksRepositoryImpl(mobileSyncDatabase.database.synced)
    val quranInfo = QuranInfo(MadaniDataSource())
    bookmarksDao = BookmarksDaoImpl(
      quranInfoProvider = { quranInfo },
      settings = FakeSettings(),
      bookmarksRepository = BookmarksRepositoryImpl(mobileSyncDatabase.database.synced),
      collectionsRepository = collectionsRepository,
      collectionBookmarksRepository = collectionBookmarksRepository,
      bookmarkCollectionsState = RepositoryBackedTestBookmarkCollectionsState(
        collectionsRepository,
        collectionBookmarksRepository,
        appCoroutineScope
      ),
      timestampProvider = FakeMobileSyncTimestampProvider(),
      appCoroutineScope = appCoroutineScope
    )
    importer = MobileSyncImporterImpl(mobileSyncDatabase, context)
  }

  @After
  fun tearDown() {
    if (::appCoroutineScope.isInitialized) {
      appCoroutineScope.cancel()
    }
  }

  @Test
  fun `import data writes bookmarks collections and reading sessions`() = runTest {
    importer.importData(
      MobileSyncImportData(
        bookmarks = listOf(
          MobileSyncImportBookmark(
            sura = 2,
            ayah = 255,
            timestampMillis = 1_234_000L
          )
        ),
        collections = listOf(
          MobileSyncImportCollection(
            name = "Reading",
            timestampMillis = 1_200_000L
          )
        ),
        collectionBookmarks = listOf(
          MobileSyncImportCollectionBookmark(
            collectionName = "Reading",
            sura = 2,
            ayah = 255,
            timestampMillis = 1_234_000L
          )
        ),
        readingSessions = listOf(
          MobileSyncImportReadingSession(
            sura = 18,
            ayah = 1,
            timestampMillis = 1_100_000L
          )
        )
      )
    )

    val bookmarks = bookmarksDao.bookmarks()
    // the default collection is always present, so this asserts on the imported ones
    val tags = bookmarksDao.tags().filterNot { tag -> tag.isSystem }
    val readingSessions =
      ReadingSessionsRepositoryImpl(mobileSyncDatabase.database.synced).getReadingSessions()

    assertThat(bookmarks.map { bookmark -> bookmark.sura to bookmark.ayah }).containsExactly(2 to 255)
    assertThat(bookmarks.single().timestamp).isEqualTo(1234L)
    assertThat(tags.map { tag -> tag.name }).containsExactly("Reading")
    val favorites = bookmarksDao.tags().single { it.isSystem }
    assertThat(bookmarksDao.getBookmarkTagIds(bookmarks.single().id))
      .containsExactly(favorites.id, tags.single().id)
    assertThat(readingSessions.map { session -> session.sura to session.ayah }).containsExactly(18 to 1)
  }

  @Test
  fun `each imported collection keeps its own date for an ayah`() = runTest {
    importer.importData(
      MobileSyncImportData(
        bookmarks = listOf(MobileSyncImportBookmark(2, 201, 1_000_000L)),
        collections = listOf(MobileSyncImportCollection("Duas", 1_000_000L)),
        collectionBookmarks = listOf(MobileSyncImportCollectionBookmark("Duas", 2, 201, 2_000_000L))
      )
    )

    val addedDates = bookmarksDao.collectionsWithBookmarksFlow()
      .first { collections -> collections.size == 2 && collections.all { it.bookmarks.isNotEmpty() } }
      .associate { it.readingCollection.name to it.bookmarks.single().addedDate.epochSeconds }
    assertThat(addedDates).containsExactly("Favorites", 1_000L, "Duas", 2_000L)
  }

  @Test
  fun `a custom collection alone restores the ayah without adding it to Favorites`() = runTest {
    importer.importData(
      MobileSyncImportData(
        collections = listOf(MobileSyncImportCollection("Study", 1_200_000L)),
        collectionBookmarks = listOf(MobileSyncImportCollectionBookmark("Study", 2, 1, 1_234_000L))
      )
    )

    val snapshot = bookmarksDao.bookmarksWithTags()
    val study = snapshot.tags.single { it.name == "Study" }
    val bookmark = snapshot.bookmarks.single()
    assertThat(bookmark.sura to bookmark.ayah).isEqualTo(2 to 1)
    assertThat(bookmark.tags).containsExactly(study.id)
  }

  @Test
  fun `migration replay preserves collection deletion and manual import can restore it`() = runTest {
    val data = MobileSyncImportData(
      collections = listOf(MobileSyncImportCollection("Reading", 1_200_000L))
    )
    val collections = CollectionsRepositoryImpl(mobileSyncDatabase.database.synced)

    importer.importData(data, trackHistory = true)
    val imported = collections.getAllCollections().single { it.name == "Reading" }
    assertThat(collections.deleteCollection(imported.id)).isTrue()

    importer.importData(data, trackHistory = true)
    assertThat(collections.getAllCollections().map { it.name }).doesNotContain("Reading")

    importer.importData(data)
    assertThat(collections.getAllCollections().map { it.name }).contains("Reading")
  }

  @Test
  fun `reading bookmark import replaces supplied slots and preserves omitted slots`() = runTest {
    val repository = ReadingBookmarksRepositoryImpl(mobileSyncDatabase.database.synced)
    val existing = repository.setPageReadingBookmark(ReadingBookmarkSlot.TEAL, 12, Mushaf.MADANI_1405)
    val omitted = repository.setPageReadingBookmark(ReadingBookmarkSlot.RED, 50, Mushaf.MADANI_1405)
    repository.renameReadingBookmark(ReadingBookmarkSlot.TEAL, "Old name", Mushaf.MADANI_1405)

    val result = importer.importData(
      MobileSyncImportData(
        readingBookmarks = listOf(
          MobileSyncImportReadingBookmark.Page(
            slot = ReadingBookmarkSlot.TEAL,
            page = 42,
            mushaf = Mushaf.INDOPAK_15_LINES,
            timestampMillis = 1_700_000_000_000L
          ),
          MobileSyncImportReadingBookmark.Ayah(
            slot = ReadingBookmarkSlot.ORANGE,
            sura = 2,
            ayah = 255,
            timestampMillis = 1_700_000_001_000L,
            name = "Nightly reading"
          )
        )
      )
    )

    assertThat(result.readingBookmarkImported).isEqualTo(2)
    val bookmarks = repository.getReadingBookmarks(Mushaf.MADANI_1405)
    // the page keeps the mushaf it was imported in
    val page = repository.getReadingBookmarks(Mushaf.INDOPAK_15_LINES)
      .single { it.slot == ReadingBookmarkSlot.TEAL } as PageReadingBookmark
    assertThat(page.id).isEqualTo(existing.id)
    assertThat(page.page).isEqualTo(42)
    assertThat(page.mushaf).isEqualTo(Mushaf.INDOPAK_15_LINES)
    assertThat(page.name).isNull()
    assertThat(page.lastUpdated.toEpochMilliseconds()).isEqualTo(1_700_000_000_000L)
    val ayah = bookmarks.single { it.slot == ReadingBookmarkSlot.ORANGE } as AyahReadingBookmark
    assertThat(ayah.sura to ayah.ayah).isEqualTo(2 to 255)
    assertThat(ayah.name).isEqualTo("Nightly reading")
    assertThat(ayah.lastUpdated.toEpochMilliseconds()).isEqualTo(1_700_000_001_000L)
    assertThat(bookmarks.single { it.slot == ReadingBookmarkSlot.RED }).isEqualTo(omitted)
  }

  @Test
  fun `delete existing flag replaces active imported data`() = runTest {
    importer.importData(
      MobileSyncImportData(
        bookmarks = listOf(
          MobileSyncImportBookmark(
            sura = 2,
            ayah = 255,
            timestampMillis = 1_234_000L
          )
        )
      )
    )

    importer.importData(
      data = MobileSyncImportData(
        bookmarks = listOf(
          MobileSyncImportBookmark(
            sura = 3,
            ayah = 2,
            timestampMillis = 1_300_000L
          )
        )
      ),
      deleteExisting = true
    )

    assertThat(bookmarksDao.bookmarks().map { bookmark -> bookmark.sura to bookmark.ayah })
      .containsExactly(3 to 2)
  }
}
