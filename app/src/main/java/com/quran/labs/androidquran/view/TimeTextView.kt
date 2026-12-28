package com.quran.labs.androidquran.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import com.quran.labs.androidquran.R

/** Details that can end with a time. A dotted line hints that the time can be tapped. */
class TimeTextView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null
) : AppCompatTextView(context, attrs) {
  private val density = resources.displayMetrics.density
  private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    strokeCap = Paint.Cap.ROUND
    strokeWidth = DOT_SIZE * density
  }
  private val timePath = Path()
  private val timeBounds = RectF()
  private var timeLength = 0

  fun setText(details: String?, time: String?) {
    // moves a time that doesn't fit to the next line as a whole
    val shownTime = time?.replace(' ', '\u00A0')
    timeLength = shownTime?.length ?: 0
    text = if (shownTime == null) {
      details
    } else {
      context.getString(R.string.reading_bookmark_details, details, shownTime)
    }
  }

  fun isOnTime(x: Float, y: Float): Boolean {
    if (!measureTime()) return false
    // nothing extra above, where a tap opens the row
    timeBounds.inset(-TOUCH_MARGIN * density, 0f)
    timeBounds.bottom += TOUCH_MARGIN * density
    return timeBounds.contains(x, y)
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    if (!measureTime()) return
    dots.color = currentTextColor
    dots.alpha = dots.alpha * DOT_OPACITY_PERCENT / 100
    val y = timeBounds.bottom - dots.strokeWidth / 2
    var x = timeBounds.left + dots.strokeWidth / 2
    while (x < timeBounds.right) {
      canvas.drawPoint(x, y, dots)
      x += DOT_SPACING * density
    }
  }

  private fun measureTime(): Boolean {
    val layout = layout
    if (layout == null || timeLength == 0) return false
    // some languages, such as Chinese, can still split it over two lines
    val start = maxOf(text.length - timeLength, layout.getLineStart(layout.lineCount - 1))
    layout.getSelectionPath(start, text.length, timePath)
    timePath.computeBounds(timeBounds, true)
    timeBounds.offset(totalPaddingLeft.toFloat(), totalPaddingTop.toFloat())
    return true
  }

  private companion object {
    // in dp
    const val DOT_SIZE = 1.5f
    const val DOT_SPACING = 3.5f
    const val TOUCH_MARGIN = 8

    const val DOT_OPACITY_PERCENT = 70
  }
}
