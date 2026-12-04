package androidx.viewpager.widget

import android.app.Activity
import android.os.Parcelable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33], qualifiers = "w411dp-h915dp-280dpi")
@RunWith(RobolectricTestRunner::class)
class NonRestoringViewPagerSwipeTest {

  @Test
  fun `installs snappy cubic scroller and lowers touch slop to scaledTouchSlop`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val pager = NonRestoringViewPager(activity)
    val vc = ViewConfiguration.get(activity)

    assertThat(pager.isSnappyScrollerInstalledForTest()).isTrue()
    assertThat(pager.getEffectiveTouchSlopForTest()).isEqualTo(vc.scaledTouchSlop)
    assertThat(pager.getEffectiveTouchSlopForTest()).isLessThan(vc.scaledPagingTouchSlop)
  }

  @Test
  fun `computeSettleDurationMs eliminates 600ms lag across all swipe velocities and short remainders`() {
    val width = 720
    val density = 1.75f

    // 0px displacement -> 0ms
    assertThat(NonRestoringViewPager.computeSettleDurationMs(0, width, 0, density)).isEqualTo(0)

    // Ultra-fast flick (320px left @ 8000 px/s) -> clamps cleanly to 100ms floor
    val ultraFast = NonRestoringViewPager.computeSettleDurationMs(320, width, 8000, density)
    assertThat(ultraFast).isEqualTo(NonRestoringViewPager.MIN_SETTLE_DURATION_MS)

    // Fast flick (360px left @ 3500 px/s) -> crisp ~129ms
    val fastFlick = NonRestoringViewPager.computeSettleDurationMs(360, width, 3500, density)
    assertThat(fastFlick).isAtLeast(100)
    assertThat(fastFlick).isAtMost(140)

    // Normal human swipe (340px left @ 1200 px/s) -> ~175ms (down from 600ms!)
    val normalSwipe = NonRestoringViewPager.computeSettleDurationMs(340, width, 1200, density)
    assertThat(normalSwipe).isAtLeast(150)
    assertThat(normalSwipe).isAtMost(195)

    // Drag 85% across (only 110px remaining!) -> <= 150ms (down from 622ms!)
    val shortRemainder = NonRestoringViewPager.computeSettleDurationMs(110, width, 400, density)
    assertThat(shortRemainder).isAtLeast(100)
    assertThat(shortRemainder).isAtMost(150)

    // Cancel snap-back / zero-velocity full page -> capped at 210ms (down from 611ms!)
    val fullPageZeroVel = NonRestoringViewPager.computeSettleDurationMs(width, width, 0, density)
    assertThat(fullPageZeroVel).isEqualTo(NonRestoringViewPager.MAX_SINGLE_PAGE_SETTLE_DURATION_MS)

    // Multi-page programmatic smooth scroll -> capped at 260ms
    val multiPage = NonRestoringViewPager.computeSettleDurationMs(width * 5, width, 0, density)
    assertThat(multiPage).isEqualTo(NonRestoringViewPager.MAX_MULTI_PAGE_SETTLE_DURATION_MS)
  }

  @Test
  fun `cubic ease-out interpolator is smooth, monotonic, and free of quintic dead tail`() {
    val interp = NonRestoringViewPager.CUBIC_EASE_OUT_INTERPOLATOR
    assertThat(interp.getInterpolation(0f)).isWithin(0.0001f).of(0f)
    assertThat(interp.getInterpolation(0.5f)).isWithin(0.0001f).of(0.875f)
    assertThat(interp.getInterpolation(1f)).isWithin(0.0001f).of(1f)

    var prev = 0f
    for (i in 1..20) {
      val value = interp.getInterpolation(i / 20f)
      assertThat(value).isGreaterThan(prev)
      prev = value
    }
  }

  @Test
  fun `smoothScrollTo starts snappy scroller with bounded duration under 210ms`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val pager = attachAndLayoutPager(activity, verticallyScrollableChild = false)

    pager.smoothScrollTo(720, 0, 1200)
    val normalDuration = pager.getLastSettleDurationMsForTest()
    assertThat(normalDuration).isAtLeast(NonRestoringViewPager.MIN_SETTLE_DURATION_MS)
    assertThat(normalDuration).isAtMost(NonRestoringViewPager.MAX_SINGLE_PAGE_SETTLE_DURATION_MS)

    val shortPager = attachAndLayoutPager(activity, verticallyScrollableChild = false)
    shortPager.scrollTo(610, 0)
    shortPager.smoothScrollTo(720, 0, 400)
    val shortDuration = shortPager.getLastSettleDurationMsForTest()
    assertThat(shortDuration).isAtLeast(NonRestoringViewPager.MIN_SETTLE_DURATION_MS)
    assertThat(shortDuration).isAtMost(150)
  }

  @Test
  fun `onInterceptTouchEvent captures 30-degree thumb arc on non-scrollable Mushaf page while preserving taps and vertical gestures`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val pager = attachAndLayoutPager(activity, verticallyScrollableChild = false)
    val slop = pager.getEffectiveTouchSlopForTest()
    val now = SystemClock.uptimeMillis()

    // 1. Small tap (< slop) must NOT be intercepted
    val tapDown = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 300f, 500f, 0)
    val tapMove = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, 300f + slop * 0.4f, 500f + 2f, 0)
    val tapUp = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_UP, 300f + slop * 0.4f, 500f + 2f, 0)
    try {
      assertThat(pager.onInterceptTouchEvent(tapDown)).isFalse()
      assertThat(pager.onInterceptTouchEvent(tapMove)).isFalse()
      assertThat(pager.onInterceptTouchEvent(tapUp)).isFalse()
    } finally {
      tapDown.recycle()
      tapMove.recycle()
      tapUp.recycle()
    }

    // 2. Natural ~31-degree thumb arc (dx = slop + 18, dy = dx * 0.6) MUST be intercepted
    val dx = slop + 18f
    val dy = dx * 0.6f // ~31 degrees (> ViewPager's legacy 26.5° cutoff, < 45°)
    val arcDown = MotionEvent.obtain(now + 100, now + 100, MotionEvent.ACTION_DOWN, 300f, 500f, 0)
    val arcMove = MotionEvent.obtain(now + 100, now + 116, MotionEvent.ACTION_MOVE, 300f + dx, 500f + dy, 0)
    val arcCancel = MotionEvent.obtain(now + 100, now + 132, MotionEvent.ACTION_CANCEL, 300f + dx, 500f + dy, 0)
    try {
      assertThat(pager.onInterceptTouchEvent(arcDown)).isFalse()
      assertThat(pager.onInterceptTouchEvent(arcMove)).isTrue()
      pager.onInterceptTouchEvent(arcCancel)
    } finally {
      arcDown.recycle()
      arcMove.recycle()
      arcCancel.recycle()
    }

    // 3. Predominantly vertical drag (dy > dx) must NOT be intercepted as horizontal swipe
    val vertDown = MotionEvent.obtain(now + 200, now + 200, MotionEvent.ACTION_DOWN, 300f, 500f, 0)
    val vertMove = MotionEvent.obtain(now + 200, now + 216, MotionEvent.ACTION_MOVE, 300f + 8f, 500f + slop + 20f, 0)
    val vertCancel = MotionEvent.obtain(now + 200, now + 232, MotionEvent.ACTION_CANCEL, 300f + 8f, 500f + slop + 20f, 0)
    try {
      assertThat(pager.onInterceptTouchEvent(vertDown)).isFalse()
      assertThat(pager.onInterceptTouchEvent(vertMove)).isFalse()
      pager.onInterceptTouchEvent(vertCancel)
    } finally {
      vertDown.recycle()
      vertMove.recycle()
      vertCancel.recycle()
    }
  }

  @Test
  fun `onInterceptTouchEvent preserves vertical scrolling when child can scroll vertically`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val pager = attachAndLayoutPager(activity, verticallyScrollableChild = true)
    val slop = pager.getEffectiveTouchSlopForTest()
    val now = SystemClock.uptimeMillis()

    assertThat(NonRestoringViewPager.canChildScrollVertically(pager, false, 300, 500)).isTrue()

    // 32-degree diagonal move over vertically scrollable child must NOT be stolen by 45° widening
    val dx = slop + 20f
    val dy = dx * 0.62f
    val down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 300f, 500f, 0)
    val move = MotionEvent.obtain(now, now + 16, MotionEvent.ACTION_MOVE, 300f + dx, 500f + dy, 0)
    val cancel = MotionEvent.obtain(now, now + 32, MotionEvent.ACTION_CANCEL, 300f + dx, 500f + dy, 0)
    try {
      assertThat(pager.onInterceptTouchEvent(down)).isFalse()
      assertThat(pager.onInterceptTouchEvent(move)).isFalse()
      pager.onInterceptTouchEvent(cancel)
    } finally {
      down.recycle()
      move.recycle()
      cancel.recycle()
    }
  }

  @Test
  fun `dual-page landscape mode still suppresses state restore page jump`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val pager = attachAndLayoutPager(activity, verticallyScrollableChild = false)
    pager.setIsDualPagesInLandscape(true)
    pager.setCurrentItem(2, false)
    val saved: Parcelable? = pager.onSaveInstanceState()

    val restoredPager = attachAndLayoutPager(activity, verticallyScrollableChild = false)
    restoredPager.setIsDualPagesInLandscape(true)
    restoredPager.onRestoreInstanceState(saved)
    assertThat(restoredPager.currentItem).isEqualTo(0)
  }

  private fun attachAndLayoutPager(
    activity: Activity,
    verticallyScrollableChild: Boolean
  ): NonRestoringViewPager {
    val pager = NonRestoringViewPager(activity)
    pager.adapter = object : PagerAdapter() {
      override fun getCount(): Int = 3
      override fun isViewFromObject(view: View, obj: Any): Boolean = view === obj
      override fun instantiateItem(container: ViewGroup, position: Int): Any {
        val child: View = if (verticallyScrollableChild) {
          ScrollView(container.context).apply {
            addView(
              View(container.context).apply { minimumHeight = 4000 },
              FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 4000)
            )
          }
        } else {
          FrameLayout(container.context)
        }
        container.addView(child)
        return child
      }

      override fun destroyItem(container: ViewGroup, position: Int, obj: Any) {
        container.removeView(obj as View)
      }
    }
    activity.setContentView(pager)
    pager.measure(
      View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(1604, View.MeasureSpec.EXACTLY)
    )
    pager.layout(0, 0, 720, 1604)
    return pager
  }
}
