package com.quran.labs.androidquran.ui

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import androidx.appcompat.view.ContextThemeWrapper
import androidx.core.content.ContextCompat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SelectedRowBackgroundTest {
  @Test
  fun `selected rows use the accent color`() = assertAccent()

  @Test
  @Config(qualifiers = "night")
  fun `selected rows use the accent color at night`() = assertAccent()

  private fun assertAccent() {
    val context = ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.QuranToolBarDayNight)
    val accent = ContextCompat.getColor(context, R.color.accent_color_dark)
    listOf(
      R.drawable.quran_row_background,
      R.drawable.list_header_background,
      R.drawable.translation_row_background,
      R.drawable.transparent_item_background
    ).forEach { id ->
      val background = ContextCompat.getDrawable(context, id) as StateListDrawable
      background.state = intArrayOf(android.R.attr.state_activated)
      val color = when (val current = background.current) {
        is ColorDrawable -> current.color
        is GradientDrawable -> current.color?.defaultColor
        else -> null
      }
      assertWithMessage(context.resources.getResourceEntryName(id)).that(color).isEqualTo(accent)
    }
  }
}
