package com.quran.labs.androidquran.ui.helpers

import android.app.Application
import android.content.Context
import android.text.TextDirectionHeuristics
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.util.TypefaceManager
import com.quran.labs.androidquran.view.JuzView
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import kotlin.time.Instant

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkUIConverterTest {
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
    val verseBookmark = factory.fromBookmark(context, bookmark.withAyahText(verse))
    val verseHighlight = factory.fromHighlight(context, highlight, verse)
    val rows = arrayOf(
      verseBookmark,
      factory.fromBookmark(context, bookmark),
      verseHighlight,
      factory.fromHighlight(context, highlight, null),
      factory.fromBookmark(context, Bookmark("page", null, null, 42)),
      factory.fromReadingBookmark(context, readingBookmark),
      QuranRow.Builder().withText("Al-Baqarah").withSura(2).build(),
      QuranRow.Builder().withText("$verse...").withJuzType(JuzView.TYPE_QUARTER).build()
    )
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows, true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0)) as QuranListAdapter.HeaderHolder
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
  fun `bookmarks and highlights carry their time apart from the details the widget shows`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val addedAt = Instant.parse("2023-11-14T22:13:20Z")
    val bookmark = Bookmark("1", 2, 255, 42, addedAt.epochSeconds)
    val highlight = Highlight(SuraAyah(2, 255), HighlightColor.BLUE, addedAt)

    for (row in listOf(factory.fromBookmark(context, bookmark), factory.fromHighlight(context, highlight, null))) {
      assertThat(row.time).isEqualTo(addedAt)
      assertThat(row.metadata).isEqualTo("Page 42, Juz' 3")
    }
  }

  @Test
  fun `bookmark rows show labels only when the list supplies them`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val info = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(info, QuranDisplayData(info))
    val bookmark = Bookmark("1", 2, 255, 42, tags = listOf("favorites", "review"))
    val rows = arrayOf(factory.fromBookmark(context, bookmark))
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows, true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    val labels = holder.itemView.findViewById<ViewGroup>(R.id.tags)

    adapter.setElements(rows, mapOf("review" to Tag("review", "Review")))
    adapter.onBindViewHolder(holder, 0)
    assertThat(labels.visibility).isEqualTo(View.VISIBLE)
    assertThat(labels.childCount).isEqualTo(1)
    assertThat((labels.getChildAt(0) as TextView).text.toString()).isEqualTo("Review")

    adapter.setElements(rows)
    adapter.onBindViewHolder(holder, 0)
    assertThat(labels.visibility).isEqualTo(View.GONE)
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
    val data = listOf(BookmarkRowData.AllSavedAyahs(0)) +
        listOf(favorites, green, review).map { BookmarkRowData.CollectionItem(it, 0) }
    val result = converter.convertToUIResult(context, data)

    assertThat(result.map { it.isEditableCollection })
      .containsExactly(false, false, false, true).inOrder()
  }

  @Test
  fun `collection rows have their own icons and show empty counts, with a line only under all of them`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val info = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(QuranRowFactory(info, QuranDisplayData(info)), info)
    val rows = converter.convertToUIResult(context, listOf(
      BookmarkRowData.AllSavedAyahs(0),
      BookmarkRowData.CollectionItem(Tag("1", "Favorites", isDefault = true), 0),
      BookmarkRowData.CollectionItem(Tag("2", "Review"), 0),
      BookmarkRowData.CollectionItem(Tag("3", "Old Page Bookmarks"), 0)
    ))
    assertThat(rows.map { it.imageResource }).containsExactly(
      R.drawable.ic_bookmarks_24, R.drawable.ic_star_24,
      R.drawable.ic_local_offer_24, R.drawable.ic_menu_book_24
    ).inOrder()
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows.toTypedArray(), true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    for (position in rows.indices + 0) {
      adapter.onBindViewHolder(holder, position)
      assertThat(holder.itemView.foreground != null).isEqualTo(position == 0)
      assertThat(rows[position].imageFilterColorResource).isEqualTo(R.color.unhighlighted_bookmark_color)
      assertThat(holder.itemView.findViewById<TextView>(R.id.pageNumber).text.toString()).isEqualTo("0")
    }
  }

  @Test
  fun `section headers show their description until the section is in use, also when reused`() {
    val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.QuranToolBarDayNight)
    val info = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(QuranRowFactory(info, QuranDisplayData(info)), info)
    val rows = converter.convertToUIResult(context, listOf(false, true).flatMap {
      listOf(
        BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = it),
        BookmarkRowData.HighlightsHeader(isInUse = it),
        BookmarkRowData.SavedAyahsHeader(isInUse = it)
      )
    })
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows.toTypedArray(), true)
    val row = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    val shown = (rows.indices + 0).map { position ->
      adapter.onBindViewHolder(row, position)
      val description = row.itemView.findViewById<TextView>(R.id.description)
      description.text.toString().takeIf { description.isVisible }
    }

    assertThat(shown).containsExactly(
      context.getString(R.string.reading_bookmarks_description),
      context.getString(R.string.highlights_description),
      context.getString(R.string.collections_description),
      null, null, null,
      context.getString(R.string.reading_bookmarks_description)
    ).inOrder()
    adapter.onBindViewHolder(row, 1)
    assertThat(row.itemView.findViewById<View>(R.id.add).isVisible).isFalse()
    adapter.onBindViewHolder(row, 2)
    assertThat(row.itemView.findViewById<View>(R.id.add).isVisible).isTrue()
  }

  @Test
  fun `every heading on the Saved tab looks the same, with a plus only where one can be added`() {
    val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.QuranToolBarDayNight)
    val info = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(QuranRowFactory(info, QuranDisplayData(info)), info)
    val rows = converter.convertToUIResult(
      context,
      listOf(
        BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true),
        BookmarkRowData.ReadingBookmarkHeader(canAdd = false, isInUse = true),
        BookmarkRowData.RecentPageHeader(1),
        BookmarkRowData.HighlightsHeader(isInUse = true),
        BookmarkRowData.SavedAyahsHeader(isInUse = true)
      )
    )
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows.toTypedArray(), true)
    val row = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))

    assertThat(rows.all { it.isHeader }).isTrue()
    assertThat(rows.indices.map(adapter::getItemViewType).toSet()).hasSize(1)
    val canAdd = rows.indices.map { position ->
      adapter.onBindViewHolder(row, position)
      row.itemView.findViewById<View>(R.id.add).isVisible
    }
    assertThat(canAdd).containsExactly(true, false, false, false, true).inOrder()
  }

  @Test
  fun `the highlights row counts every color and fades the empty ones, also when reused`() {
    val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext(), R.style.QuranToolBarDayNight)
    val info = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(QuranRowFactory(info, QuranDisplayData(info)), info)
    val rows = converter.convertToUIResult(context, listOf(
      BookmarkRowData.Highlights(mapOf(HighlightColor.GREEN to 3, HighlightColor.PURPLE to 12)),
      BookmarkRowData.Highlights(mapOf(HighlightColor.YELLOW to 1))
    ))
    val recyclerView = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
    val adapter = QuranListAdapter(context, recyclerView, rows.toTypedArray(), true)
    val holder = adapter.onCreateViewHolder(recyclerView, adapter.getItemViewType(0))
    fun swatches(position: Int): List<TextView> {
      adapter.onBindViewHolder(holder, position)
      return (holder.itemView as ViewGroup).children.map { it as TextView }.toList()
    }

    val several = swatches(0)
    assertThat(several.map { it.contentDescription })
      .containsExactly("Yellow, 0", "Green, 3", "Blue, 0", "Pink, 0", "Purple, 12").inOrder()
    assertThat(several.map { it.text.toString() }).containsExactly("0", "3", "0", "0", "12").inOrder()
    assertThat(several.map { it.alpha < 1f }).containsExactly(true, false, true, true, false).inOrder()
    assertThat(swatches(1).map { it.alpha < 1f }).containsExactly(false, true, true, true, true).inOrder()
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
    val data = tags.map { BookmarkRowData.CollectionItem(it, 0) }
    val result = converter.convertToUIResult(context, data)

    assertThat(result.map { it.text })
      .containsExactly(arabicName, arabicName, arabicName, "Review").inOrder()
    assertThat(result.map { it.collection.name })
      .containsExactlyElementsIn(names).inOrder()
  }

  @Test
  fun `a reading bookmark row is titled by its place and starts its details with its name`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val timestamp = Instant.fromEpochMilliseconds(System.currentTimeMillis())

    val renamed = factory.fromReadingBookmark(
      context,
      PageReadingBookmark(ReadingBookmarkType.TEAL, 42, timestamp, name = "Tafsir study")
    )
    assertThat(renamed.text).isEqualTo("Surah Al-Baqarah")
    assertThat(renamed.metadata).isEqualTo("Tafsir study · Juz' 3")
    assertThat(renamed.page).isEqualTo(42)
    // the details already say it
    assertThat(renamed.imageContentDescription).isNull()

    // a name that is only whitespace is no name at all, so the default still wins
    val blank = factory.fromReadingBookmark(
      context,
      PageReadingBookmark(ReadingBookmarkType.TEAL, 42, timestamp, name = "   ")
    )
    assertThat(blank.metadata).isEqualTo("Teal · Juz' 3")
  }

  @Test
  fun `a name in the other direction leaves the details in the app's direction`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    fun isRtl(name: String): Boolean {
      val details = factory.fromReadingBookmark(
        context, PageReadingBookmark(ReadingBookmarkType.TEAL, 42, Instant.DISTANT_PAST, name)
      ).metadata
      assertThat(details).contains(name)
      return TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(details, 0, details.length)
    }

    assertThat(isRtl("ختمة")).isFalse()
    // android takes Kurdish for a left-to-right language, but the app's text for it is in Arabic script
    for (language in listOf("ar", "ku")) {
      RuntimeEnvironment.setQualifiers(language)
      assertThat(isRtl("ختمة")).isTrue()
      assertThat(isRtl("Khatmah")).isTrue()
    }
  }

  @Test
  fun `an unplaced bookmark goes by its name or color, and the only one says how to place it`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    fun unplaced(name: String?, isOnlyOne: Boolean) = factory.fromReadingBookmark(
      context, EmptyReadingBookmark(ReadingBookmarkType.TEAL, Instant.DISTANT_PAST, name), isOnlyOne
    )
    fun titleAndDetails(name: String?, isOnlyOne: Boolean) =
      unplaced(name, isOnlyOne).let { it.text to it.metadata }

    assertThat(titleAndDetails("Khatmah", isOnlyOne = false)).isEqualTo("Khatmah" to "Not placed yet")
    assertThat(titleAndDetails(null, isOnlyOne = false)).isEqualTo("Teal" to "Not placed yet")
    assertThat(titleAndDetails("Khatmah", isOnlyOne = true)).isEqualTo("Khatmah" to "Not placed yet")
    assertThat(titleAndDetails(null, isOnlyOne = true))
      .isEqualTo("Not placed yet" to context.getString(R.string.reading_bookmark_tap_to_place))

    // only spoken when the row doesn't say it
    assertThat(unplaced("Khatmah", isOnlyOne = false).imageContentDescription).isNull()
    assertThat(unplaced(null, isOnlyOne = true).imageContentDescription).isEqualTo("Teal")
  }

  @Test
  fun `reading bookmark rows carry their pin's colour, name, juz' and when it was placed`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val converter = BookmarkUIConverter(
      QuranRowFactory(quranInfo, QuranDisplayData(quranInfo)),
      quranInfo
    )
    val placedAt = Instant.parse("2023-11-14T22:13:20Z")
    val data = listOf(
      BookmarkRowData.ReadingBookmarkHeader(canAdd = false, isInUse = true),
      BookmarkRowData.ReadingBookmarkItem(
        AyahReadingBookmark(ReadingBookmarkType.TEAL, 4, 6, placedAt), isOnlyOne = false
      ),
      BookmarkRowData.ReadingBookmarkItem(
        PageReadingBookmark(ReadingBookmarkType.RED, 293, placedAt), isOnlyOne = false
      ),
      BookmarkRowData.ReadingBookmarkHeader(canAdd = true, isInUse = true),
      BookmarkRowData.ReadingBookmarkItem(
        PageReadingBookmark(ReadingBookmarkType.ORANGE, 50, placedAt), isOnlyOne = true
      )
    )

    val (header, teal, red, singleHeader) = converter.convertToUIResult(context, data)

    assertThat(header.text).isEqualTo("Reading bookmarks")
    assertThat(singleHeader.text).isEqualTo("Reading bookmarks")

    assertThat(teal.text).isEqualTo("Surah An-Nisāʾ - Ayah 6")
    assertThat(teal.metadata).isEqualTo("Teal · Juz' 4")
    assertThat(teal.time).isEqualTo(placedAt)
    assertThat(teal.page).isEqualTo(77)
    assertThat(teal.imageResource).isEqualTo(R.drawable.ic_bookmark_filled_24)
    assertThat(teal.imageFilterColorResource).isEqualTo(CoreR.color.reading_bookmark_teal)

    assertThat(red.text).isEqualTo("Surah Al-Isrāʾ, Al-Kahf")
    assertThat(red.metadata).isEqualTo("Red · Juz' 15")
    assertThat(red.page).isEqualTo(293)
    assertThat(red.imageFilterColorResource).isEqualTo(CoreR.color.reading_bookmark_red)
  }

  @Test
  fun `page bookmarks and recent pages name all suras while ayah bookmarks stay specific`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val quranInfo = QuranInfo(MadaniDataSource())
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    val pageBookmark = factory.fromBookmark(context, Bookmark("page", null, null, 293))
    val recentPage = BookmarkUIConverter(factory, quranInfo)
      .convertToUIResult(context, listOf(BookmarkRowData.RecentPage(RecentPage(293, timestamp)))).single()
    val ayahBookmark = factory.fromBookmark(context, Bookmark("ayah", 18, 1, 293))

    assertThat(pageBookmark.text).isEqualTo("Surah Al-Isrāʾ, Al-Kahf")
    assertThat(recentPage.text).isEqualTo(pageBookmark.text)
    assertThat(recentPage.metadata).isEqualTo("Juz' 15")
    assertThat(recentPage.time).isEqualTo(timestamp)
    assertThat(recentPage.page).isEqualTo(293)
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
    val factory = QuranRowFactory(quranInfo, QuranDisplayData(quranInfo))
    val highlight =
      Highlight(SuraAyah(2, 255), HighlightColor.PINK, Instant.parse("2023-11-14T22:13:20Z"))
    val withText = factory.fromHighlight(context, highlight, "ٱللَّهُ لَآ إِلَٰهَ إِلَّا هُوَ")
    val withoutText = factory.fromHighlight(context, highlight, null)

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

    val timestamp = Instant.parse("2023-11-14T22:13:20Z")
    assertThat(
      ReadingBookmarkType.entries.map { slot ->
        factory.fromReadingBookmark(context, PageReadingBookmark(slot, 42, timestamp))
          .metadata.substringBefore(" · ")
      }
    ).containsExactly("أزرق مخضر", "برتقالي", "أحمر").inOrder()
  }
}
