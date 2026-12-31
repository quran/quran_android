package com.quran.labs.androidquran.view

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.graphics.drawable.toDrawable
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener.EventType
import com.quran.labs.androidquran.ui.util.PageController
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.page.common.ribbon.PageRibbon
import com.quran.page.common.ribbon.PageRibbonFactory
import com.quran.page.common.ribbon.PageRibbonSpace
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
  fun `the ribbon gets the room beside the fold, on either side`() {
    val rightPage = pageWithRibbon(77)
    layOut(rightPage)
    assertThat(ribbon.space).isNull()

    showImage(rightPage)
    layOut(rightPage)
    // the line on the fold, then the text's share of the image
    val space = PageRibbonSpace(
      isFoldOnLeft = true, hasFacingPage = false, margin = 1 + 40, labelStart = 1 + 20, labelTop = 0, textTop = 115
    )
    assertThat(ribbon.space).isEqualTo(space)

    val leftPage = pageWithRibbon(78)
    showImage(leftPage)
    layOut(leftPage)
    // the image is centered in one more pixel here
    assertThat(ribbon.space).isEqualTo(space.copy(isFoldOnLeft = false, margin = 21, labelStart = 21))
  }

  @Test
  fun `the ribbon stays clear of the frame on the first page`() {
    val firstPage = pageWithRibbon(1)
    showImage(firstPage)
    layOut(firstPage)
    assertThat(ribbon.space?.margin).isEqualTo(1)
  }

  @Test
  fun `only the label beside the fold moves over, and it moves back`() {
    val rightPage = pageWithRibbon(77)
    showImage(rightPage)
    layOut(rightPage)
    val (sura, juz) = labelsOf(rightPage)

    moveLabel(12)
    assertThat(labelsOf(rightPage)).isEqualTo(sura + 12 to juz)
    moveLabel(0)
    assertThat(labelsOf(rightPage)).isEqualTo(sura to juz)

    val leftPage = pageWithRibbon(78)
    showImage(leftPage)
    layOut(leftPage)
    val (leftSura, leftJuz) = labelsOf(leftPage)
    moveLabel(12)
    assertThat(labelsOf(leftPage)).isEqualTo(leftSura to leftJuz - 12)
  }

  private fun labelsOf(page: QuranImagePageLayout): Pair<Float, Float> {
    val canvas = Canvas(Bitmap.createBitmap(400, 730, Bitmap.Config.ARGB_8888))
    page.getImageView().draw(canvas)
    val texts = shadowOf(canvas).run { (0 until textHistoryCount).map(::getDrawnTextEvent) }
    return texts.first { it.text == "Sura" }.x to texts.first { it.text == "Juz" }.x
  }

  private lateinit var moveLabel: (Int) -> Unit
  private val ribbon by lazy { FakeRibbon(page.context) }

  private fun pageWithRibbon(number: Int) = QuranImagePageLayout(page.context).apply {
    setPageController(controller, number, 0)
    (ribbon.view.parent as? ViewGroup)?.removeView(ribbon.view)
    val factory = PageRibbonFactory { _, _, onMoveLabel ->
      moveLabel = onMoveLabel
      ribbon
    }
    setRibbon(factory, false)
    updateView(QuranSettings.getInstance(context))
  }

  private fun showImage(page: QuranImagePageLayout) {
    val image = Bitmap.createBitmap(386, 700, Bitmap.Config.ARGB_8888)
    page.getImageView().setImageDrawable(image.toDrawable(page.resources))
    page.getImageView().setPageBounds(RectF(40f, 100f, 366f, 600f))
    page.getImageView().setOverlayText("Sura", "Juz", "1", "", "")
  }

  private fun layOut(page: QuranImagePageLayout) {
    page.measure(
      View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(730, View.MeasureSpec.EXACTLY)
    )
    page.layout(0, 0, 400, 730)
  }

  private class FakeRibbon(context: Context) : PageRibbon {
    override val view = View(context)
    override var space: PageRibbonSpace? = null
    override var isNightMode = false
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
