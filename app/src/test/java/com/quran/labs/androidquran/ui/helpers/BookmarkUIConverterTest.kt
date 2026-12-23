package com.quran.labs.androidquran.ui.helpers

import android.app.Application
import android.content.Context
import android.view.View
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.labs.androidquran.dao.bookmark.BookmarkRawResult
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.util.TypefaceManager
import com.quran.labs.androidquran.view.JuzView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkUIConverterTest {
  @Test
  fun `notes have a count and are neither collapsible nor a collection`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val data = BookmarkRawResult(listOf(BookmarkRowData.NotesHeader(3)), emptyMap())

    val row = converter.convertToUIResult(context, data).rows.single()

    assertThat(row.text).isEqualTo("Notes")
    assertThat(row.itemCount).isEqualTo(3)
    assertThat(row.isHeader).isTrue()
    assertThat(row.isNotesHeader).isTrue()
    assertThat(row.isCollapsible).isFalse()
    assertThat(row.isBookmarkHeader).isFalse()
    assertThat(row.tagId).isNull()
  }

  @Test
  @Config(qualifiers = "mdpi")
  fun `reusing a header for notes and back restores the collection arrow, spacing and count`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val rows = arrayOf(
      factory.fromHighlightsHeader(context, isCollapsed = false),
      factory.fromNotesHeader(context, 0),
      factory.fromTag(context, Tag("1", "Review"), 7, isCollapsed = true)
    )
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows, true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    val view = holder.itemView
    val expand = view.findViewById<View>(R.id.expandIcon)
    val open = view.findViewById<View>(R.id.openIcon)
    fun bind(position: Int) {
      adapter.onBindViewHolder(holder, position)
      view.measure(
        View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(48, View.MeasureSpec.EXACTLY)
      )
      view.layout(0, 0, 360, 48)
    }

    bind(0)
    assertThat(holder.pageNumber.visibility).isEqualTo(View.GONE)
    bind(1)
    assertThat(expand.visibility).isEqualTo(View.GONE)
    assertThat(holder.title.left).isEqualTo(16)
    assertThat(holder.pageNumber.visibility).isEqualTo(View.VISIBLE)
    assertThat(holder.pageNumber.text.toString()).isEqualTo("0")
    val countRight = holder.pageNumber.right
    assertThat(view.isClickable).isTrue()
    assertThat(view.isLongClickable).isFalse()
    assertThat(ViewCompat.isScreenReaderFocusable(view)).isTrue()
    assertThat(open.visibility).isEqualTo(View.VISIBLE)
    assertThat(open.isClickable).isFalse()
    assertThat(open.isFocusable).isFalse()
    assertThat(open.importantForAccessibility).isEqualTo(View.IMPORTANT_FOR_ACCESSIBILITY_NO)

    bind(2)
    assertThat(expand.visibility).isEqualTo(View.VISIBLE)
    assertThat(expand.contentDescription).isEqualTo(context.getString(R.string.expand_collection))
    assertThat(holder.title.left).isEqualTo(44)
    assertThat(holder.pageNumber.right).isEqualTo(countRight)
    assertThat(holder.pageNumber.text.toString()).isEqualTo("7")
    assertThat(view.isLongClickable).isTrue()
    assertThat(ViewCompat.isScreenReaderFocusable(view)).isFalse()
    assertThat(open.isClickable).isTrue()
    assertThat(open.isFocusable).isTrue()
    assertThat(open.importantForAccessibility).isEqualTo(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO)
  }

  @Test
  fun `reused bookmark and highlight rows use the Uthmani typeface only for verse titles`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    val bookmark = Bookmark("1", 2, 255, 42, timestamp.epochSeconds)
    val highlight = Highlight(SuraAyah(2, 255), HighlightColor.BLUE, timestamp)
    val readingBookmark = AyahReadingBookmark(ReadingBookmarkType.TEAL, 2, 255, timestamp)
    val verse = "ٱللَّهُ لَآ إِلَٰهَ إِلَّا"
    val verseBookmark = factory.fromBookmark(context, bookmark.withAyahText(verse), tagId = "collection")
    val verseHighlight = factory.fromHighlight(context, highlight, verse)
    val rows = arrayOf(
      verseBookmark,
      factory.fromBookmark(context, bookmark),
      verseHighlight,
      factory.fromHighlight(context, highlight),
      factory.fromBookmark(context, Bookmark("page", null, null, 42)),
      factory.fromReadingBookmark(context, readingBookmark),
      QuranRow.Builder().withText("Al-Baqarah").withSura(2).build(),
      QuranRow.Builder().withText("$verse...").withJuzType(JuzView.TYPE_QUARTER).build()
    )
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows, true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    val original = holder.title.typeface
    val uthmani = TypefaceManager.getUthmaniTypeface(context)

    assertThat(original).isNotSameInstanceAs(uthmani)
    rows.forEachIndexed { position, row ->
      adapter.onBindViewHolder(holder, position)
      if (row == verseBookmark || row == verseHighlight) {
        assertThat(holder.title.text.toString()).isEqualTo("$verse...")
        assertThat(holder.title.typeface).isSameInstanceAs(uthmani)
      } else {
        assertThat(holder.title.typeface).isSameInstanceAs(original)
      }
    }
  }

  @Test
  fun `instant and legacy seconds timestamps produce the same row date`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    val data = BookmarkRawResult(
      rows = listOf(
        BookmarkRowData.RecentPage(RecentPage(42, timestamp)),
        BookmarkRowData.ReadingBookmarkItem(
          PageReadingBookmark(ReadingBookmarkType.ORANGE, 42, timestamp)
        ),
        BookmarkRowData.ReadingBookmarkItem(
          AyahReadingBookmark(ReadingBookmarkType.TEAL, 2, 255, timestamp)
        ),
        BookmarkRowData.BookmarkItem(Bookmark("1", 2, 255, 42, timestamp.epochSeconds)),
        BookmarkRowData.HighlightedAyahItem(
          Highlight(SuraAyah(2, 255), HighlightColor.BLUE, timestamp)
        )
      ),
      tagMap = emptyMap()
    )

    val result = converter.convertToUIResult(context, data)

    assertThat(result.rows.filter { it.isReadingBookmark }.map { it.readingBookmarkType })
      .containsExactly(ReadingBookmarkType.ORANGE, ReadingBookmarkType.TEAL)

    assertThat(result.rows.map { it.dateAddedInMillis })
      .containsExactly(
        1_700_000_000_000L,
        1_700_000_000_000L,
        1_700_000_000_000L,
        1_700_000_000_000L,
        1_700_000_000_000L
      )
  }

  @Test
  fun `rows show a relative date only when asked`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val addedAt = Instant.fromEpochMilliseconds(System.currentTimeMillis()) - 5.minutes
    val bookmark = Bookmark("1", 2, 255, 42, addedAt.epochSeconds)
    val highlight = Highlight(SuraAyah(2, 255), HighlightColor.BLUE, addedAt)

    assertThat(factory.fromBookmark(context, bookmark, showRelativeDate = true).metadata)
      .endsWith(" · 5 minutes ago")
    assertThat(factory.fromHighlight(context, highlight, showRelativeDate = true).metadata)
      .endsWith(" · 5 minutes ago")
    assertThat(factory.fromBookmark(context, bookmark).metadata).doesNotContain("ago")
    assertThat(factory.fromHighlight(context, highlight).metadata).doesNotContain("ago")
  }

  @Test
  fun `only collections users can change offer rename and delete`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val favorites = Tag("1", "Favorites", isSystem = true, isDefault = true)
    // a color collection an older Quran.com app created: not a system collection, but protected
    val green = Tag("2", "Green", isReadOnly = true)
    val review = Tag("3", "Review")
    val data = BookmarkRawResult(
      rows = listOf(favorites, green, review).map { tag -> BookmarkRowData.TagHeader(tag) },
      tagMap = emptyMap()
    )

    val result = converter.convertToUIResult(context, data)

    assertThat(result.rows.map { row -> row.tagId to row.isEditableCollectionHeader })
      .containsExactly("1" to false, "2" to false, "3" to true)
      .inOrder()
  }

  @Test
  @Config(qualifiers = "ar")
  fun `collection names are localized for display but kept unchanged for rename`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val arabicName = "مرجعيات الصفحات القديمة"
    val names = listOf("Old Page Bookmarks", " old page BOOKMARKS ", arabicName, "Review")
    val tags = names.mapIndexed { index, name -> Tag(index.toString(), name) }
    val data = BookmarkRawResult(
      rows = tags.map { BookmarkRowData.TagHeader(it) },
      tagMap = tags.associateBy { it.id }
    )
    val result = converter.convertToUIResult(context, data)
    val adapter = QuranListAdapter(context, RecyclerView(context), emptyArray(), true).apply {
      setElements(result.rows.toTypedArray(), result.tagMap)
    }

    assertThat(result.rows.map { it.text })
      .containsExactly(arabicName, arabicName, arabicName, "Review").inOrder()
    assertThat(result.rows.map { adapter.getTag(it.tagId)?.name })
      .containsExactlyElementsIn(names).inOrder()
  }

  @Test
  fun `a pin announces its custom name or its numbered default when blank`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val timestamp = Instant.fromEpochMilliseconds(System.currentTimeMillis())

    val renamed = factory.fromReadingBookmark(
      context,
      PageReadingBookmark(ReadingBookmarkType.TEAL, 42, timestamp, name = "Tafsir study")
    )
    assertThat(renamed.imageContentDescription).isEqualTo("Tafsir study")

    // a name that is only whitespace is no name at all, so the default still wins
    val blank = factory.fromReadingBookmark(
      context,
      PageReadingBookmark(ReadingBookmarkType.TEAL, 42, timestamp, name = "   ")
    )
    assertThat(blank.imageContentDescription).isEqualTo("Reading Bookmark 1")
  }

  @Test
  fun `reading bookmark rows carry their pin's colour, juz' and when it was placed`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val fourMinutesAgo = Instant.fromEpochMilliseconds(System.currentTimeMillis() - 4 * 60_000)
    val data = BookmarkRawResult(
      rows = listOf(
        BookmarkRowData.ReadingBookmarkHeader(2),
        BookmarkRowData.ReadingBookmarkItem(
          AyahReadingBookmark(ReadingBookmarkType.TEAL, 4, 6, fourMinutesAgo)
        ),
        BookmarkRowData.ReadingBookmarkItem(
          PageReadingBookmark(ReadingBookmarkType.RED, 293, fourMinutesAgo)
        ),
        BookmarkRowData.ReadingBookmarkHeader(1),
        BookmarkRowData.ReadingBookmarkItem(
          PageReadingBookmark(
            ReadingBookmarkType.ORANGE, 50, Instant.fromEpochMilliseconds(System.currentTimeMillis())
          )
        )
      ),
      tagMap = emptyMap()
    )

    val (header, teal, red, singleHeader, justPlaced) =
      converter.convertToUIResult(context, data).rows

    assertThat(header.text).isEqualTo("Reading Bookmarks")
    assertThat(singleHeader.text).isEqualTo("Reading Bookmark")

    assertThat(teal.text).isEqualTo("Surah An-Nisāʾ - Ayah 6")
    assertThat(teal.metadata).isEqualTo("Juz' 4 · 4 minutes ago")
    assertThat(teal.page).isEqualTo(77)
    assertThat(teal.imageResource).isEqualTo(R.drawable.ic_bookmark_filled_24)
    assertThat(teal.imageFilterColorResource).isEqualTo(CoreR.color.reading_bookmark_teal)
    // the colour is what tells pins apart on screen, so the name is what a screen reader says
    assertThat(teal.imageContentDescription).isEqualTo("Reading Bookmark 1")

    assertThat(red.text).isEqualTo("Surah Al-Isrāʾ, Al-Kahf")
    assertThat(red.metadata).isEqualTo("Juz' 15 · 4 minutes ago")
    assertThat(red.page).isEqualTo(293)
    assertThat(red.imageFilterColorResource).isEqualTo(CoreR.color.reading_bookmark_red)
    assertThat(red.imageContentDescription).isEqualTo("Reading Bookmark 3")

    // rather than "0 minutes ago"
    assertThat(justPlaced.metadata).isEqualTo("Juz' 3 · 1 minute ago")
    assertThat(justPlaced.imageContentDescription).isEqualTo("Reading Bookmark 2")
  }

  @Test
  fun `page bookmarks and recent pages name all suras while ayah bookmarks stay specific`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    val data = BookmarkRawResult(
      rows = listOf(
        BookmarkRowData.BookmarkItem(Bookmark("page", null, null, 293, timestamp.epochSeconds)),
        BookmarkRowData.RecentPage(RecentPage(293, timestamp)),
        BookmarkRowData.BookmarkItem(Bookmark("ayah", 18, 1, 293, timestamp.epochSeconds))
      ),
      tagMap = emptyMap()
    )

    val (pageBookmark, recentPage, ayahBookmark) = converter.convertToUIResult(context, data).rows

    assertThat(pageBookmark.text).isEqualTo("Surah Al-Isrāʾ, Al-Kahf")
    assertThat(recentPage.text).isEqualTo(pageBookmark.text)
    assertThat(pageBookmark.metadata).isEqualTo("Page 293, Juz' 15")
    assertThat(pageBookmark.page).isEqualTo(293)
    assertThat(ayahBookmark.text).isEqualTo("Surah Al-Kahf - Ayah 1")
    assertThat(ayahBookmark.sura).isEqualTo(18)
    assertThat(ayahBookmark.ayah).isEqualTo(1)
  }

  @Test
  fun `highlighted ayah rows read by their text when there is one`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val highlight =
      Highlight(SuraAyah(2, 255), HighlightColor.PINK, Instant.parse("2023-11-14T22:13:20Z"))
    val data = BookmarkRawResult(
      rows = listOf(
        BookmarkRowData.HighlightColorItem(HighlightColor.PINK, 2),
        BookmarkRowData.HighlightedAyahItem(highlight, "ٱللَّهُ لَآ إِلَٰهَ إِلَّا هُوَ"),
        BookmarkRowData.HighlightedAyahItem(highlight)
      ),
      tagMap = emptyMap()
    )

    val (colorRow, withText, withoutText) = converter.convertToUIResult(context, data).rows

    assertThat(colorRow.text).isEqualTo("Pink")
    assertThat(colorRow.imageFilterColorResource).isEqualTo(R.color.highlight_list_pink)
    assertThat(withText.imageFilterColorResource).isEqualTo(R.color.highlight_list_pink)
    assertThat(withText.text).isEqualTo("ٱللَّهُ لَآ إِلَٰهَ إِلَّا هُوَ...")
    assertThat(withText.metadata).isEqualTo("Surah Al-Baqarah - Ayah 255, Juz' 3")
    assertThat(withoutText.text).isEqualTo("Surah Al-Baqarah - Ayah 255")
    assertThat(withoutText.metadata).isEqualTo("Page 42, Juz' 3")
  }

  @Test
  @Config(qualifiers = "ar")
  fun `reading bookmarks header and pin names are translated to arabic`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))

    assertThat(factory.fromReadingBookmarkHeader(context, 1).text).isEqualTo("علامة موضع القراءة")
    // arabic has its own "two" and "few" forms; both fall back to the plural
    assertThat(factory.fromReadingBookmarkHeader(context, 2).text).isEqualTo("علامات موضع القراءة")
    assertThat(factory.fromReadingBookmarkHeader(context, 3).text).isEqualTo("علامات موضع القراءة")

    // the names a screen reader says for each pin's icon
    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    assertThat(
      ReadingBookmarkType.entries.map { slot ->
        factory.fromReadingBookmark(context, PageReadingBookmark(slot, 42, timestamp))
          .imageContentDescription
      }
    ).containsExactly(
      "إشارة القراءة المرجعية ١",
      "إشارة القراءة المرجعية ٢",
      "إشارة القراءة المرجعية ٣"
    ).inOrder()
  }
}
