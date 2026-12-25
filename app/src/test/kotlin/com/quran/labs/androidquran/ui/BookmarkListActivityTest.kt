package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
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
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit
import com.google.android.material.R as MaterialR

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BookmarkListActivityTest {
  private val main get() = shadowOf(Looper.getMainLooper())

  @Test
  fun `leaving Saved ayahs dismisses undo when the deletion is committed`() {
    val intent = BookmarkListActivity.savedAyahsIntent(RuntimeEnvironment.getApplication())
    withFirstRowSelected(intent) { controller ->
      val activity = controller.get()
      activity.findViewById<View>(R.id.cab_delete).performClick()
      main.idleFor(500, TimeUnit.MILLISECONDS)
      assertThat(activity.findViewById<View>(MaterialR.id.snackbar_action)).isNotNull()

      controller.pause().stop().restart().start().resume()
      main.idleFor(500, TimeUnit.MILLISECONDS)
      assertThat(activity.findViewById<View>(MaterialR.id.snackbar_action)).isNull()
    }
  }

  @Test
  fun `taking an ayah out of a collection doesn't call it deleted`() {
    val intent = BookmarkListActivity.collectionIntent(RuntimeEnvironment.getApplication(), "duas", "Duas")
    withFirstRowSelected(intent) { controller ->
      val activity = controller.get()
      val remove = activity.findViewById<View>(R.id.cab_delete)
      assertThat(remove.contentDescription).isEqualTo("Remove from collection")
      assertThat(activity.findViewById<View>(R.id.cab_tag_bookmark).contentDescription)
        .isEqualTo("Add to collection")

      remove.performClick()
      main.idleFor(500, TimeUnit.MILLISECONDS)
      assertThat(activity.findViewById<TextView>(MaterialR.id.snackbar_text).text.toString())
        .isEqualTo("Removed from collection")
    }
  }

  private fun withFirstRowSelected(
    intent: Intent,
    test: (ActivityController<BookmarkListActivity>) -> Unit
  ) {
    Robolectric.buildActivity(BookmarkListActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      val bookmarks = FakeBookmarksDao()
      bookmarks.setTags(listOf(Tag("duas", "Duas")))
      bookmarks.setBookmarks(listOf(Bookmark("saved", 2, 201, 31, tags = listOf("duas"))))
      activity.bookmarkListPresenter = BookmarkListPresenter(
        bookmarks, FakeHighlightsDao(), { error("No Arabic database") }, AppCoroutineScope()
      )
      controller.start().resume().visible()
      val list = activity.findViewById<RecyclerView>(R.id.recycler_view)
      runBlocking {
        withTimeout(5000) {
          while (list.childCount == 0) {
            main.idleFor(20, TimeUnit.MILLISECONDS)
            delay(10)
          }
        }
      }
      assertThat(list.getChildAt(0).performLongClick()).isTrue()
      test(controller)
    }
  }
}
