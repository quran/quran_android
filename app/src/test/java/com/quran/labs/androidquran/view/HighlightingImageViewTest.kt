package com.quran.labs.androidquran.view

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.view.View
import android.widget.FrameLayout
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [33])
class HighlightingImageViewTest {

  @Test
  fun `detaching view cancels running audio transition animator`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val container = FrameLayout(activity)
    activity.setContentView(container)

    val imageView = HighlightingImageView(activity)
    container.addView(imageView)

    imageView.setAyahData(
      AyahCoordinates(
        page = 1,
        ayahCoordinates = mapOf(
          "1:1" to listOf(AyahBounds(1, 0, 10, 10, 80, 30)),
          "1:2" to listOf(AyahBounds(2, 0, 10, 40, 80, 60))
        ),
        glyphCoordinates = null
      )
    )

    imageView.highlightAyah(1, 1, -1, HighlightTypes.AUDIO)
    imageView.highlightAyah(1, 2, -1, HighlightTypes.AUDIO)

    val animator = imageView.animator
    assertThat(animator).isNotNull()
    assertThat(animator!!.isStarted || animator.isRunning).isTrue()

    container.removeView(imageView)

    assertThat(animator.isRunning).isFalse()
    assertThat(animator.isStarted).isFalse()
    assertThat(imageView.animator).isNull()
  }

  @Test
  fun `unHighlight skips redundant invalidate when highlight type is absent and resetForReuse clears state`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    var invalidateCount = 0
    val imageView = object : HighlightingImageView(activity) {
      override fun invalidate() {
        invalidateCount++
        super.invalidate()
      }
    }
    imageView.highlightAyah(1, 1, -1, HighlightTypes.BOOKMARK)
    invalidateCount = 0

    // Unhighlighting an absent type while BOOKMARK is present must NOT invalidate.
    imageView.unHighlight(HighlightTypes.SELECTION)
    imageView.unHighlight(HighlightTypes.AUDIO)
    assertThat(invalidateCount).isEqualTo(0)

    // Unhighlighting the present type MUST invalidate once.
    imageView.unHighlight(HighlightTypes.BOOKMARK)
    assertThat(invalidateCount).isEqualTo(1)

    // Subsequent unhighlight on empty map must NOT invalidate.
    imageView.unHighlight(HighlightTypes.BOOKMARK)
    assertThat(invalidateCount).isEqualTo(1)

    // resetForReuse clears highlights and cancels running animator safely.
    imageView.highlightAyah(1, 1, -1, HighlightTypes.BOOKMARK)
    imageView.resetForReuse()
    invalidateCount = 0
    imageView.unHighlight(HighlightTypes.BOOKMARK)
    assertThat(invalidateCount).isEqualTo(0)
  }

  @Test
  fun `highlight drawers and highlight coordinates stay lazy until a highlight is drawn`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    val imageView = HighlightingImageView(activity)
    imageView.setPageData(
      PageCoordinates(1, RectF(0f, 0f, 100f, 100f), emptyList(), emptyList()),
      emptySet()
    )
    imageView.setAyahData(
      AyahCoordinates(
        page = 1,
        ayahCoordinates = mapOf("1:1" to listOf(AyahBounds(1, 0, 10, 10, 80, 30))),
        glyphCoordinates = null
      )
    )
    imageView.measure(
      View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY)
    )
    imageView.layout(0, 0, 100, 100)

    val pageBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
    val canvasBmp = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
    try {
      imageView.setImageDrawable(BitmapDrawable(activity.resources, pageBmp))
      val canvas = Canvas(canvasBmp)
      // Unhighlighted draw must not eagerly allocate drawers or build highlightCoordinates map.
      imageView.draw(canvas)
      assertThat(imageView.hasHighlights()).isFalse()
      assertThat(imageView.areHighlightDrawersInitializedForTest()).isFalse()
      assertThat(imageView.isHighlightCoordinatesBuiltForTest()).isFalse()

      // Adding a highlight and drawing initializes both cleanly.
      imageView.highlightAyah(1, 1, -1, HighlightTypes.BOOKMARK)
      assertThat(imageView.hasHighlights()).isTrue()
      imageView.draw(canvas)
      assertThat(imageView.areHighlightDrawersInitializedForTest()).isTrue()
      assertThat(imageView.isHighlightCoordinatesBuiltForTest()).isTrue()
    } finally {
      imageView.setImageDrawable(null)
      pageBmp.recycle()
      canvasBmp.recycle()
    }
  }

  @Test
  fun `night mode skips unchanged invalidate and laid-out portrait setImageDrawable suppresses requestLayout`() {
    val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
    var invalidateCount = 0
    var parentRequestLayoutCount = 0
    val parent = object : FrameLayout(activity) {
      override fun requestLayout() {
        parentRequestLayoutCount++
        super.requestLayout()
      }
    }
    val imageView = object : HighlightingImageView(activity) {
      override fun invalidate() {
        invalidateCount++
        super.invalidate()
      }
    }
    parent.addView(imageView)
    activity.setContentView(parent)

    imageView.setNightModeWithBackgroundColor(true, 220, Color.BLACK)
    invalidateCount = 0
    // Identical night mode params must be a no-op.
    imageView.setNightModeWithBackgroundColor(true, 220, Color.BLACK)
    assertThat(invalidateCount).isEqualTo(0)

    // Changing brightness updates the filter and invalidates.
    imageView.setNightModeWithBackgroundColor(true, 200, Color.BLACK)
    assertThat(invalidateCount).isGreaterThan(0)

    fun layoutParent() {
      parent.measure(
        View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
        View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY)
      )
      parent.layout(0, 0, 400, 600)
    }

    val bmp16 = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
    val bmp32 = Bitmap.createBitmap(32, 32, Bitmap.Config.ARGB_8888)
    try {
      // Laid-out non-scrollable portrait view skips redundant requestLayout on setImageDrawable.
      imageView.setIsScrollable(false, false)
      layoutParent()
      parentRequestLayoutCount = 0
      imageView.setImageDrawable(BitmapDrawable(activity.resources, bmp16))
      assertThat(parentRequestLayoutCount).isEqualTo(0)

      // Scrollable landscape mode preserves normal requestLayout behavior when drawable size changes.
      imageView.setIsScrollable(true, true)
      layoutParent()
      parentRequestLayoutCount = 0
      imageView.setImageDrawable(BitmapDrawable(activity.resources, bmp32))
      assertThat(parentRequestLayoutCount).isGreaterThan(0)
    } finally {
      imageView.setImageDrawable(null)
      bmp16.recycle()
      bmp32.recycle()
    }
  }
}
