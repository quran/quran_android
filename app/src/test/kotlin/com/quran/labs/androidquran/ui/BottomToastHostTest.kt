package com.quran.labs.androidquran.ui

import android.app.Activity
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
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

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class BottomToastHostTest {
  @Test fun `a toast shown before the bottom bar appears moves above it once it does`() {
    Robolectric.buildActivity(Activity::class.java).setup().use { controller ->
      val activity = controller.get()
      // like the reader, so the insets reach the toast
      WindowCompat.setDecorFitsSystemWindows(activity.window, false)
      val root = activity.findViewById<FrameLayout>(android.R.id.content)
      val bar = View(activity).apply { visibility = View.GONE }
      root.addView(bar, FrameLayout.LayoutParams(MATCH_PARENT, 60, Gravity.BOTTOM))
      val toast = View(activity)
      val host = BottomToastHost(activity, bar)
      host.show(toast)
      shadowOf(Looper.getMainLooper()).idle()
      assertThat(toast.bottomMargin()).isNotEqualTo(60)

      bar.visibility = View.VISIBLE
      shadowOf(Looper.getMainLooper()).idle()
      assertThat(bar.height).isEqualTo(60)
      assertThat(toast.bottomMargin()).isEqualTo(60)

      host.dismiss(toast)
      assertThat(toast.parent).isNull()
    }
  }

  private fun View.bottomMargin() = (layoutParams as FrameLayout.LayoutParams).bottomMargin
}
