package com.quran.labs.androidquran.view

import android.app.Activity
import android.widget.FrameLayout
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.page.common.data.AyahBounds
import com.quran.page.common.data.AyahCoordinates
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
}
