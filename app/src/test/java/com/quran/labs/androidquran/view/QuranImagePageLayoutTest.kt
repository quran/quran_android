package com.quran.labs.androidquran.view

import android.app.Activity
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.FrameLayout
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener.EventType
import com.quran.labs.androidquran.ui.util.PageController
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranImagePageLayoutTest {
  private val controller = RecordingPageController()
  private lateinit var pager: RecordingPager
  private lateinit var page: QuranImagePageLayout

  @Before
  fun setup() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    page = QuranImagePageLayout(activity)
    page.setPageController(controller, 1, 0)
    pager = RecordingPager(activity)
    pager.addView(page)
  }

  @Test
  fun `dragging after a long press reports the drag and keeps the pager still`() {
    touch(MotionEvent.ACTION_DOWN, 100f)
    waitForLongPress()
    assertThat(pager.isInterceptDisallowed).isTrue()

    touch(MotionEvent.ACTION_MOVE, 300f)
    touch(MotionEvent.ACTION_MOVE, 100f)
    touch(MotionEvent.ACTION_UP, 100f)

    assertThat(controller.events).containsExactly(
      EventType.LONG_PRESS,
      EventType.LONG_PRESS_DRAG,
      EventType.LONG_PRESS_DRAG,
      EventType.LONG_PRESS_END
    ).inOrder()
  }

  @Test
  fun `small movement during a long press is ignored`() {
    touch(MotionEvent.ACTION_DOWN, 100f)
    waitForLongPress()
    touch(MotionEvent.ACTION_MOVE, 102f)
    touch(MotionEvent.ACTION_UP, 102f)

    assertThat(controller.events)
      .containsExactly(EventType.LONG_PRESS, EventType.LONG_PRESS_END)
      .inOrder()
  }

  @Test
  fun `a swipe is left to the pager`() {
    touch(MotionEvent.ACTION_DOWN, 100f)
    touch(MotionEvent.ACTION_MOVE, 300f)
    waitForLongPress()
    touch(MotionEvent.ACTION_UP, 300f)

    assertThat(pager.isInterceptDisallowed).isFalse()
    assertThat(controller.events).isEmpty()
  }

  @Test
  fun `QuranPageLayout prewarmBordersSync caches day and night borders off draw path`() {
    QuranPageLayout.clearBorderCacheForTest()
    assertThat(QuranPageLayout.areBordersPrewarmedForTest(false)).isFalse()
    assertThat(QuranPageLayout.areBordersPrewarmedForTest(true)).isFalse()

    QuranPageLayout.prewarmBordersSync(page.context, false)
    assertThat(QuranPageLayout.areBordersPrewarmedForTest(false)).isTrue()
    assertThat(QuranPageLayout.areBordersPrewarmedForTest(true)).isFalse()

    QuranPageLayout.prewarmBordersSync(page.context, true)
    assertThat(QuranPageLayout.areBordersPrewarmedForTest(true)).isTrue()
  }

  @Test
  fun `SlidingUpPanelLayout fast-path skips intercept cleanly when sliding is disabled`() {
    val panel = SlidingUpPanelLayout(page.context)
    panel.setSlidingEnabled(false)
    val now = SystemClock.uptimeMillis()
    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 100f, 100f, 0)
    val move = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, 160f, 100f, 0)
    val up = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, 160f, 100f, 0)
    try {
      assertThat(panel.onInterceptTouchEvent(down)).isFalse()
      assertThat(panel.onInterceptTouchEvent(move)).isFalse()
      assertThat(panel.onInterceptTouchEvent(up)).isFalse()
    } finally {
      down.recycle()
      move.recycle()
      up.recycle()
    }
  }

  private fun touch(action: Int, y: Float) {
    val now = SystemClock.uptimeMillis()
    val event = MotionEvent.obtain(now, now, action, 100f, y, 0)
    page.getImageView().dispatchTouchEvent(event)
    event.recycle()
  }

  private fun waitForLongPress() {
    shadowOf(Looper.getMainLooper())
      .idleFor(Duration.ofMillis(ViewConfiguration.getLongPressTimeout() * 2L))
  }

  private class RecordingPager(activity: Activity) : FrameLayout(activity) {
    var isInterceptDisallowed = false

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
      isInterceptDisallowed = disallowIntercept
    }
  }

  private class RecordingPageController : PageController {
    val events = mutableListOf<EventType>()

    override fun handleTouchEvent(event: MotionEvent, eventType: EventType, page: Int): Boolean {
      events.add(eventType)
      return true
    }

    override fun handleRetryClicked() {}
    override fun onScrollChanged(y: Float) {}
    override fun handleLongPress(suraAyah: SuraAyah) {}
    override fun endAyahMode() {}
  }
}
