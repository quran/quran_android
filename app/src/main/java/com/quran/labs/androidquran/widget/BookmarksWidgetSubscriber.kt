package com.quran.labs.androidquran.widget

import com.quran.data.dao.BookmarksDao
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

/**
 * Singleton that monitors for changes to bookmarks and triggers [BookmarksWidget] updates.
 * Bookmark changes are only monitored if at least one [BookmarksWidget] exists.
 */
@SingleIn(AppScope::class)
class BookmarksWidgetSubscriber @Inject constructor(
  private val bookmarksDao: BookmarksDao,
  private val migrator: () -> LegacyBookmarksMigrator,
  private val bookmarksWidgetUpdater: BookmarksWidgetUpdater
) {
  private var scope: CoroutineScope = MainScope()
  private var isSubscribed = false

  fun subscribeBookmarksWidgetIfNecessary() {
    if (bookmarksWidgetUpdater.checkForAnyBookmarksWidgets()) {
      subscribeBookmarksWidget()
    }
  }

  private fun subscribeBookmarksWidget() {
    if (isSubscribed) {
      return
    }

    isSubscribed = true
    scope = MainScope()
    // A tracked replay can clear the warning without inserting a new row.
    merge(bookmarksDao.changes, migrator().failure.drop(1))
      .onEach { bookmarksWidgetUpdater.updateBookmarksWidget() }
      .launchIn(scope)
  }

  fun onEnabledBookmarksWidget() {
    subscribeBookmarksWidget()
  }

  fun onDisabledBookmarksWidget() {
    scope.cancel()
    isSubscribed = false
  }
}
