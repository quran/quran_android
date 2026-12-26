package com.quran.mobile.feature.ayahbookmark.readingbookmark

import android.content.Context
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.viewinterop.AndroidView
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.mobile.feature.ayahbookmark.readingbookmark.presenter.ReadingBookmarkSheetPresenter
import com.quran.page.common.data.QuranNaming
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-w400dp-h800dp-mdpi")
class ReadingBookmarkSheetWrapperTest {
  @get:Rule val compose = createComposeRule()

  private val scope = AppCoroutineScope()
  private var target: ReadingBookmarkTarget = ReadingBookmarkTarget.Ayah(SuraAyah(2, 34))
  private val mounted = mutableStateOf(true)
  private val updater = FakeReadingBookmarkUpdater()
  private var dismissals = 0

  @After fun tearDown() {
    scope.cancel()
  }

  @Test fun `tapping Set here again during the hide animation closes once and places the bookmark`() {
    startClosing()
    setHere().performTouchInput { click() }
    assertClosedOnce()
  }

  @Test fun `tapping outside during the hide animation closes once and places the bookmark`() {
    startClosing()
    dialog().performTouchInput { click(Offset(centerX, height * 0.1f)) }
    assertClosedOnce()
  }

  @Test fun `only a sheet opened for a page counts as the toolbar`() {
    startClosing()
    assertClosedOnce()
    compose.runOnIdle { assertThat(updater.fromToolbar).containsExactly(false) }
  }

  @Test fun `a sheet opened for a page tells the reader it came from the toolbar`() {
    target = ReadingBookmarkTarget.Page(3)
    startClosing()
    assertClosedOnce()
    compose.runOnIdle { assertThat(updater.fromToolbar).containsExactly(true) }
  }

  @Test fun `leaving the composition during the hide animation does not finish`() {
    startClosing()
    compose.runOnIdle { mounted.value = false }
    compose.mainClock.autoAdvance = true
    compose.onNodeWithText(TITLE).assertDoesNotExist()
    compose.runOnIdle {
      assertThat(dismissals).isEqualTo(0)
      assertThat(updater.actions).isEmpty()
    }
  }

  private fun startClosing() {
    showSheet()
    val setHere = setHere().assertIsDisplayed()
    val openTop = setHere.fetchSemanticsNode().boundsInRoot.top
    compose.mainClock.autoAdvance = false
    setHere.performTouchInput { click() }
    compose.mainClock.advanceTimeBy(64)
    assertThat(setHere.fetchSemanticsNode().boundsInRoot.top).isGreaterThan(openTop)
    assertThat(dismissals).isEqualTo(0)
  }

  private fun assertClosedOnce() {
    compose.mainClock.autoAdvance = true
    compose.runOnIdle {
      assertThat(dismissals).isEqualTo(1)
      assertThat(updater.actions)
        .containsExactly(ReadingBookmarkAction.Place(ReadingBookmarkType.TEAL, target))
    }
    compose.onNodeWithText(TITLE).assertDoesNotExist()
  }

  private fun setHere(): SemanticsNodeInteraction = compose.onAllNodesWithText("Set here").onFirst()

  private fun dialog() = compose.onNode(isRoot() and hasAnyDescendant(hasText(TITLE)))

  private fun showSheet() {
    compose.setContent {
      if (mounted.value) {
        AndroidView(factory = ::sheetWrapper)
      }
    }
  }

  private fun sheetWrapper(context: Context) = ReadingBookmarkSheetWrapper(context, target) {
    dismissals++
    mounted.value = false
  }.apply {
    readingBookmarkUpdater = updater
    readingBookmarkSheetPresenterFactory =
      ReadingBookmarkSheetPresenter.Factory { target, isNested, onAction ->
        ReadingBookmarkSheetPresenter(
          target, isNested, onAction,
          ReadingBookmarksInUse(FakeReadingBookmarksDao, FakeReadingBookmarkSlotStore(ReadingBookmarkType.TEAL)),
          FakeQuranNaming, QuranInfo(MadaniDataSource()), scope
        )
      }
  }

  private companion object {
    const val TITLE = "Reading bookmarks"
  }
}

private class FakeReadingBookmarkUpdater : ReadingBookmarkUpdater {
  val actions = mutableListOf<ReadingBookmarkAction>()
  val fromToolbar = mutableListOf<Boolean>()

  override fun placeReadingBookmark(slot: ReadingBookmarkType, target: ReadingBookmarkTarget, isFromToolbar: Boolean) {
    actions += ReadingBookmarkAction.Place(slot, target)
    fromToolbar += isFromToolbar
  }

  override fun clearReadingBookmark(slot: ReadingBookmarkType, isFromToolbar: Boolean) {
    actions += ReadingBookmarkAction.Clear(slot)
    fromToolbar += isFromToolbar
  }
}

private object FakeReadingBookmarksDao : ReadingBookmarksDao {
  override fun readingBookmarksFlow() = flowOf(emptyList<ReadingBookmark>())
  override suspend fun readingBookmarks() = unused()
  override suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun setAyahReadingBookmark(slot: ReadingBookmarkType, suraAyah: SuraAyah) = unused()
  override suspend fun clearReadingBookmark(slot: ReadingBookmarkType) = unused()
  override suspend fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?) = unused()
  override suspend fun isPageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun togglePageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun updateReadingBookmarks(
    ayah: SuraAyah,
    added: List<ReadingBookmark>,
    removed: List<ReadingBookmark>
  ) = unused()
}

private object FakeQuranNaming : QuranNaming {
  override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = "Sura $sura, ayah $ayah"
  override fun getSuraPageString(context: Context, page: Int) = "Page $page"
  override fun getPageSubtitle(context: Context, ayah: SuraAyah) = unused()
}

private fun unused(): Nothing = error("Unexpected call")
