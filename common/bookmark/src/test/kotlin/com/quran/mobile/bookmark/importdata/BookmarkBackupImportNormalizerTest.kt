package com.quran.mobile.bookmark.importdata

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.bookmark.BackupReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.source.MushafType
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.pages.data.warsh.WarshDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.model.ReadingBookmarkPageMapper
import com.quran.mobile.bookmark.model.TestPageProvider
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.model.Mushaf
import com.quran.shared.persistence.model.ReadingBookmarkSlot
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class BookmarkBackupImportNormalizerTest {

  private lateinit var normalizer: BookmarkBackupImportNormalizer
  private lateinit var settings: FakeSettings

  @Before
  fun setup() {
    settings = FakeSettings()
    normalizer = normalizer(
      // Shemerly's data source lives in quran-android-extras. Warsh's, a layout that differs from
      // madani's, stands in for it, so recent pages show which layout they are read in.
      pageProviders = mapOf(
        "madani" to TestPageProvider(MushafType.MADANI_1405, MadaniDataSource()),
        "shemerly_layout" to TestPageProvider(MushafType.SHEMERLY, WarshDataSource())
      ),
      fallbackPageType = "madani"
    )
  }

  @Test
  fun `duplicate ayahs merge Favorites and custom memberships independently`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        tags = listOf(Tag("7", "Study")),
        bookmarks = listOf(
          Bookmark("1", null, null, 2, 2_000L),
          Bookmark("2", 2, 1, 2, 1_000L, isFavorite = true),
          Bookmark("3", 2, 1, 2, 3_000L, tags = listOf("7"), isFavorite = false)
        )
      )
    )

    // only the Favorite's own date counts, even when the page or a custom save is newer
    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 1, 1_000_000L))
    assertThat(data.collectionBookmarks).containsExactly(
      MobileSyncImportCollectionBookmark("Old Page Bookmarks", 2, 1, 2_000_000L),
      MobileSyncImportCollectionBookmark("Study", 2, 1, 3_000_000L)
    )
  }

  @Test
  fun `older backups restore untagged ayahs to Favorites and pages to Old Page Bookmarks`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        bookmarks = listOf(
          Bookmark("1", null, null, 2, 2_000L),
          Bookmark("2", 2, 255, 42, 1_000L)
        )
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 255, 1_000_000L))
    assertThat(data.collectionBookmarks)
      .containsExactly(MobileSyncImportCollectionBookmark("Old Page Bookmarks", 2, 1, 2_000_000L))
  }

  @Test
  fun `older backups restore tagged ayahs to their collections but not Favorites`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        tags = listOf(Tag("7", "Duas"), Tag("8", "Study")),
        bookmarks = listOf(Bookmark("1", 2, 255, 42, 1_000L, tags = listOf("7", "8")))
      )
    )

    assertThat(data.bookmarks).isEmpty()
    assertThat(data.collections.map { it.name }).containsExactly("Duas", "Study")
    assertThat(data.collectionBookmarks).containsExactly(
      MobileSyncImportCollectionBookmark("Duas", 2, 255, 1_000_000L),
      MobileSyncImportCollectionBookmark("Study", 2, 255, 1_000_000L)
    )
  }

  @Test
  fun `older backups restore an ayah with only a blank tag to Favorites`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        tags = listOf(Tag("7", " ")),
        bookmarks = listOf(Bookmark("1", 2, 255, 42, 1_000L, tags = listOf("7")))
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 255, 1_000_000L))
    assertThat(data.collections).isEmpty()
    assertThat(data.collectionBookmarks).isEmpty()
  }

  @Test
  fun `older backups keep an untagged ayah in Favorites when its page was tagged`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        tags = listOf(Tag("7", "Study")),
        bookmarks = listOf(
          Bookmark("1", null, null, 2, 2_000L, tags = listOf("7")),
          Bookmark("2", 2, 1, 2, 1_000L)
        )
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 1, 1_000_000L))
    assertThat(data.collectionBookmarks).containsExactly(
      MobileSyncImportCollectionBookmark("Study", 2, 1, 2_000_000L),
      MobileSyncImportCollectionBookmark("Old Page Bookmarks", 2, 1, 2_000_000L)
    )
  }

  @Test
  fun `a tagged Favorite is restored to both`() = runTest {
    val data = normalizer.normalize(
      BookmarkData(
        tags = listOf(Tag("7", "Study")),
        bookmarks = listOf(
          Bookmark("1", 2, 255, 42, 1_000L, tags = listOf("7"), isFavorite = true)
        )
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 255, 1_000_000L))
    assertThat(data.collectionBookmarks)
      .containsExactly(MobileSyncImportCollectionBookmark("Study", 2, 255, 1_000_000L))
  }

  @Test
  fun `backup reading bookmark colors match their mobile sync slots`() = runTest {
    val importData = normalizer.normalize(
      BookmarkData(
        readingBookmarks = listOf(
          ReadingBookmarkType.TEAL,
          ReadingBookmarkType.ORANGE,
          ReadingBookmarkType.RED
        ).mapIndexed { index, slot ->
          BackupReadingBookmark(
            slot = slot,
            type = BackupReadingBookmark.TYPE_AYAH,
            sura = 2,
            ayah = index + 1,
            timestamp = Instant.fromEpochSeconds(800)
          )
        }
      )
    )

    assertThat(importData.readingBookmarks.map { it as MobileSyncImportReadingBookmark.Ayah }
      .associate { it.slot to it.ayah }).containsExactly(
      ReadingBookmarkSlot.TEAL, 1,
      ReadingBookmarkSlot.ORANGE, 2,
      ReadingBookmarkSlot.RED, 3
    )
  }

  @Test
  fun `normalizes page-based backup data from declared page type`() = runTest {
    val shemerlyBounds = QuranInfo(WarshDataSource()).getPageBounds(SHEMERLY_PAGE)

    val importData = normalizer.normalize(
      BookmarkData(
        recentPages = listOf(RecentPage(SHEMERLY_PAGE, Instant.fromEpochSeconds(900))),
        readingBookmarks = listOf(
          BackupReadingBookmark(
            slot = ReadingBookmarkType.ORANGE,
            type = BackupReadingBookmark.TYPE_PAGE,
            page = SHEMERLY_PAGE,
            timestamp = Instant.fromEpochSeconds(800),
            name = "Nightly reading"
          )
        ),
        pageType = "shemerly_layout"
      )
    )

    assertThat(importData.bookmarks).isEmpty()
    assertThat(importData.readingSessions.single().sura).isEqualTo(shemerlyBounds[0])
    assertThat(importData.readingSessions.single().ayah).isEqualTo(shemerlyBounds[1])
    val page = importData.readingBookmarks.single() as MobileSyncImportReadingBookmark.Page
    assertThat(page.page to page.mushaf).isEqualTo(SHEMERLY_PAGE to Mushaf.SHEMERLY)
    assertThat(page.name).isEqualTo("Nightly reading")
  }

  @Test
  fun `normalizes legacy backup data from current page type when page type is missing`() = runTest {
    settings.setPageType("shemerly_layout")

    val importData = normalizer.normalize(
      BookmarkData(
        readingBookmarks = listOf(
          BackupReadingBookmark(
            slot = ReadingBookmarkType.ORANGE,
            type = BackupReadingBookmark.TYPE_PAGE,
            page = SHEMERLY_PAGE,
            timestamp = Instant.fromEpochSeconds(800)
          )
        )
      )
    )

    val page = importData.readingBookmarks.single() as MobileSyncImportReadingBookmark.Page
    assertThat(page.page to page.mushaf).isEqualTo(SHEMERLY_PAGE to Mushaf.SHEMERLY)
  }

  @Test
  fun `an unknown source page type is read in the reference page type`() = runTest {
    val importData = normalizer.normalize(unknownPageTypeBackup())

    val madaniBounds = QuranInfo(MadaniDataSource()).getPageBounds(UNKNOWN_PAGE_TYPE_PAGE)
    assertThat(importData.readingSessions.single().sura to importData.readingSessions.single().ayah)
      .isEqualTo(madaniBounds[0] to madaniBounds[1])
    val page = importData.readingBookmarks.single() as MobileSyncImportReadingBookmark.Page
    assertThat(page.page to page.mushaf).isEqualTo(UNKNOWN_PAGE_TYPE_PAGE to Mushaf.MADANI_1405)
  }

  @Test
  fun `an unknown source page type is read in a riwayah build's own page type`() = runTest {
    // a Warsh build registers only warsh, so it is the reference page type
    val warshNormalizer = normalizer(
      pageProviders = mapOf("warsh" to TestPageProvider(MushafType.WARSH, WarshDataSource())),
      fallbackPageType = "warsh"
    )

    val importData = warshNormalizer.normalize(unknownPageTypeBackup())

    val warshBounds = QuranInfo(WarshDataSource()).getPageBounds(UNKNOWN_PAGE_TYPE_PAGE)
    assertThat(importData.readingSessions.single().sura to importData.readingSessions.single().ayah)
      .isEqualTo(warshBounds[0] to warshBounds[1])
    val page = importData.readingBookmarks.single() as MobileSyncImportReadingBookmark.Page
    assertThat(page.page to page.mushaf).isEqualTo(UNKNOWN_PAGE_TYPE_PAGE to Mushaf.WARSH)
  }

  /** A backup of a page type no build has, with a recent page and a page reading bookmark on it. */
  private fun unknownPageTypeBackup(): BookmarkData {
    return BookmarkData(
      recentPages = listOf(RecentPage(UNKNOWN_PAGE_TYPE_PAGE, Instant.fromEpochSeconds(900))),
      readingBookmarks = listOf(
        BackupReadingBookmark(
          slot = ReadingBookmarkType.ORANGE,
          type = BackupReadingBookmark.TYPE_PAGE,
          page = UNKNOWN_PAGE_TYPE_PAGE,
          timestamp = Instant.fromEpochSeconds(800)
        )
      ),
      pageType = "unknown"
    )
  }

  private fun normalizer(
    pageProviders: Map<String, PageProvider>,
    fallbackPageType: String
  ): BookmarkBackupImportNormalizer {
    return BookmarkBackupImportNormalizer(
      pageMapper = ReadingBookmarkPageMapper(
        settings = settings,
        pageProviders = pageProviders,
        fallbackPageType = fallbackPageType
      ),
      timestampProvider = FakeMobileSyncTimestampProvider()
    )
  }

  private companion object {
    const val SHEMERLY_PAGE = 300
    const val UNKNOWN_PAGE_TYPE_PAGE = 42
  }
}
