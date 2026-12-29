package com.quran.labs.androidquran.ui.helpers

import android.content.Context
import android.text.BidiFormatter
import android.text.TextDirectionHeuristics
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

  fun fromCollectionsHeader(context: Context, isInUse: Boolean): QuranRow {
    return QuranRow.Builder()
      .withText(context.getString(AyahBookmarkR.string.ayahbookmark_collections_header))
      .withMetadata(if (isInUse) null else context.getString(R.string.collections_description))
      .withType(QuranRow.COLLECTIONS_HEADER)
      .build()
  }

  fun fromReadingBookmarksHeader(context: Context, canAdd: Boolean, isInUse: Boolean): QuranRow {
    return QuranRow.Builder()
      .withText(context.getString(R.string.reading_bookmarks))
      .withMetadata(if (isInUse) null else context.getString(R.string.reading_bookmarks_description))
      .withType(if (canAdd) QuranRow.READING_BOOKMARKS_HEADER else QuranRow.HEADER)
      .build()
  }

  fun fromReadingBookmarkHeader(context: Context, count: Int): QuranRow {
    return QuranRow.Builder()
      .withText(
        context.resources.getQuantityString(R.plurals.plural_reading_bookmarks, count)
      )
      .withType(QuranRow.HEADER)
      .build()
  }

  fun fromCurrentPage(context: Context, page: Int, timestamp: Instant): QuranRow {
    return QuranRow.Builder()
      .withSuraList(quranDisplayData.getAllSuraNamesForPageString(context, page))
      .withMetadata(quranDisplayData.getJuzDisplayStringForPage(context, page))
      .withTime(timestamp)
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
    val juz: Int
    val builder = when (readingBookmark) {
      is PageReadingBookmark -> {
        val page = readingBookmark.page.takeIf(quranInfo::isValidPage) ?: 1
        juz = quranInfo.getJuzForDisplayFromPage(page)
        QuranRow.Builder()
          .withSuraList(quranDisplayData.getAllSuraNamesForPageString(context, page))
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
        QuranRow.Builder()
          .withText(quranDisplayData.getAyahString(readingBookmark.sura, readingBookmark.ayah, context))
          .withType(QuranRow.AYAH_READING_BOOKMARK)
          .withSura(readingBookmark.sura)
          .withAyah(readingBookmark.ayah)
          .withPage(page)
      }

      is EmptyReadingBookmark -> {
        val notPlaced = context.getString(AyahBookmarkR.string.readingbookmark_not_placed)
        val isUnnamed = isOnlyOne && readingBookmark.name.isNullOrBlank()
        return QuranRow.Builder()
          .withText(if (isUnnamed) notPlaced else name)
          .withMetadata(if (isUnnamed) context.getString(R.string.reading_bookmark_tap_to_place) else notPlaced)
          .withType(QuranRow.PAGE_READING_BOOKMARK)
          .withReadingBookmarkType(readingBookmark.slot)
          .withImageResource(R.drawable.ic_bookmark_outline_24)
          .withImageOverlayColorResource(ReadingBookmarkSlots[readingBookmark.slot].colorResourceId)
          .withImageContentDescription(if (isUnnamed) name else null)
          .build()
      }
    }

    val juzDescription =
      context.getString(R.string.juz2_description, QuranUtils.getLocalizedNumber(juz))
    // so a name in the other direction doesn't turn the whole line around
    val isRtl = TextDirectionHeuristics.FIRSTSTRONG_LTR.isRtl(juzDescription, 0, juzDescription.length)
    val wrappedName = BidiFormatter.getInstance(isRtl).unicodeWrap(name)
    val details = context.getString(R.string.reading_bookmark_details, wrappedName, juzDescription)
    return builder
      .withReadingBookmarkType(readingBookmark.slot)
      .withMetadata(details)
      .withTime(readingBookmark.timestamp)
      .withImageResource(R.drawable.ic_bookmark_filled_24)
      .withImageOverlayColorResource(ReadingBookmarkSlots[readingBookmark.slot].colorResourceId)
      .build()
  }

  @JvmOverloads
  fun fromBookmark(context: Context, bookmark: Bookmark, mark: AyahMark = AyahMark.Bookmark): QuranRow {
    val builder = QuranRow.Builder()

    if (bookmark.isPageBookmark()) {
      val sura = quranInfo.getSuraNumberFromPage(bookmark.page)
      builder.withSuraList(quranDisplayData.getAllSuraNamesForPageString(context, bookmark.page))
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
        .withMetadata(metadata)
        .withTime(Instant.fromEpochSeconds(bookmark.timestamp))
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

  fun fromHighlightsHeader(context: Context, isInUse: Boolean): QuranRow {
    return QuranRow.Builder()
      .withText(context.getString(R.string.highlights))
      .withMetadata(if (isInUse) null else context.getString(R.string.highlights_description))
      .withType(QuranRow.HIGHLIGHTS_HEADER)
      .build()
  }

  fun fromHighlights(counts: Map<HighlightColor, Int>): QuranRow {
    return QuranRow.Builder()
      .withType(QuranRow.HIGHLIGHTS)
      .withHighlightCounts(counts)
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
      .withMetadata(metadata)
      .withTime(highlight.timestamp)
      .withSura(sura)
      .withAyah(ayah)
      .withPage(page)
      .withImageResource(ribbonFor(AyahMark.Highlighted(highlight.color)))
      .withImageOverlayColorResource(ribbonColorFor(AyahMark.Highlighted(highlight.color)))
      .build()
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
      is AyahMark.Highlighted -> HighlightTypes.listColor(mark.color)
    }
  }
}
