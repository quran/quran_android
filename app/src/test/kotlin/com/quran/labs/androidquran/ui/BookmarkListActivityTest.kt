package com.quran.labs.androidquran.ui

import android.content.Intent
import android.graphics.Rect
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.children
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.Tag
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.displayTime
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
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import androidx.appcompat.R as AppCompatR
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
  fun `Saved ayahs name each collection an ayah is in, Favorites included`() {
    val intent = BookmarkListActivity.savedAyahsIntent(RuntimeEnvironment.getApplication())
    withList(intent) { _, list ->
      val labels = list.getChildAt(0).findViewById<ViewGroup>(R.id.tags).children
        .map { (it as TextView).text.toString() }
      assertThat(labels.toList()).containsExactly("Duas", "Favorites")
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

  @Test
  fun `a tap on a time makes every time exact until the screen is left`() = withList(duas) { controller, list ->
    assertThat(list.times()).containsExactly("5 minutes ago", "3 hours ago").inOrder()

    list.tapTime(1)
    assertThat(list.times()).containsExactlyElementsIn(exactTimes).inOrder()
    assertThat(shadowOf(controller.get()).nextStartedActivity).isNull()
    list.tapTime(0)
    assertThat(list.times()).containsExactly("5 minutes ago", "3 hours ago").inOrder()

    list.tapTime(0)
    controller.pause().stop().restart().start().resume()
    list.settle()
    assertThat(list.times()).containsExactly("5 minutes ago", "3 hours ago").inOrder()
  }

  @Test
  @Config(qualifiers = "ar-rEG-ldrtl")
  fun `times can be tapped in a right to left layout`() = withList(duas) { _, list ->
    list.tapTime(0)
    assertThat(list.times()).containsExactlyElementsIn(exactTimes).inOrder()
  }

  @Test
  fun `a tap beside the time still opens the ayah`() = withList(duas) { controller, list ->
    val metadata = list.getChildAt(0).findViewById<View>(R.id.metadata)
    list.tap(0, metadata, x = 2f, y = metadata.height / 2f)
    assertThat(list.times()).contains("5 minutes ago")
    assertThat(shadowOf(controller.get()).nextStartedActivity).isNotNull()
  }

  @Test
  fun `a press on a time that turns into a scroll or a selection is forgotten`() = withList(duas) { controller, list ->
    list.tapTime(0, MotionEvent.ACTION_DOWN, MotionEvent.ACTION_CANCEL)
    list.getChildAt(0).performClick()
    assertThat(list.times()).contains("5 minutes ago")
    assertThat(shadowOf(controller.get()).nextStartedActivity).isNotNull()

    // keeps the same views for each row
    list.itemAnimator = null
    // held long enough to select the row
    list.tapTime(0, MotionEvent.ACTION_DOWN)
    assertThat(list.getChildAt(0).isActivated).isTrue()
    controller.get().findViewById<View>(AppCompatR.id.action_mode_close_button).performClick()
    list.settle()
    assertThat(list.getChildAt(0).isActivated).isFalse()
    list.getChildAt(0).performClick()
    assertThat(list.times()).contains("5 minutes ago")
    assertThat(shadowOf(controller.get()).nextStartedActivity).isNotNull()
  }

  @Test
  fun `a tap on a time while selecting selects the row`() = withFirstRowSelected(duas) { controller ->
    val list = controller.get().findViewById<RecyclerView>(R.id.recycler_view)
    list.settle()
    list.tapTime(1)
    assertThat(list.times()).contains("5 minutes ago")
    assertThat(list.getChildAt(1).isActivated).isTrue()
  }

  @Test
  fun `screen readers can switch the times from any row`() = withList(duas) { _, list ->
    fun perform(label: String) {
      val row = list.getChildAt(0)
      val action = row.createAccessibilityNodeInfo().actionList.single { it.label == label }
      assertThat(row.performAccessibilityAction(action.id, null)).isTrue()
      list.settle()
    }
    perform("Show exact times")
    assertThat(list.times()).containsExactlyElementsIn(exactTimes).inOrder()
    perform("Show relative times")
    assertThat(list.times()).contains("5 minutes ago")
  }

  private val duas get() = BookmarkListActivity.collectionIntent(RuntimeEnvironment.getApplication(), "duas", "Duas")
  private val savedAt = Clock.System.now().let { listOf(it - 5.minutes, it - 3.hours) }
  private val exactTimes get() = savedAt.map { displayTime(RuntimeEnvironment.getApplication(), it, isExact = true) }

  private fun RecyclerView.times() = (0 until childCount).map {
    getChildAt(it).findViewById<TextView>(R.id.metadata).text.toString().substringAfter(" · ").replace('\u00A0', ' ')
  }

  private fun RecyclerView.tapTime(position: Int, vararg actions: Int = TAP) {
    val metadata = getChildAt(position).findViewById<TextView>(R.id.metadata)
    val layout = metadata.layout
    val start = metadata.text.indexOf(" · ") + 3
    val x = (layout.getPrimaryHorizontal(start) + layout.getPrimaryHorizontal(metadata.text.length)) / 2
    tap(position, metadata, x, layout.height / 2f, *actions)
  }

  private fun RecyclerView.tap(position: Int, view: View, x: Float, y: Float, vararg actions: Int = TAP) {
    val row = getChildAt(position) as ViewGroup
    val point = Rect(x.toInt(), y.toInt(), 0, 0).also { row.offsetDescendantRectToMyCoords(view, it) }
    val now = SystemClock.uptimeMillis()
    for (action in actions) {
      row.dispatchTouchEvent(MotionEvent.obtain(now, now, action, point.left.toFloat(), point.top.toFloat(), 0))
    }
    settle()
  }

  private fun RecyclerView.settle() {
    main.idleFor(500, TimeUnit.MILLISECONDS)
    measure(
      View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
    )
    layout(left, top, right, bottom)
  }

  private fun withFirstRowSelected(
    intent: Intent,
    test: (ActivityController<BookmarkListActivity>) -> Unit
  ) = withList(intent) { controller, list ->
    assertThat(list.getChildAt(0).performLongClick()).isTrue()
    test(controller)
  }

  private fun withList(
    intent: Intent,
    test: (ActivityController<BookmarkListActivity>, RecyclerView) -> Unit
  ) {
    Robolectric.buildActivity(BookmarkListActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      val bookmarks = FakeBookmarksDao()
      bookmarks.setTags(listOf(Tag("duas", "Duas")))
      bookmarks.setBookmarks(
        listOf(
          Bookmark("saved", 2, 201, 31, savedAt[0].epochSeconds, tags = listOf("duas")),
          Bookmark("older", 3, 8, 50, savedAt[1].epochSeconds, tags = listOf("duas"))
        )
      )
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
      test(controller, list)
    }
  }

  private companion object {
    val TAP = intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)
  }
}
