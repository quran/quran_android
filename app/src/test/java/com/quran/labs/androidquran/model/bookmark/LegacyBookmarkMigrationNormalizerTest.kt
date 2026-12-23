package com.quran.labs.androidquran.model.bookmark

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.mobile.bookmark.importdata.MobileSyncImportBookmark
import com.quran.mobile.bookmark.importdata.MobileSyncImportCollectionBookmark
import com.quran.mobile.bookmark.migration.LegacyBookmarkMigrationNormalizer
import com.quran.mobile.bookmark.migration.LegacyBookmarkTag
import com.quran.mobile.bookmark.migration.LegacyBookmarksSnapshot
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class LegacyBookmarkMigrationNormalizerTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private lateinit var quranInfo: QuranInfo
  private lateinit var normalizer: LegacyBookmarkMigrationNormalizer

  @Before
  fun setUp() {
    quranInfo = QuranInfo(MadaniDataSource())
    normalizer = LegacyBookmarkMigrationNormalizer(quranInfo)
  }

  @Test
  @Config(qualifiers = "ar")
  fun `page bookmarks go to old page bookmarks and their tags but not Favorites`() {
    val page = 50
    val pageBounds = quranInfo.getPageBounds(page)
    val oldPageBookmarksName = "Old Page Bookmarks"
    assertThat(context.getString(R.string.old_page_bookmarks)).isNotEqualTo(oldPageBookmarksName)

    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(
          LegacyBookmarkTag(10L, "Reading", 100L),
          LegacyBookmarkTag(11L, oldPageBookmarksName, 200L),
          LegacyBookmarkTag(12L, oldPageBookmarksName, 300L)
        ),
        bookmarks = listOf(
          Bookmark(
            legacyBookmarkId(1L),
            null,
            null,
            page,
            1000L,
            tags = listOf(legacyTagId(10L), legacyTagId(12L))
          )
        ),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).isEmpty()
    assertThat(data.collections.map { collection -> collection.name })
      .containsExactly("Reading", oldPageBookmarksName)
      .inOrder()
    assertThat(data.collectionBookmarks.map { link -> link.collectionName })
      .containsExactly("Reading", oldPageBookmarksName)
    assertThat(data.collectionBookmarks.map { link -> link.sura to link.ayah })
      .containsExactly(pageBounds[0] to pageBounds[1], pageBounds[0] to pageBounds[1])
    assertThat(data.collectionBookmarks.map { link -> link.timestampMillis })
      .containsExactly(1_000_000L, 1_000_000L)
  }

  @Test
  fun `an ayah bookmark stays in Favorites when its page was bookmarked too`() {
    val page = 50
    val pageBounds = quranInfo.getPageBounds(page)

    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = emptyList(),
        bookmarks = listOf(
          Bookmark(legacyBookmarkId(1L), null, null, page, 2000L),
          Bookmark(legacyBookmarkId(2L), pageBounds[0], pageBounds[1], page, 1000L)
        ),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).hasSize(1)
    assertThat(data.bookmarks.single().sura).isEqualTo(pageBounds[0])
    assertThat(data.bookmarks.single().ayah).isEqualTo(pageBounds[1])
    assertThat(data.bookmarks.single().timestampMillis).isEqualTo(1_000_000L)
    assertThat(data.collections.map { collection -> collection.name })
      .containsExactly("Old Page Bookmarks")
    assertThat(data.collectionBookmarks.single().timestampMillis).isEqualTo(2_000_000L)
  }

  @Test
  fun `a tagged ayah goes to its collections but not Favorites`() {
    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(
          LegacyBookmarkTag(10L, "Duas", 100L),
          LegacyBookmarkTag(11L, "Study", 200L)
        ),
        bookmarks = listOf(
          Bookmark(
            legacyBookmarkId(1L),
            2,
            255,
            42,
            1000L,
            tags = listOf(legacyTagId(10L), legacyTagId(11L))
          )
        ),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).isEmpty()
    assertThat(data.collections.map { collection -> collection.name })
      .containsExactly("Duas", "Study")
    assertThat(data.collectionBookmarks).containsExactly(
      MobileSyncImportCollectionBookmark("Duas", 2, 255, 1_000_000L),
      MobileSyncImportCollectionBookmark("Study", 2, 255, 1_000_000L)
    )
  }

  @Test
  fun `an untagged ayah goes to Favorites`() {
    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(LegacyBookmarkTag(10L, "Study", 100L)),
        bookmarks = listOf(Bookmark(legacyBookmarkId(1L), 2, 255, 42, 1000L)),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 255, 1_000_000L))
    assertThat(data.collectionBookmarks).isEmpty()
  }

  @Test
  fun `an ayah with only a blank tag goes to Favorites`() {
    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(LegacyBookmarkTag(10L, " ", 100L)),
        bookmarks = listOf(
          Bookmark(legacyBookmarkId(1L), 2, 255, 42, 1000L, tags = listOf(legacyTagId(10L)))
        ),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(2, 255, 1_000_000L))
    assertThat(data.collections).isEmpty()
    assertThat(data.collectionBookmarks).isEmpty()
  }

  @Test
  fun `an untagged ayah stays in Favorites when its page was bookmarked with a tag`() {
    val page = 50
    val (sura, ayah) = quranInfo.getPageBounds(page)

    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(LegacyBookmarkTag(10L, "Reading", 100L)),
        bookmarks = listOf(
          Bookmark(legacyBookmarkId(1L), null, null, page, 2000L, tags = listOf(legacyTagId(10L))),
          Bookmark(legacyBookmarkId(2L), sura, ayah, page, 1000L)
        ),
        recentPages = emptyList()
      )
    )

    assertThat(data.bookmarks).containsExactly(MobileSyncImportBookmark(sura, ayah, 1_000_000L))
    assertThat(data.collectionBookmarks).containsExactly(
      MobileSyncImportCollectionBookmark("Reading", sura, ayah, 2_000_000L),
      MobileSyncImportCollectionBookmark("Old Page Bookmarks", sura, ayah, 2_000_000L)
    )
  }

  @Test
  fun `recent pages become reading sessions at first ayah of page`() {
    val firstPageBounds = quranInfo.getPageBounds(50)
    val secondPageBounds = quranInfo.getPageBounds(51)

    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = emptyList(),
        bookmarks = emptyList(),
        recentPages = listOf(
          RecentPage(50, Instant.fromEpochSeconds(1000L)),
          RecentPage(51, Instant.fromEpochSeconds(900L))
        )
      )
    )

    assertThat(data.readingSessions.map { session -> session.sura to session.ayah })
      .containsExactly(
        firstPageBounds[0] to firstPageBounds[1],
        secondPageBounds[0] to secondPageBounds[1]
      )
      .inOrder()
    assertThat(data.readingSessions.map { session -> session.timestampMillis })
      .containsExactly(1_000_000L, 900_000L)
      .inOrder()
  }

  @Test
  fun `legacy millisecond timestamps remain milliseconds`() {
    val timestampMillis = 1_700_000_001_234L
    val page = 50

    val data = normalizer.normalize(
      LegacyBookmarksSnapshot(
        tags = listOf(LegacyBookmarkTag(10L, "Reading", timestampMillis)),
        bookmarks = listOf(
          Bookmark(
            legacyBookmarkId(1L),
            2,
            255,
            page,
            timestampMillis,
            tags = listOf(legacyTagId(10L))
          ),
          Bookmark(legacyBookmarkId(2L), 2, 256, page, timestampMillis)
        ),
        recentPages = listOf(RecentPage(page, Instant.fromEpochMilliseconds(timestampMillis)))
      )
    )

    assertThat(data.collections.single().timestampMillis).isEqualTo(timestampMillis)
    assertThat(data.bookmarks.single().timestampMillis).isEqualTo(timestampMillis)
    assertThat(data.collectionBookmarks.single().timestampMillis).isEqualTo(timestampMillis)
    assertThat(data.readingSessions.single().timestampMillis).isEqualTo(timestampMillis)
  }

  private fun legacyBookmarkId(id: Long): String = id.toString()

  private fun legacyTagId(id: Long): String = id.toString()
}
