package com.quran.labs.androidquran.ui.helpers

import android.content.Context
import android.text.format.DateUtils
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.quran.data.core.QuranInfo
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.CollectionNames
import com.quran.labs.androidquran.common.ui.core.HighlightColors
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.dao.bookmark.AyahMark
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.util.QuranUtils
import dev.zacsweers.metro.Inject
import kotlin.time.Instant
import com.quran.mobile.feature.ayahbookmark.R as AyahBookmarkR

class QuranRowFactory @Inject constructor(
  private val quranInfo: QuranInfo,
  private val quranDisplayData: QuranDisplayData
) {
  fun fromRecentPageHeader(context: Context, count: Int): QuranRow {
    return QuranRow.Builder()
      .withText(
        context.resources.getQuantityString(R.plurals.plural_recent_pages, count)
      )
      .withType(QuranRow.HEADER)
      .build()
  }

  fun fromCollectionsHeader(context: Context): QuranRow {
    return QuranRow.Builder()
      .withText(context.getString(AyahBookmarkR.string.ayahbookmark_collections_header))
      .withType(QuranRow.COLLECTIONS_HEADER)
      .build()
  }

  fun fromReadingBookmarkHeader(context: Context, count: Int, canAdd: Boolean = false): QuranRow {
    return QuranRow.Builder()
      .withText(
        context.resources.getQuantityString(R.plurals.plural_reading_bookmarks, count)
      )
      .withType(if (canAdd) QuranRow.READING_BOOKMARKS_HEADER else QuranRow.HEADER)
      .build()
  }

  fun fromCurrentPage(context: Context, page: Int, timestamp: Instant): QuranRow {
    val juz = quranDisplayData.getJuzDisplayStringForPage(context, page)
    return QuranRow.Builder()
      .withText(quranDisplayData.getAllSuraNamesForPageString(context, page))
      .withMetadata(withRelativeDate(context, juz, timestamp.toEpochMilliseconds()))
      .withSura(quranDisplayData.safelyGetSuraOnPage(page))
      .withPage(page)
      .withImageResource(R.drawable.bookmark_currentpage)
      .withImageOverlayColorResource(R.color.icon_tint)
      .build()
  }

  fun fromReadingBookmark(
    context: Context,
    readingBookmark: ReadingBookmark,
    isOnlyOne: Boolean = false
  ): QuranRow {
    val name = ReadingBookmarkSlots.displayName(context, readingBookmark)
    val ownName = readingBookmark.name?.takeIf { it.isNotBlank() }
    val location: String
    val juz: Int
    val builder = when (readingBookmark) {
      is PageReadingBookmark -> {
        val page = readingBookmark.page.takeIf(quranInfo::isValidPage) ?: 1
        juz = quranInfo.getJuzForDisplayFromPage(page)
        location = quranDisplayData.getAllSuraNamesForPageString(context, page)
        QuranRow.Builder()
          .withType(QuranRow.PAGE_READING_BOOKMARK)
          .withSura(quranDisplayData.safelyGetSuraOnPage(page))
          .withPage(page)
      }

      is AyahReadingBookmark -> {
        val page = quranInfo.getPageFromSuraAyah(readingBookmark.sura, readingBookmark.ayah)
          .takeIf(quranInfo::isValidPage)
          ?: 1
        juz = quranInfo.getJuzFromSuraAyah(
          readingBookmark.sura,
          readingBookmark.ayah,
          quranInfo.getJuzForDisplayFromPage(page)
        )
        location = quranDisplayData.getAyahString(readingBookmark.sura, readingBookmark.ayah, context)
        QuranRow.Builder()
          .withType(QuranRow.AYAH_READING_BOOKMARK)
          .withSura(readingBookmark.sura)
          .withAyah(readingBookmark.ayah)
          .withPage(page)
      }

      is EmptyReadingBookmark -> {
        val notPlaced = context.getString(AyahBookmarkR.string.readingbookmark_not_placed)
        val isUnnamed = isOnlyOne && ownName == null
        return QuranRow.Builder()
          .withText(if (isUnnamed) notPlaced else name)
          .withMetadata(if (isUnnamed) context.getString(R.string.reading_bookmark_tap_to_place) else notPlaced)
          .withType(QuranRow.PAGE_READING_BOOKMARK)
          .withReadingBookmarkType(readingBookmark.slot)
          .withImageResource(R.drawable.ic_bookmark_outline_24)
          .withImageOverlayColorResource(ReadingBookmarkSlots[readingBookmark.slot].colorResourceId)
          .withImageContentDescription(name)
          .build()
      }
    }

    val juzDescription =
      context.getString(R.string.juz2_description, QuranUtils.getLocalizedNumber(juz))
    val details = if (ownName == null) {
      juzDescription
    } else {
      context.getString(R.string.reading_bookmark_details, location, juzDescription)
    }
    return builder
      .withText(ownName ?: location)
      .withReadingBookmarkType(readingBookmark.slot)
      .withMetadata(withRelativeDate(context, details, readingBookmark.timestamp.toEpochMilliseconds()))
      .withImageResource(R.drawable.ic_bookmark_filled_24)
      .withImageOverlayColorResource(ReadingBookmarkSlots[readingBookmark.slot].colorResourceId)
      .withImageContentDescription(name)
      .build()
  }

  @JvmOverloads
  fun fromBookmark(
    context: Context,
    bookmark: Bookmark,
    mark: AyahMark = AyahMark.Bookmark,
    showRelativeDate: Boolean = false
  ): QuranRow {
    val builder = QuranRow.Builder()

    if (bookmark.isPageBookmark()) {
      val sura = quranInfo.getSuraNumberFromPage(bookmark.page)
      builder.withText(quranDisplayData.getAllSuraNamesForPageString(context, bookmark.page))
        .withMetadata(quranDisplayData.getPageSubtitle(context, bookmark.page))
        .withType(QuranRow.PAGE_BOOKMARK)
        .withBookmark(bookmark)
        .withSura(sura)
        .withImageResource(R.drawable.ic_favorite)
        .withImageOverlayColorResource(R.color.icon_tint)
    } else {
      val ayahText = bookmark.ayahText
      val metadata: String
      if (ayahText == null) {
        builder.withText(quranDisplayData.getAyahString(bookmark.sura!!, bookmark.ayah!!, context))
        metadata = quranDisplayData.getPageSubtitle(context, bookmark.page)
      } else {
        builder.withUthmaniText("$ayahText...")
        metadata = quranDisplayData.getAyahMetadata(
          bookmark.sura!!, bookmark.ayah!!,
          bookmark.page, context
        )
      }

      builder
        .withMetadata(
          if (showRelativeDate) {
            withRelativeDate(context, metadata, bookmark.timestamp * DateUtils.SECOND_IN_MILLIS)
          } else {
            metadata
          }
        )
        .withType(QuranRow.AYAH_BOOKMARK)
        .withBookmark(bookmark)
        .withImageResource(ribbonFor(mark))
        .withImageOverlayColorResource(ribbonColorFor(mark))
    }

    return builder.build()
  }

  fun fromSavedAyahs(context: Context, count: Int): QuranRow {
    return QuranRow.Builder()
      .withType(QuranRow.SAVED_AYAHS)
      .withText(context.getString(R.string.saved_ayahs))
      .withImageResource(R.drawable.ic_bookmark_filled_24)
      .withImageOverlayColorResource(R.color.unhighlighted_bookmark_color)
      .withItemCount(count)
      .build()
  }

  fun fromCollection(context: Context, tag: Tag, count: Int): QuranRow {
    return QuranRow.Builder()
      .withType(QuranRow.COLLECTION)
      .withText(CollectionNames.displayName(context, tag))
      .withCollection(tag)
      .withImageResource(collectionIcon(listOf(tag)))
      .withImageOverlayColorResource(R.color.unhighlighted_bookmark_color)
      .withItemCount(count)
      .build()
  }

  fun fromHighlightsHeader(context: Context, isCollapsed: Boolean): QuranRow {
    // no count on this one: each color carries its own, and the five colors never change
    return QuranRow.Builder()
      .withText(context.getString(R.string.highlights))
      .withType(QuranRow.HIGHLIGHTS_HEADER)
      .withCollapsedState(isCollapsed)
      .build()
  }

  fun fromHighlightColor(context: Context, color: HighlightColor, count: Int): QuranRow {
    return QuranRow.Builder()
      .withType(QuranRow.HIGHLIGHT_COLOR)
      .withText(context.getString(HighlightColors[color].nameResourceId))
      .withHighlightColor(color)
      .withImageResource(R.drawable.highlight_color_swatch)
      .withImageOverlayColorResource(listColorFor(color))
      .withItemCount(count)
      .build()
  }

  fun fromSuraHeader(context: Context, sura: Int): QuranRow {
    return QuranRow.Builder()
      .withType(QuranRow.HEADER)
      .withText(quranDisplayData.getSuraName(context, sura, true))
      .withSura(sura)
      .withItemCount(sura)
      .build()
  }

  fun fromHighlight(context: Context, highlight: Highlight, ayahText: String?): QuranRow {
    val sura = highlight.suraAyah.sura
    val ayah = highlight.suraAyah.ayah
    val page = quranInfo.getPageFromSuraAyah(sura, ayah).takeIf(quranInfo::isValidPage) ?: 1

    // without the arabic database there is no ayah text to show, so the row falls back to naming
    // the ayah in its title and to the page subtitle underneath, the way bookmark rows do
    val builder = QuranRow.Builder()
    val metadata: String
    if (ayahText == null) {
      builder.withText(quranDisplayData.getAyahString(sura, ayah, context))
      metadata = quranDisplayData.getPageSubtitle(context, page)
    } else {
      builder.withUthmaniText("$ayahText...")
      metadata = quranDisplayData.getAyahMetadata(sura, ayah, page, context)
    }

    return builder
      .withType(QuranRow.HIGHLIGHTED_AYAH)
      .withMetadata(withRelativeDate(context, metadata, highlight.timestamp.toEpochMilliseconds()))
      .withSura(sura)
      .withAyah(ayah)
      .withPage(page)
      .withImageResource(ribbonFor(AyahMark.Highlighted(highlight.color)))
      .withImageOverlayColorResource(ribbonColorFor(AyahMark.Highlighted(highlight.color)))
      .build()
  }

  private fun withRelativeDate(context: Context, details: String, timeInMillis: Long): String {
    val date = DateUtils.getRelativeTimeSpanString(
      timeInMillis,
      maxOf(System.currentTimeMillis(), timeInMillis + DateUtils.MINUTE_IN_MILLIS),
      DateUtils.MINUTE_IN_MILLIS
    )
    return context.getString(R.string.reading_bookmark_details, details, date)
  }

  @DrawableRes
  private fun ribbonFor(mark: AyahMark): Int {
    return when (mark) {
      AyahMark.Unhighlighted -> R.drawable.ic_bookmark_outline_24
      else -> R.drawable.ic_bookmark_filled_24
    }
  }

  @ColorRes
  private fun ribbonColorFor(mark: AyahMark): Int {
    return when (mark) {
      AyahMark.Bookmark -> R.color.ayah_bookmark_color
      AyahMark.Unhighlighted -> R.color.unhighlighted_bookmark_color
      is AyahMark.Highlighted -> listColorFor(mark.color)
    }
  }

  @ColorRes
  private fun listColorFor(highlightColor: HighlightColor): Int {
    return when (highlightColor) {
      HighlightColor.YELLOW -> R.color.highlight_list_yellow
      HighlightColor.GREEN -> R.color.highlight_list_green
      HighlightColor.BLUE -> R.color.highlight_list_blue
      HighlightColor.PINK -> R.color.highlight_list_pink
      HighlightColor.PURPLE -> R.color.highlight_list_purple
    }
  }
}
