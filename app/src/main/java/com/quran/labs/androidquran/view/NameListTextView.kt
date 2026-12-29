package com.quran.labs.androidquran.view

import android.content.Context
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import com.quran.labs.androidquran.R

/** Ends a [nameList] that doesn't fit on one line after a whole name. Other text wraps. */
class NameListTextView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {
  private val separator = context.getString(R.string.comma) + ' '

  /** The whole text when it's a list of names. Set it along with the text, to null for other text. */
  var nameList: String? = null
    set(value) {
      field = value
      contentDescription = null
    }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val names = nameList
    if (names != null && MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED) {
      val shown = cutToFit(names, MeasureSpec.getSize(widthMeasureSpec) - totalPaddingLeft - totalPaddingRight)
      if (shown != text.toString()) text = shown
      contentDescription = names.takeIf { it != shown }
    }
    super.onMeasure(widthMeasureSpec, heightMeasureSpec)
  }

  private fun cutToFit(names: String, room: Int): String {
    if (paint.measureText(names) <= room) return names
    val shorter = generateSequence(names.lastIndexOf(separator)) { names.lastIndexOf(separator, it - 1) }
      .takeWhile { it > 0 }
      .map { "${names.substring(0, it)}…" }
      .toList()
    return shorter.firstOrNull { paint.measureText(it) <= room } ?: shorter.lastOrNull() ?: names
  }
}
