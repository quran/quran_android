package com.quran.labs.androidquran.ui.helpers

import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.Tag
import com.quran.labs.androidquran.R
import org.junit.Test

class CollectionIconsTest {
  private val favorites = Tag("1", "Favorites", isSystem = true, isDefault = true)
  private val duas = Tag("2", "Duas")
  private val oldPageBookmarks = Tag("3", "Old Page Bookmarks")

  @Test
  fun `each kind of collection has its own icon`() {
    assertThat(collectionIcon(listOf(favorites))).isEqualTo(R.drawable.ic_star_24)
    assertThat(collectionIcon(listOf(duas))).isEqualTo(R.drawable.ic_local_offer_24)
    assertThat(collectionIcon(listOf(oldPageBookmarks))).isEqualTo(R.drawable.ic_menu_book_24)
  }

  @Test
  fun `a collection named like Favorites is still a tag`() {
    assertThat(collectionIcon(listOf(Tag("4", "Favorites")))).isEqualTo(R.drawable.ic_local_offer_24)
  }

  @Test
  fun `an ayah in several collections shows the tag`() {
    assertThat(collectionIcon(listOf(favorites, duas))).isEqualTo(R.drawable.ic_local_offer_24)
    assertThat(collectionIcon(listOf(favorites, oldPageBookmarks))).isEqualTo(R.drawable.ic_local_offer_24)
  }
}
