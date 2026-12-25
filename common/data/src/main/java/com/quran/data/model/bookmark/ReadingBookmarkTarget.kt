package com.quran.data.model.bookmark

import com.quran.data.model.SuraAyah

sealed interface ReadingBookmarkTarget {
  /** [otherPage] is the page shown beside [page], where a bookmark also counts as here. */
  data class Page(val page: Int, val otherPage: Int? = null) : ReadingBookmarkTarget
  data class Ayah(val suraAyah: SuraAyah) : ReadingBookmarkTarget
}

fun ReadingBookmark.isAt(target: ReadingBookmarkTarget): Boolean {
  return when (this) {
    is PageReadingBookmark ->
      target is ReadingBookmarkTarget.Page && (page == target.page || page == target.otherPage)
    is AyahReadingBookmark -> target is ReadingBookmarkTarget.Ayah && asSuraAyah() == target.suraAyah
    is EmptyReadingBookmark -> false
  }
}
