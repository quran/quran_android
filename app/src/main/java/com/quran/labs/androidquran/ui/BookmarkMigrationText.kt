package com.quran.labs.androidquran.ui

import android.content.res.Resources
import androidx.annotation.StringRes
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator

@get:StringRes
internal val LegacyBookmarksMigrator.Failure.titleRes: Int
  get() = if (storageFull) R.string.bookmark_migration_storage_title else R.string.bookmark_migration_title

internal fun LegacyBookmarksMigrator.Failure.message(resources: Resources): String {
  val message = resources.getString(
    when {
      damaged -> R.string.bookmark_migration_damaged
      storageFull -> R.string.bookmark_migration_storage
      else -> R.string.bookmark_migration_message
    }
  )
  return if (canRetry || damaged) {
    message
  } else {
    message + "\n\n" + resources.getString(R.string.bookmark_migration_on_restart)
  }
}
