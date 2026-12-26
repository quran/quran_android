package com.quran.mobile.feature.ayahmenu

import android.view.MenuItem
import androidx.activity.ComponentActivity
import androidx.appcompat.widget.Toolbar
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.LastJumpLocation
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkSelector
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.core.SuggestedReadingBookmark
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.feature.ayahmenu.presenter.FakeQuranDataSource
import com.quran.mobile.feature.ayahmenu.presenter.FakeQuranNaming
import com.quran.mobile.feature.ayahmenu.presenter.FakeReadingBookmarkUpdater
import com.quran.mobile.feature.ayahmenu.presenter.FakeReadingBookmarksDao
import com.quran.mobile.feature.ayahmenu.presenter.PageBookmarkPresenter
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class PageBookmarkWrapperTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scope = AppCoroutineScope()
  private val provider = object : QuranReadingActivityComponentProvider, QuranReadingActivityComponent, PageBookmarkComponent {
    override fun provideQuranReadingActivityComponent() = this
    override fun inject(view: PageBookmarkWrapper) {
      val bookmarks = ReadingBookmarksInUse(
        FakeReadingBookmarksDao(), FakeReadingBookmarkSlotStore(ReadingBookmarkType.TEAL, ReadingBookmarkType.ORANGE), scope
      )
      val selector = ReadingBookmarkSelector(QuranInfo(FakeQuranDataSource))
      view.presenterFactory = PageBookmarkPresenter.Factory { targets, onShowOthers ->
        PageBookmarkPresenter(
          targets, onShowOthers, bookmarks,
          SuggestedReadingBookmark(LastJumpLocation(), bookmarks, selector, scope),
          FakeReadingBookmarkUpdater(), FakeQuranNaming
        )
      }
    }
  }

  @After fun tearDown() {
    scope.cancel()
  }

  @Test fun `the ribbon works as a toolbar action view, also after leaving and returning`() {
    val page = ReadingBookmarkTarget.Page(50)
    val shown = mutableListOf<ReadingBookmarkTarget.Page>()
    lateinit var item: MenuItem
    compose.runOnUiThread {
      val toolbar = Toolbar(compose.activity)
      compose.activity.setContentView(toolbar)
      val ribbon = PageBookmarkWrapper(compose.activity)
      ribbon.bind(provider, "Bookmarks", flowOf(page), shown::add)
      item = toolbar.menu.add("Bookmarks").setActionView(ribbon)
      item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
    }
    compose.onNodeWithContentDescription("Bookmarks").assertIsDisplayed()

    compose.runOnIdle { item.isVisible = false }
    compose.onNodeWithContentDescription("Bookmarks").assertDoesNotExist()
    compose.runOnIdle { item.isVisible = true }

    compose.onNodeWithContentDescription("Bookmarks").performClick()
    compose.onNodeWithText("Other reading bookmarks").performClick()
    compose.runOnIdle { assertThat(shown).containsExactly(page) }
  }
}
