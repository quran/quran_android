package com.quran.labs.androidquran.widget

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService.RemoteViewsFactory
import androidx.core.content.ContextCompat
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.dao.BookmarksDao
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.ui.helpers.QuranRowFactory
import com.quran.labs.androidquran.ui.PagerActivity
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * [RemoteViewsFactory] implementation responsible for providing a list of bookmark views to be
 * displayed in [BookmarksWidget].
 */
class BookmarksWidgetListProvider(private val context: Context) : RemoteViewsFactory {

  private class Data(val rows: List<QuranRow>, val pending: Boolean)
  private var data: Data? = null

  @Inject
  lateinit var quranRowFactoryProvider: () -> QuranRowFactory

  @Inject
  lateinit var bookmarksDao: BookmarksDao

  @Inject
  lateinit var legacyBookmarksMigrator: LegacyBookmarksMigrator

  init {
    (context.applicationContext as QuranApplication).applicationComponent.inject(this)
  }

  // A new factory can be queried without onDataSetChanged. Defer the first load until
  // a collection callback, away from service creation on the main thread.
  @Synchronized
  private fun load(refresh: Boolean = false): Data {
    if (!refresh) data?.let { return it }
    return runBlocking(Dispatchers.IO) {
      val pending = !legacyBookmarksMigrator.migrateIfNeeded()
      val factory = quranRowFactoryProvider()
      val rows = bookmarksDao.bookmarks(BookmarkSortOrder.SORT_LOCATION)
        .map { factory.fromBookmark(context.applicationContext, it) }
      Data(rows, pending)
    }.also { data = it }
  }

  override fun onCreate() = Unit
  override fun onDestroy() = Unit

  override fun onDataSetChanged() {
    load(refresh = true)
  }

  override fun getCount() = load().run { rows.size + if (pending) 1 else 0 }

  override fun getItemId(position: Int) = position.toLong()

  override fun hasStableIds() = false

  override fun getViewAt(position: Int): RemoteViews {
    val snapshot = load()
    val item = snapshot.rows.getOrNull(if (snapshot.pending) position - 1 else position)
    if (item == null) {
      // A host can still request an old position just after recovery removed the reminder.
      return RemoteViews(context.packageName, R.layout.bookmark_migration_pending).apply {
        setTextColor(R.id.migration_pending, Color.WHITE)
        if (!snapshot.pending || position != 0) setViewVisibility(R.id.migration_pending, View.GONE)
      }
    }
    val remoteView = RemoteViews(context.packageName, R.layout.bookmarks_widget_list_row)
    remoteView.setTextViewText(R.id.sura_title, item.text)
    remoteView.setTextViewText(R.id.sura_meta_data, item.metadata)
    remoteView.setImageViewResource(R.id.widget_favorite_icon, item.imageResource)
    if (item.imageFilterColorResource == null) {
      // If a color filter isn't set, then sometimes the color filter of bookmarks can crossover into each other
      remoteView.setInt(R.id.widget_favorite_icon, "setColorFilter", Color.WHITE)
    } else {
      val imageFilterColor = ContextCompat.getColor(context, item.imageFilterColorResource)
      remoteView.setInt(R.id.widget_favorite_icon, "setColorFilter", imageFilterColor)
    }
    val fillInIntent = Intent().apply {
      putExtras(Bundle().apply {
        putInt("page", item.bookmark.page)
        putExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, item.bookmark.sura)
        putExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, item.bookmark.ayah)
      })
    }
    remoteView.setOnClickFillInIntent(R.id.widget_item, fillInIntent)
    return remoteView
  }

  override fun getLoadingView() = null

  override fun getViewTypeCount() = 2
}
