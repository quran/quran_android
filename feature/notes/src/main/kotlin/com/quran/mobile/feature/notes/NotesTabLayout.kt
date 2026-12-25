package com.quran.mobile.feature.notes

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import kotlin.math.abs

/** Keeps the Compose content of the Notes tab from fighting the pager over swipes and focus. */
@SuppressLint("ViewConstructor")
internal class NotesTabLayout(
  context: Context,
  private val onSwipedIntoView: () -> Unit
) : FrameLayout(context), ViewTreeObserver.OnScrollChangedListener {
  private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
  private val visibleRect = Rect()
  private var downX = 0f
  private var downY = 0f
  private var isDecided = false

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    viewTreeObserver.addOnScrollChangedListener(this)
  }

  override fun onDetachedFromWindow() {
    viewTreeObserver.removeOnScrollChangedListener(this)
    super.onDetachedFromWindow()
  }

  override fun onScrollChanged() {
    if (getGlobalVisibleRect(visibleRect)) {
      viewTreeObserver.removeOnScrollChangedListener(this)
      onSwipedIntoView()
    }
  }

  // The pager only gets swipes toward the previous tab. The other direction deletes a note.
  override fun dispatchTouchEvent(event: MotionEvent): Boolean {
    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
      downX = event.x
      downY = event.y
      isDecided = false
      parent?.requestDisallowInterceptTouchEvent(true)
    } else if (event.pointerCount > 1) {
      // the pager crashes if it takes over after missing a finger lifting
      isDecided = true
    } else if (!isDecided) {
      val dx = if (layoutDirection == LAYOUT_DIRECTION_RTL) downX - event.x else event.x - downX
      val dy = abs(event.y - downY)
      if (abs(dx) > touchSlop || dy > touchSlop) {
        isDecided = true
        // a drag after a long press selects text
        val isSwipe = event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()
        if (isSwipe && dx > dy) parent?.requestDisallowInterceptTouchEvent(false)
      }
    }
    return super.dispatchTouchEvent(event)
  }

  // Swipe to delete also claims drags toward the previous tab, though a note can't move that way.
  override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) = Unit

  // The pager moves focus to the new tab, which would open the keyboard for the search field.
  override fun onRequestFocusInDescendants(direction: Int, previouslyFocusedRect: Rect?): Boolean =
    !isInTouchMode && super.onRequestFocusInDescendants(direction, previouslyFocusedRect)
}
