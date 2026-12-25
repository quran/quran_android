package com.quran.labs.androidquran.ui

import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.ViewConfiguration
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.sync.ReadingSessionWrites
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class PagerActivityJumpTest {
  private val ayah = SuraAyah(2, 34)

  @Test
  fun `opening an ayah highlights it without selecting it, so back still closes the reader`() = withReader { reader ->
    assertThat(reader.jumpedAyah).isEqualTo(ayah)
    assertThat(reader.readingEventPresenter.currentAyahSelection()).isEqualTo(AyahSelection.None)

    reader.onBackPressedDispatcher.onBackPressed()
    assertThat(reader.isFinishing).isTrue()
  }

  @Test
  fun `the highlight goes away on its own`() = withReader { reader ->
    reader.readingEventPresenter.ayahJumpFlow.value?.onShown()
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(2_900))
    assertThat(reader.jumpedAyah).isEqualTo(ayah)

    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
    assertThat(reader.jumpedAyah).isNull()
  }

  @Test
  fun `dragging clears the highlight but a tap doesn't`() = withReader { reader ->
    reader.touch(distance = 0f)
    assertThat(reader.jumpedAyah).isEqualTo(ayah)

    // soon enough after the tap to be read as a double tap
    ShadowSystemClock.advanceBy(Duration.ofMillis(100))
    reader.touch(distance = ViewConfiguration.get(reader).scaledTouchSlop * 3f)
    assertThat(reader.jumpedAyah).isNull()
  }

  @Test
  fun `jumping to the same ayah while reading starts over`() = withReader { reader ->
    val first = reader.readingEventPresenter.ayahJumpFlow.value
    reader.jumpToAndHighlight(page = 6, sura = 2, ayah = 34)
    assertThat(reader.jumpedAyah).isEqualTo(ayah)
    assertThat(reader.readingEventPresenter.ayahJumpFlow.value).isNotSameInstanceAs(first)
  }

  private val PagerActivity.jumpedAyah: SuraAyah?
    get() = readingEventPresenter.ayahJumpFlow.value?.suraAyah

  private fun PagerActivity.touch(distance: Float) {
    val start = SystemClock.uptimeMillis()
    listOf(
      MotionEvent.ACTION_DOWN to 0f,
      MotionEvent.ACTION_MOVE to distance,
      MotionEvent.ACTION_UP to distance
    ).forEach { (action, offset) ->
      ShadowSystemClock.advanceBy(Duration.ofMillis(20))
      val event = MotionEvent.obtain(start, SystemClock.uptimeMillis(), action, 100f, 100f + offset, 0)
      dispatchTouchEvent(event)
      event.recycle()
    }
  }

  private fun withReader(test: (PagerActivity) -> Unit) {
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java)
      .putExtra("page", 6)
      .putExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, ayah.sura)
      .putExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, ayah.ayah)
    val tracker = LatestPageTracker(FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0)))
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.create().get()
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start().resume().visible()
      test(reader)
    }
  }
}
