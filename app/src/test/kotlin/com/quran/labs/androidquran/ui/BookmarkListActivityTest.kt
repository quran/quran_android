package com.quran.labs.androidquran.ui

import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.Bookmark
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.presenter.bookmark.BookmarkListPresenter
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import com.google.android.material.R as MaterialR

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkListActivityTest {
  @Test
  fun `leaving Saved ayahs dismisses undo when the deletion is committed`() {
    val intent = BookmarkListActivity.savedAyahsIntent(RuntimeEnvironment.getApplication())
    Robolectric.buildActivity(BookmarkListActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      val bookmarks = FakeBookmarksDao()
      bookmarks.setBookmarks(listOf(Bookmark("saved", 2, 201, 31)))
      activity.bookmarkListPresenter = BookmarkListPresenter(
        bookmarks, FakeHighlightsDao(), { error("No Arabic database") }, AppCoroutineScope()
      )
      controller.start().resume().visible()
      val list = activity.findViewById<RecyclerView>(R.id.recycler_view)
      val main = shadowOf(Looper.getMainLooper())
      runBlocking {
        withTimeout(5000) {
          while (list.childCount == 0) {
            main.idleFor(20, TimeUnit.MILLISECONDS)
            delay(10)
          }
        }
      }
      assertThat(list.getChildAt(0).performLongClick()).isTrue()
      activity.findViewById<View>(R.id.cab_delete).performClick()
      main.idleFor(500, TimeUnit.MILLISECONDS)
      assertThat(activity.findViewById<View>(MaterialR.id.snackbar_action)).isNotNull()

      controller.pause().stop().restart().start().resume()
      main.idleFor(500, TimeUnit.MILLISECONDS)
      assertThat(activity.findViewById<View>(MaterialR.id.snackbar_action)).isNull()
    }
  }
}
