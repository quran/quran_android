package com.quran.mobile.feature.notes

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.view.MotionEvent
import android.view.MotionEvent.PointerCoords
import android.view.MotionEvent.PointerProperties
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class NotesTabLayoutTest {
  private val context = ApplicationProvider.getApplicationContext<Context>().apply {
    applicationInfo.flags = applicationInfo.flags or ApplicationInfo.FLAG_SUPPORTS_RTL
  }

  @Test fun `the pager only gets quick swipes toward the previous tab`() {
    assertThat(pagerCanIntercept(0f to 0f)).isFalse()
    assertThat(pagerCanIntercept(40f to 0f)).isTrue()
    assertThat(pagerCanIntercept(-40f to 0f)).isFalse()
    assertThat(pagerCanIntercept(40f to 60f)).isFalse()
    assertThat(pagerCanIntercept(40f to 0f, stepMs = 1_000)).isFalse()
  }

  @Test fun `right to left mirrors the direction`() {
    assertThat(pagerCanIntercept(-40f to 0f, direction = View.LAYOUT_DIRECTION_RTL)).isTrue()
    assertThat(pagerCanIntercept(40f to 0f, direction = View.LAYOUT_DIRECTION_RTL)).isFalse()
  }

  @Test fun `changing direction partway does not switch between deleting and paging`() {
    assertThat(pagerCanIntercept(-40f to 0f, 60f to 0f)).isFalse()
    assertThat(pagerCanIntercept(40f to 0f, -60f to 0f)).isTrue()
    assertThat(pagerCanIntercept(0f to 40f, 60f to 40f)).isFalse()
  }

  @Test fun `a second finger keeps the pager out until the next touch`() {
    var canIntercept = true
    val pager = object : FrameLayout(context) {
      override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        canIntercept = !disallowIntercept
      }
    }
    val tab = NotesTabLayout(context) {}.apply { addView(View(context).apply { isClickable = true }) }
    pager.addView(tab)
    tab.layout(0, 0, 400, 400)

    tab.touch(MotionEvent.ACTION_DOWN, 0 to 100f)
    tab.touch(MotionEvent.ACTION_POINTER_DOWN or (1 shl MotionEvent.ACTION_POINTER_INDEX_SHIFT), 0 to 100f, 1 to 250f)
    tab.touch(MotionEvent.ACTION_POINTER_UP, 0 to 100f, 1 to 250f)
    tab.touch(MotionEvent.ACTION_MOVE, 1 to 300f)
    assertThat(canIntercept).isFalse()
    tab.touch(MotionEvent.ACTION_UP, 1 to 300f)

    tab.touch(MotionEvent.ACTION_DOWN, 0 to 100f)
    tab.touch(MotionEvent.ACTION_MOVE, 0 to 150f)
    assertThat(canIntercept).isTrue()
  }

  private fun View.touch(action: Int, vararg fingers: Pair<Int, Float>) {
    val properties = fingers.map { (finger, _) -> PointerProperties().apply { id = finger } }.toTypedArray()
    val coordinates = fingers.map { (_, left) ->
      PointerCoords().apply {
        x = left
        y = 200f
      }
    }.toTypedArray()
    val now = SystemClock.uptimeMillis()
    dispatchTouchEvent(
      MotionEvent.obtain(now, now, action, fingers.size, properties, coordinates, 0, 0, 1f, 1f, 0, 0, 0, 0)
    )
  }

  /** Drags by each offset from the start, across content that claims every move as a note row does. */
  private fun pagerCanIntercept(
    vararg offsets: Pair<Float, Float>,
    stepMs: Long = 20,
    direction: Int = View.LAYOUT_DIRECTION_LTR
  ): Boolean {
    var canIntercept = true
    val pager = object : FrameLayout(context) {
      override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        canIntercept = !disallowIntercept
      }
    }
    val row = object : View(context) {
      override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_MOVE) parent.requestDisallowInterceptTouchEvent(true)
        return true
      }
    }
    val tab = NotesTabLayout(context) {}.apply {
      layoutDirection = direction
      addView(row)
    }
    pager.addView(tab)
    for (view in listOf(pager, tab, row)) view.layout(0, 0, 400, 400)

    val down = SystemClock.uptimeMillis()
    tab.dispatchTouchEvent(MotionEvent.obtain(down, down, MotionEvent.ACTION_DOWN, 200f, 200f, 0))
    offsets.forEachIndexed { index, (dx, dy) ->
      val time = down + (index + 1) * stepMs
      tab.dispatchTouchEvent(MotionEvent.obtain(down, time, MotionEvent.ACTION_MOVE, 200f + dx, 200f + dy, 0))
    }
    return canIntercept
  }
}
