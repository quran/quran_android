package com.quran.labs.androidquran.common.ui.core

import android.app.Activity
import android.content.Context
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import kotlin.math.roundToInt

/** Shows one toast at a time at the bottom of a screen, above [bottomBar] while that's visible. */
class BottomToastHost(private val activity: Activity, private val bottomBar: View? = null) {
  private val root: ViewGroup get() = activity.findViewById(android.R.id.content)
  private var toast: View? = null
  private var frame: FrameLayout? = null
  private var barListener: View.OnLayoutChangeListener? = null

  val isShowing: Boolean get() = toast != null

  fun show(view: View) {
    toast?.let(::dismiss)
    // Compose replaces a ComposeView's own insets listener, so the margin goes on a plain frame around it
    val frame = ToastFrame(activity).apply {
      addView(view, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
    }
    toast = view
    this.frame = frame
    root.addView(frame, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM))
    // the sliding panel that hosts the rest of the reading UI claims every touch within its
    // collapsed (audio bar) region for its own drag/tap handling, regardless of what's drawn on
    // top of it there - so rather than fight that, sit the toast just above the audio bar (when
    // one is visible, its own height already accounts for the navigation bar inset) or above the
    // navigation bar directly (when it isn't, e.g. three-button navigation in edge-to-edge mode).
    // side padding covers landscape three-button navigation and display cutouts.
    ViewCompat.setOnApplyWindowInsetsListener(frame) { toastView, windowInsets ->
      val insets = windowInsets.getInsets(
        WindowInsetsCompat.Type.navigationBars() or WindowInsetsCompat.Type.displayCutout()
      )
      toastView.updatePadding(left = insets.left, right = insets.right)
      val params = toastView.layoutParams as FrameLayout.LayoutParams
      val margin = bottomBar?.takeIf { it.isVisible }?.height ?: insets.bottom
      if (params.bottomMargin != margin) {
        params.bottomMargin = margin
        toastView.layoutParams = params
      }
      windowInsets
    }
    // the bar can appear after the toast, e.g. when a result reaches a reader that is being recreated
    bottomBar?.let { bar ->
      val listener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> ViewCompat.requestApplyInsets(frame) }
      bar.addOnLayoutChangeListener(listener)
      barListener = listener
    }
    ViewCompat.requestApplyInsets(frame)
  }

  /** Does nothing if another toast has replaced [view]. */
  fun dismiss(view: View) {
    if (toast === view) {
      barListener?.let { bottomBar?.removeOnLayoutChangeListener(it) }
      barListener = null
      frame?.let(root::removeView)
      frame?.removeView(view)
      frame = null
      toast = null
    }
  }

  /** Caps the width of its toast, for tablets and open foldables. */
  private class ToastFrame(context: Context) : FrameLayout(context) {
    private val maxToastWidth = (MAX_TOAST_WIDTH_DP * resources.displayMetrics.density).roundToInt()

    init {
      // lets a toast that's swiped away draw past its own width
      clipChildren = false
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
      val available = MeasureSpec.getSize(widthMeasureSpec) - paddingLeft - paddingRight
      children.forEach { it.layoutParams.width = available.coerceIn(0, maxToastWidth) }
      super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }
  }

  private companion object {
    // includes the margin each toast leaves around itself
    const val MAX_TOAST_WIDTH_DP = 480
  }
}
