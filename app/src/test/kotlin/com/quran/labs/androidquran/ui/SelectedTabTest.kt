package com.quran.labs.androidquran.ui

import androidx.viewpager.widget.ViewPager
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.labs.test.TestDispatcherRule
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SelectedTabTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val scheduler = dispatcherRule.testDispatcher.scheduler

  private val suras = R.string.quran_sura
  private val juzs = R.string.quran_juz2
  private val bookmarks = R.string.menu_bookmarks

  @After
  fun tearDown() {
    scheduler.runCurrent()
  }

  @Test
  fun `a fresh start opens the sura list`() = home {
    assertSelected(suras)
  }

  @Test
  @Config(qualifiers = "ar-rEG-ldrtl")
  fun `a fresh start opens the sura list in rtl`() = home {
    assertThat(QuranUtils.isRtl()).isTrue()
    assertSelected(suras)
  }

  @Test
  fun `recreating the screen keeps the selected tab`() = home {
    for (tab in listOf(juzs, bookmarks, suras)) {
      select(tab)
      recreateAndSettle()
      assertSelected(tab)
    }
  }

  @Test
  fun `changing the layout direction keeps the selected tab`() = home {
    for (tab in listOf(suras, juzs, bookmarks)) {
      select(tab)
      switchTo("ar-rEG-ldrtl", rtl = true)
      assertSelected(tab)
      switchTo("en-rUS-ldltr", rtl = false)
      assertSelected(tab)
    }
  }

  private fun home(test: ActivityController<QuranActivity>.() -> Unit) {
    Robolectric.buildActivity(QuranActivity::class.java).use {
      it.setup()
      scheduler.runCurrent()
      it.test()
    }
  }

  private fun ActivityController<QuranActivity>.recreateAndSettle() {
    recreate()
    scheduler.runCurrent()
  }

  private fun ActivityController<QuranActivity>.switchTo(qualifiers: String, rtl: Boolean) {
    RuntimeEnvironment.setQualifiers("+$qualifiers")
    recreateAndSettle()
    assertThat(QuranUtils.isRtl()).isEqualTo(rtl)
  }

  private val ActivityController<QuranActivity>.pager: ViewPager
    get() = get().findViewById(R.id.index_pager)

  private fun ActivityController<QuranActivity>.titles(): List<String> =
    (0 until pager.adapter!!.count).map { pager.adapter!!.getPageTitle(it).toString() }

  private fun ActivityController<QuranActivity>.select(tab: Int) {
    pager.currentItem = titles().indexOf(get().getString(tab))
    assertSelected(tab)
  }

  private fun ActivityController<QuranActivity>.assertSelected(tab: Int) {
    assertThat(titles()[pager.currentItem]).isEqualTo(get().getString(tab))
  }
}
