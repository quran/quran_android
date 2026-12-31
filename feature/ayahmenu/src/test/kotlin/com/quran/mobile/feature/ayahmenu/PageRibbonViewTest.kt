package com.quran.mobile.feature.ayahmenu

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.waitUntilDoesNotExist
import androidx.compose.ui.test.waitUntilExactlyOneExists
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.test.FakeReadingBookmarksDao
import com.quran.mobile.feature.ayahmenu.presenter.FakeQuranNaming
import com.quran.mobile.feature.ayahmenu.presenter.FakeReadingBookmarkUpdater
import com.quran.mobile.feature.ayahmenu.presenter.PageBookmarkPresenter
import com.quran.page.common.ribbon.PageRibbon
import com.quran.page.common.ribbon.PageRibbonSpace
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class PageRibbonViewTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scope = AppCoroutineScope()
  private val dao = FakeReadingBookmarksDao()
  private val updater = FakeReadingBookmarkUpdater()
  private val tracker = ReadingBookmarkTracker(dao, scope)
  private val teal = hasContentDescription("Reading bookmark: Teal")

  @After fun tearDown() {
    scope.cancel()
  }

  @Test fun `a page stays empty until it gets a bookmark of its own`() {
    dao.setReadingBookmarks(
      AyahReadingBookmark(ReadingBookmarkType.TEAL, 4, 1, Instant.DISTANT_PAST),
      PageReadingBookmark(ReadingBookmarkType.RED, 78, Instant.DISTANT_PAST)
    )
    val ribbon = show(page = 77)
    compose.runOnIdle { assertThat(ribbon.hasContent).isFalse() }

    dao.setReadingBookmarks(PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.DISTANT_PAST))
    compose.waitUntilExactlyOneExists(teal)
    compose.onNode(teal).performClick()
    compose.runOnIdle {
      assertThat(updater.clears).containsExactly(ReadingBookmarkType.TEAL)
      assertThat(updater.fromToolbar).containsExactly(false)
    }
  }

  @Test fun `the ribbon waits until the page knows its space`() {
    dao.setReadingBookmarks(PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.DISTANT_PAST))
    val ribbon = show(page = 77, space = null)
    compose.waitUntil { ribbon.hasContent }
    compose.onNode(teal).assertDoesNotExist()
    compose.runOnIdle { ribbon.space = space }
    compose.waitUntilExactlyOneExists(teal)
  }

  @Test fun `the ribbon is still there after its page leaves and returns`() {
    dao.setReadingBookmarks(PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.DISTANT_PAST))
    val ribbon = show(page = 77)
    compose.waitUntilExactlyOneExists(teal)
    compose.runOnIdle { compose.activity.setContentView(View(compose.activity)) }
    compose.onNode(teal).assertDoesNotExist()
    compose.runOnIdle { compose.activity.setContentView(ribbon.view) }
    compose.waitUntilExactlyOneExists(teal)
  }

  @Test fun `the card closes when its page is turned`() {
    dao.setReadingBookmarks(
      PageReadingBookmark(ReadingBookmarkType.TEAL, 77, Instant.DISTANT_PAST),
      PageReadingBookmark(ReadingBookmarkType.RED, 3, Instant.DISTANT_PAST)
    )
    val ribbon = show(page = 77)
    compose.waitUntilExactlyOneExists(teal)
    compose.onNode(teal).performClick()
    compose.waitUntilExactlyOneExists(hasText("Clear"))

    compose.runOnIdle {
      (ribbon.view.parent as View).run { scrollTo(-width, 0) }
      // Robolectric doesn't draw, which is when a scroll is announced
      ribbon.view.requestLayout()
    }
    compose.waitUntilDoesNotExist(hasText("Clear"))
  }

  private fun show(page: Int, space: PageRibbonSpace? = PageRibbonViewTest.space): PageRibbon {
    val factory = PageRibbonViewFactory(
      { targets, isFromToolbar -> PageBookmarkPresenter(targets, isFromToolbar, tracker, updater, FakeQuranNaming) },
      tracker
    )
    lateinit var ribbon: PageRibbon
    compose.runOnUiThread {
      ribbon = factory.create(compose.activity, page) {}
      ribbon.space = space
      compose.activity.setContentView(ribbon.view)
    }
    compose.waitForIdle()
    return ribbon
  }

  private val PageRibbon.hasContent get() = (view as PageRibbonView).childCount > 0

  private companion object {
    val space = PageRibbonSpace(
      isFoldOnLeft = true, hasFacingPage = false, margin = 0, labelStart = null, labelTop = 100, textTop = 200
    )
  }
}
