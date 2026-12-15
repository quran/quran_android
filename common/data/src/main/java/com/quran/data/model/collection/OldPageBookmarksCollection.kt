package com.quran.data.model.collection

/** Shared storage/sync name for migrated page bookmarks; localize only when displaying it. */
object OldPageBookmarksCollection {
  const val NAME = "Old Page Bookmarks"

  fun matches(name: String): Boolean = name.trim().equals(NAME, ignoreCase = true)
}
