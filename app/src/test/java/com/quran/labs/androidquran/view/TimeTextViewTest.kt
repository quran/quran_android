package com.quran.labs.androidquran.view

import android.app.Application
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.TextView
import androidx.appcompat.view.ContextThemeWrapper
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [33])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TimeTextViewTest {
  private val view = TimeTextView(ContextThemeWrapper(RuntimeEnvironment.getApplication(), R.style.QuranToolBar))
    .apply { layoutParams = ViewGroup.LayoutParams(WRAP_CONTENT, WRAP_CONTENT) }

  @Test
  fun `only touches on or around the time count`() {
    show("Juz' 15", "5 minutes ago", width = 1000)
    val (start, end) = timeEdges()
    val middle = view.height / 2f
    assertThat(view.isOnTime(start + 1, middle)).isTrue()
    assertThat(view.isOnTime(end - 1, middle)).isTrue()
    assertThat(view.isOnTime((start + end) / 2, view.height + 5f)).isTrue()
    assertThat(view.isOnTime((start + end) / 2, -1f)).isFalse()
    assertThat(view.isOnTime(start / 2, middle)).isFalse()
    assertThat(view.isOnTime((start + end) / 2, view.height + 40f)).isFalse()
  }

  @Test
  fun `the time is on the left in Arabic`() {
    show("الجزء ١٥", "قبل ٥ دقائق", width = 1000)
    assertThat(view.isOnTime(1f, view.height / 2f)).isTrue()
    assertThat(view.isOnTime(view.width - 1f, view.height / 2f)).isFalse()
  }

  @Test
  fun `a time that doesn't fit moves to the next line whole`() {
    show("Surah Al-Baqarah - Ayah 255, Juz' 3", "Thu, Dec 24, 2025, 2:05 PM", width = 300)
    assertThat(view.lineCount).isEqualTo(2)
    assertThat(view.layout.getLineStart(1)).isEqualTo(view.text.indexOf("Thu"))
    assertThat(view.isOnTime(5f, view.height - 5f)).isTrue()
    assertThat(view.isOnTime(5f, view.layout.getLineTop(1) - 1f)).isFalse()
  }

  @Test
  fun `a time split over two lines only counts on the second`() {
    show("第3卷", "2025年12月24日周三14:05", width = 120)
    assertThat(view.lineCount).isGreaterThan(1)
    val lastLine = view.lineCount - 1
    val y = view.height - 5f
    assertThat(view.isOnTime(view.layout.getLineRight(lastLine) - 1, y)).isTrue()
    assertThat(view.isOnTime(view.layout.getLineRight(lastLine) + 10, y)).isFalse()
    assertThat(view.isOnTime(5f, view.layout.getLineTop(lastLine) - 1f)).isFalse()
  }

  @Test
  @Config(qualifiers = "w411dp-h891dp-xhdpi")
  fun `the middle of a row opens it`() = assertMiddleIsNotOnTime("Juz' 15", "Thu, Dec 24, 14:05")

  @Test
  @Config(qualifiers = "ar-ldrtl-w360dp-h640dp-xhdpi")
  fun `the middle of an Arabic row opens it`() = assertMiddleIsNotOnTime("الجزء ١٥", "الخميس، ٢٤ ديسمبر، ٢:٠٥ م")

  private fun assertMiddleIsNotOnTime(details: String, time: String) {
    val row = LayoutInflater.from(view.context).inflate(R.layout.index_sura_row, null) as ViewGroup
    row.findViewById<View>(R.id.suraNumber).visibility = View.GONE
    row.findViewById<View>(R.id.rowIcon).visibility = View.VISIBLE
    row.findViewById<TextView>(R.id.title).text = "Surah Al-Kahf"
    row.findViewById<TextView>(R.id.pageNumber).text = "293"
    val metadata = row.findViewById<TimeTextView>(R.id.metadata)
    metadata.setText(details, time)
    val width = row.resources.displayMetrics.widthPixels
    row.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.UNSPECIFIED)
    row.layout(0, 0, width, row.measuredHeight)

    val middle = Rect(width / 2, row.height / 2, 0, 0)
    row.offsetRectIntoDescendantCoords(metadata, middle)
    assertThat(metadata.isOnTime(middle.left.toFloat(), middle.top.toFloat())).isFalse()
    // the time is right below it
    assertThat(metadata.isOnTime(middle.left.toFloat(), metadata.height / 2f)).isTrue()
  }

  @Test
  fun `details without a time can't be tapped`() {
    show("5 minutes", "ago", width = 1000)
    show("Not placed yet", null, width = 1000)
    assertThat(view.text.toString()).isEqualTo("Not placed yet")
    assertThat(view.isOnTime(view.width - 1f, view.height / 2f)).isFalse()
  }

  private fun show(details: String, time: String?, width: Int) {
    view.setText(details, time)
    view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST), MeasureSpec.UNSPECIFIED)
    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
  }

  private fun timeEdges(): Pair<Float, Float> {
    val start = view.text.indexOf(" · ") + 3
    return view.layout.getPrimaryHorizontal(start) to view.layout.getPrimaryHorizontal(view.text.length)
  }
}
