package com.quran.labs.androidquran.ui

import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.BottomToastHost
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33], qualifiers = "mdpi")
@RunWith(RobolectricTestRunner::class)
class BottomToastHostTest {
  @Test fun `a toast shown before the bottom bar appears moves above it once it does`() {
    withBar(visible = false) { activity, root, bar, host ->
      val toast = View(activity).apply { minimumHeight = 40 }
      host.show(toast)
      idle()
      assertThat(toast.bottomInWindow()).isEqualTo(root.bottomInWindow())

      bar.visibility = View.VISIBLE
      idle()
      assertThat(bar.height).isEqualTo(60)
      assertThat(toast.bottomInWindow()).isEqualTo(bar.topInWindow())

      host.dismiss(toast)
      assertThat(toast.parent).isNull()
    }
  }

  @Test fun `a Compose toast shown before the window is attached sits above the bottom bar`() {
    // like the reader receiving the editor's result in onStart, before its window is attached
    Robolectric.buildActivity(ComponentActivity::class.java).create().start().use { controller ->
      val activity = controller.get()
      val (_, bar) = addBar(activity, visible = true)
      val toast = ComposeView(activity).apply { setContent { Box(Modifier.fillMaxWidth().height(40.dp)) } }
      BottomToastHost(activity, bar).show(toast)
      controller.resume().visible()
      idle()
      assertThat(toast.height).isEqualTo(40)
      assertThat(toast.bottomInWindow()).isEqualTo(bar.topInWindow())
    }
  }

  @Test
  @Config(qualifiers = "w400dp-h800dp-mdpi")
  fun `a toast fills a phone's width`() = checkWidth(left = 0, width = 400)

  @Test
  @Config(qualifiers = "w840dp-h700dp-mdpi")
  fun `a toast is centered on an open foldable`() = checkWidth(left = 180, width = 480)

  @Test
  @Config(qualifiers = "w840dp-h700dp-mdpi")
  fun `taps beside a centered toast reach the page`() {
    withBar(visible = false) { activity, root, _, host ->
      val taps = mutableListOf<String>()
      val page = View(activity).apply { setOnClickListener { taps += "page" } }
      (root as FrameLayout).addView(page, 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
      host.show(View(activity).apply { minimumHeight = 40; setOnClickListener { taps += "toast" } })
      idle()

      root.tap(x = 100f, y = root.height - 20f)
      root.tap(x = 420f, y = root.height - 20f)
      assertThat(taps).containsExactly("page", "toast").inOrder()
    }
  }

  private fun checkWidth(left: Int, width: Int) {
    withBar(visible = false) { activity, _, _, host ->
      val toast = View(activity).apply { minimumHeight = 40 }
      host.show(toast)
      idle()
      assertThat(toast.width).isEqualTo(width)
      assertThat(IntArray(2).also(toast::getLocationInWindow)[0]).isEqualTo(left)
    }
  }

  private fun View.tap(x: Float, y: Float) {
    for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
      val event = MotionEvent.obtain(0, 0, action, x, y, 0)
      dispatchTouchEvent(event)
      event.recycle()
    }
    idle()
  }

  private fun withBar(visible: Boolean, test: (ComponentActivity, View, View, BottomToastHost) -> Unit) {
    Robolectric.buildActivity(ComponentActivity::class.java).setup().use { controller ->
      val activity = controller.get()
      val (root, bar) = addBar(activity, visible)
      idle()
      test(activity, root, bar, BottomToastHost(activity, bar))
    }
  }

  private fun addBar(activity: ComponentActivity, visible: Boolean): Pair<View, View> {
    // installs the view tree owners a ComposeView needs
    activity.setContentView(FrameLayout(activity))
    // like the reader, so the insets reach the toast
    WindowCompat.setDecorFitsSystemWindows(activity.window, false)
    val root = activity.findViewById<FrameLayout>(android.R.id.content)
    val bar = View(activity).apply { visibility = if (visible) View.VISIBLE else View.GONE }
    root.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, 60, Gravity.BOTTOM))
    return root to bar
  }

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  private fun View.topInWindow(): Int = IntArray(2).also(::getLocationInWindow)[1]

  private fun View.bottomInWindow(): Int = topInWindow() + height
}
