package com.quran.labs.androidquran.view

import android.content.Context
import android.graphics.Color
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.labs.androidquran.ui.util.PageController
import com.quran.labs.androidquran.util.QuranSettings
import kotlin.math.hypot

/**
 * Layout class for a single Arabic page of the Quran, with margins/background.
 * <p>
 * Note that the image of the Quran page to be displayed is set by users of this class by calling
 * {@link #getImageView()} and calling the appropriate methods on that view.
 */
open class QuranImagePageLayout(context: Context) : QuranPageLayout(context) {

  private lateinit var imageView: HighlightingImageView
  private val touchSlop = resolveTouchSlop(context)
  private var hasLongPressPoint = false
  private var longPressStartX = 0f
  private var longPressStartY = 0f
  private var isDragging = false
  private var isTouchListenerAttached = false
  private val gestureDetector: GestureDetector by lazy(LazyThreadSafetyMode.NONE) {
    GestureDetector(context, PageGestureDetector())
  }
  private val gestureListener = OnTouchListener { _, event ->
    handleLongPressDrag(event)
    gestureDetector.onTouchEvent(event)
  }

  init {
    this.initialize()
  }

  override fun generateContentView(context: Context, isLandscape: Boolean): View {
    imageView = HighlightingImageView(context).apply {
      adjustViewBounds = true
      setIsScrollable(isLandscape && shouldWrapWithScrollView(), isLandscape)
    }
    return imageView
  }

  override fun updateView(quranSettings: QuranSettings) {
    super.updateView(quranSettings)
    if (resolvedNightMode) {
      imageView.setNightModeWithBackgroundColor(
        true,
        resolvedTextBrightness,
        resolvedPageBgColor
      )
    } else {
      imageView.setNightModeWithBackgroundColor(
        false,
        Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS,
        Color.BLACK
      )
    }
  }

  override fun setPageController(controller: PageController?, pageNumber: Int, skips: Int) {
    super.setPageController(controller, pageNumber, skips)
    if (!isTouchListenerAttached) {
      isTouchListenerAttached = true
      imageView.setOnTouchListener(gestureListener)
      imageView.isClickable = true
      imageView.isLongClickable = true
    }
  }

  fun resetForReuse() {
    hasLongPressPoint = false
    isDragging = false
    pageController = null
    setOnClickListener(null)
    isClickable = false
    hideError()
    scrollToTop()
    imageView.resetForReuse()
  }

  fun getImageView(): HighlightingImageView = imageView

  // GestureDetector doesn't report any movement after a long press
  private fun handleLongPressDrag(event: MotionEvent) {
    if (!hasLongPressPoint) return
    when (event.actionMasked) {
      MotionEvent.ACTION_MOVE -> {
        isDragging = isDragging || hypot(event.x - longPressStartX, event.y - longPressStartY) > touchSlop
        if (isDragging) {
          pageController?.handleTouchEvent(
            event,
            AyahSelectedListener.EventType.LONG_PRESS_DRAG,
            pageNumber
          )
        }
      }
      MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
        hasLongPressPoint = false
        isDragging = false
        pageController?.handleTouchEvent(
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
      return pageController?.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.SINGLE_TAP,
        pageNumber
      ) ?: false
    }

    override fun onDoubleTap(event: MotionEvent): Boolean {
      return pageController?.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.DOUBLE_TAP,
        pageNumber
      ) ?: false
    }

    override fun onLongPress(event: MotionEvent) {
      hasLongPressPoint = true
      longPressStartX = event.x
      longPressStartY = event.y
      imageView.parent?.requestDisallowInterceptTouchEvent(true)
      pageController?.handleTouchEvent(
        event,
        AyahSelectedListener.EventType.LONG_PRESS,
        pageNumber
      )
    }
  }

  private companion object {
    private var cachedTouchSlopDensityDpi: Int = -1
    private var cachedTouchSlop: Int = 0

    private fun resolveTouchSlop(context: Context): Int {
      val dpi = context.resources.displayMetrics.densityDpi
      if (cachedTouchSlopDensityDpi != dpi || cachedTouchSlop <= 0) {
        cachedTouchSlop = ViewConfiguration.get(context).scaledTouchSlop
        cachedTouchSlopDensityDpi = dpi
      }
      return cachedTouchSlop
    }
  }
}
