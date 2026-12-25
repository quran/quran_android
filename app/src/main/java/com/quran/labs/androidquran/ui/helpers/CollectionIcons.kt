package com.quran.labs.androidquran.ui.helpers

import androidx.annotation.DrawableRes
import com.quran.data.model.bookmark.Tag
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.presenter.bookmark.isOldPageBookmarks

/** A lone collection's own icon, or the tag for several at once. */
@DrawableRes
internal fun collectionIcon(collections: List<Tag>): Int {
  val collection = collections.singleOrNull()
  return when {
    collection == null -> R.drawable.ic_local_offer_24
    collection.isDefault -> R.drawable.ic_star_24
    collection.isOldPageBookmarks() -> R.drawable.ic_menu_book_24
    else -> R.drawable.ic_local_offer_24
  }
}
