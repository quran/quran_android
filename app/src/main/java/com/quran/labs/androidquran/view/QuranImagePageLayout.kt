package com.quran.labs.androidquran.view

import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import android.graphics.RectF
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.labs.androidquran.ui.util.PageController
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.page.common.ribbon.PageRibbonSpace
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Layout class for a single Arabic page of the Quran, with margins/background.
 * <p>
 * Note that the image of the Quran page to be displayed is set by users of this class by calling
 * {@link #getImageView()} and calling the appropriate methods on that view.
 */
open class QuranImagePageLayout(context: Context) : QuranPageLayout(context) {

  private lateinit var imageView: HighlightingImageView
  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private var longPressPoint: PointF? = null
  private var isDragging = false

  init {
    this.initialize()
  }

  override fun generateContentView(context: Context, isLandscape: Boolean): View {
    imageView = HighlightingImageView(context).apply {
      adjustViewBounds = true
      setIsScrollable(isLandscape && shouldWrapWithScrollView(), isLandscape)
      setOnTextMoved(::updateRibbonSpace)
    }
    return imageView
  }

  override fun getRibbonSpace(): PageRibbonSpace? {
    val text = imageView.textBounds ?: return null
    // the frames on the first two pages are wider than their text
    val content = if (pageNumber <= 2) imageView.imageBounds ?: text else text
    val labels = imageView.labelBounds
    val image = Rect(0, 0, imageView.width, imageView.height)
    offsetDescendantRectToMyCoords(imageView, image)

    fun fromFold(bounds: RectF): Int =
      (if (isFoldOnLeft) image.left + bounds.left else width - image.left - bounds.right).roundToInt()

    return PageRibbonSpace(
      isFoldOnLeft = isFoldOnLeft,
      hasFacingPage = hasFacingPage,
      margin = fromFold(content),
      labelStart = labels?.let { fromFold(it) },
      labelTop = (labels ?: text).top.roundToInt(),
      textTop = text.top.roundToInt()
    )
  }

  override fun moveLabel(distance: Int) = imageView.moveLabel(isFoldOnLeft, distance)

  override fun updateView(quranSettings: QuranSettings) {
    super.updateView(quranSettings)
    imageView.setNightMode(
      quranSettings.isNightMode,
      quranSettings.pageTextBrightness,
      quranSettings.nightModeBackgroundBrightness
    )
  }

  override fun setPageController(controller: PageController?, pageNumber: Int, skips: Int) {
    super.setPageController(controller, pageNumber, skips)
    val gestureDetector = GestureDetector(context, PageGestureDetector())
    val gestureListener = OnTouchListener { _, event ->
      handleLongPressDrag(event)
      gestureDetector.onTouchEvent(event)
    }
    imageView.setOnTouchListener(gestureListener)
    imageView.isClickable = true
    imageView.isLongClickable = true
  }

  fun getImageView(): HighlightingImageView = imageView

  // GestureDetector doesn't report any movement after a long press
  private fun handleLongPressDrag(event: MotionEvent) {
    val start = longPressPoint ?: return
    when (event.actionMasked) {
      MotionEvent.ACTION_MOVE -> {
        isDragging = isDragging || hypot(event.x - start.x, event.y - start.y) > touchSlop
        if (isDragging) {
          pageController.handleTouchEvent(
            event,
            AyahSelectedListener.EventType.LONG_PRESS_DRAG,
            pageNumber
          )
        }
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        longPressPoint = null
        isDragging = false
        pageController.handleTouchEvent(
          event,
          AyahSelectedListener.EventType.LONG_PRESS_END,
          pageNumber
        )
      }
    }
  }

  inner class PageGestureDetector : GestureDetector.SimpleOnGestureListener() {
    override fun onDown(e: MotionEvent): Boolean = true

    override fun onSingleTapUp(event: MotionEvent): Boolean {
      return pageController.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.SINGLE_TAP,
        pageNumber
      )
    }

    override fun onDoubleTap(event: MotionEvent): Boolean {
      return pageController.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.DOUBLE_TAP,
        pageNumber
      )
    }

    override fun onLongPress(event: MotionEvent) {
      longPressPoint = PointF(event.x, event.y)
      imageView.parent.requestDisallowInterceptTouchEvent(true)
      pageController.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.LONG_PRESS,
        pageNumber
      )
    }
  }
}
