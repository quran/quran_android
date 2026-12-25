package com.quran.labs.androidquran.view

import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.UNSPECIFIED
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.ViewGroup
import androidx.core.view.children
import androidx.test.core.app.ApplicationProvider
import androidx.viewpager.widget.PagerAdapter
import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@Config(application = TestApplication::class, sdk = [33], qualifiers = "w360dp-h740dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class SlidingTabLayoutTest {
  @Test
  fun `tabs that fit are equally wide`() {
    val strip = stripFor("Surahs", "Juz'", "Bookmarks")
    assertThat(strip.width).isEqualTo(360)
    assertThat(strip.children.map { it.width }.toSet()).containsExactly(120)
  }

  @Test
  fun `four tabs share the screen without cutting off a title`() {
    val strip = stripFor("Surahs", "Juz'", "Bookmarks", "Notes")
    assertThat(strip.width).isEqualTo(360)
    for (tab in strip.children) {
      val width = tab.width
      tab.measure(makeMeasureSpec(0, UNSPECIFIED), makeMeasureSpec(0, UNSPECIFIED))
      assertThat(width).isAtLeast(tab.measuredWidth)
    }
  }

  @Test
  fun `titles too long for the screen scroll`() {
    assertThat(stripFor(*Array(4) { "A much longer title" }).width).isGreaterThan(360)
  }

  private fun stripFor(vararg titles: String): ViewGroup {
    val app = ApplicationProvider.getApplicationContext<TestApplication>()
    val context = ContextThemeWrapper(app, R.style.QuranToolBarDayNight)
    val pager = ViewPager(context).apply {
      adapter = object : PagerAdapter() {
        override fun getCount() = titles.size
        override fun getPageTitle(position: Int) = titles[position]
        override fun isViewFromObject(view: View, item: Any) = view === item
      }
    }
    val tabs = SlidingTabLayout(context).apply { setViewPager(pager) }
    tabs.measure(makeMeasureSpec(360, EXACTLY), makeMeasureSpec(0, UNSPECIFIED))
    tabs.layout(0, 0, tabs.measuredWidth, tabs.measuredHeight)
    return tabs.getChildAt(0) as ViewGroup
  }
}
