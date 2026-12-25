package com.quran.page.common.data

import android.content.Context
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark

interface QuranNaming {
  fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean = true): String
  fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean): String
  fun getSuraAyahString(context: Context, sura: Int, ayah: Int): String
  fun getSuraPageString(context: Context, page: Int): String

  /** Localized page and juz', falling back to page one for an ayah outside this mushaf. */
  fun getPageSubtitle(context: Context, ayah: SuraAyah): String
}

/** Where [bookmark] is, or null if it isn't placed. */
fun QuranNaming.readingBookmarkLocation(context: Context, bookmark: ReadingBookmark): String? {
  return when (bookmark) {
    is AyahReadingBookmark -> getSuraAyahString(context, bookmark.sura, bookmark.ayah)
    is PageReadingBookmark -> getSuraPageString(context, bookmark.page)
    is EmptyReadingBookmark -> null
  }
}
