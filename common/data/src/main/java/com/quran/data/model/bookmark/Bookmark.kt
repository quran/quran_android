package com.quran.data.model.bookmark

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class Bookmark @JvmOverloads constructor(
  val id: String,
  // sura and ayah are nullable for page bookmarks
  val sura: Int?,
  val ayah: Int?,
  val page: Int,
  val timestamp: Long = System.currentTimeMillis(),
  val tags: List<String> = emptyList(),
  val ayahText: String? = null,
  /** Backup-only membership. Live bookmarks use [tags]. Ayahs from older backups omit this and restore as Favorites. */
  val isFavorite: Boolean? = null,
  /** Backup-only, like [isFavorite]: when the ayah joined Favorites, if that isn't [timestamp]. */
  val favoriteTimestamp: Long? = null,
  /** When the ayah joined each of its [tags]. Backups leave out those that match [timestamp]. */
  val tagTimestamps: Map<String, Long>? = null
) {

  fun isPageBookmark() = sura == null && ayah == null

  fun withTags(tagIds: List<String>): Bookmark {
    return this.copy(tags = mutableListOf<String>().apply { addAll(tagIds) })
  }

  fun withAyahText(ayahText: String): Bookmark {
    return this.copy(ayahText = ayahText)
  }

  fun getCommaSeparatedValues(tagsList: List<Tag>) =
    "bookmark, $sura, $ayah, $page, $timestamp, ${getSemiColonSeparatedTags(tagsList)},"

  private fun getSemiColonSeparatedTags(tagsList: List<Tag>) =
    tags.map { tagsList.find { tag -> tag.id == it }?.name }
      .reduceOrNull { tags, tag -> "$tags$tag|" }
}
