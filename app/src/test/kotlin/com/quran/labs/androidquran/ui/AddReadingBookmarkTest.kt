package com.quran.labs.androidquran.ui

import android.os.Bundle
import android.os.Looper
import android.widget.TextView
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarkType.RED
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.fragment.BookmarksFragment
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.test.TestDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import com.google.android.material.R as MaterialR

@Config(application = TestApplication::class, sdk = [33], qualifiers = "en")
@RunWith(RobolectricTestRunner::class)
class AddReadingBookmarkTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()
  @get:Rule val compose = createEmptyComposeRule()

  @Test
  fun `a refused color keeps the typed name and takes the next one`() {
    val bookmarksTab = Bundle().apply { putInt("si_selected_tab", 2) }
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      val home = controller.setup(bookmarksTab).get()
      settle()
      val tab = home.supportFragmentManager.fragments.filterIsInstance<BookmarksFragment>().single()
      val presenter = tab.bookmarkPresenter
      fun inUse() = await {
        presenter.loadBookmarks().readingBookmarks.enabled.filter { it.name != null }.map { it.slot to it.name }
      }
      compose.waitUntil(5_000) { settle(); presenter.nextReadingBookmark() == TEAL }

      tab.onAddReadingBookmarkClick()
      compose.onNode(hasSetTextAction()).performTextInput("Hifz")
      // as if another device took the color meanwhile
      assertThat(await { presenter.addReadingBookmark(TEAL, "Khatmah") }).isTrue()
      compose.waitUntil(5_000) { settle(); presenter.nextReadingBookmark() == RED }
      compose.onNodeWithText("Add").performClick()
      settle()
      assertThat(inUse()).containsExactly(TEAL to "Khatmah")
      compose.onNodeWithText("Hifz").assertExists()

      compose.waitUntil(5_000) {
        settle()
        val add = compose.onAllNodesWithText("Add")
        if (add.fetchSemanticsNodes().isNotEmpty()) add[0].performClick()
        inUse().size == 2
      }
      assertThat(inUse()).containsExactly(TEAL to "Khatmah", RED to "Hifz").inOrder()
      compose.waitUntil(5_000) { settle(); compose.onAllNodesWithText("Add").fetchSemanticsNodes().isEmpty() }

      // other tests share this database
      presenter.delete(listOf(row(TEAL), row(RED)))
      compose.waitUntil(5_000) { inUse().isEmpty() }
      presenter.undoDeletion()
      compose.waitUntil(5_000) { inUse().size == 2 }
      presenter.delete(listOf(row(TEAL), row(RED)))
      compose.waitUntil(5_000) { inUse().isEmpty() }
    }
  }

  @Test
  fun `removing one of several names it in the message`() {
    val bookmarksTab = Bundle().apply { putInt("si_selected_tab", 2) }
    Robolectric.buildActivity(QuranActivity::class.java).use { controller ->
      val home = controller.setup(bookmarksTab).get()
      settle()
      val tab = home.supportFragmentManager.fragments.filterIsInstance<BookmarksFragment>().single()
      val presenter = tab.bookmarkPresenter
      assertThat(await { presenter.addReadingBookmark(TEAL, "Khatmah") }).isTrue()
      assertThat(await { presenter.addReadingBookmark(RED, "Hifz") }).isTrue()
      compose.waitUntil(5_000) { settle(); presenter.readingBookmark(RED)?.name == "Hifz" }

      // under the header and teal
      tab.onLongClick(row(RED), 2)
      tab.onContextualActionClicked(R.id.cab_delete)
      settle()
      val message = home.findViewById<TextView>(MaterialR.id.snackbar_text)
      assertThat(message.text.toString()).isEqualTo("Removed bookmark “Hifz”")

      // other tests share this database
      presenter.delete(listOf(row(TEAL), row(RED)))
      compose.waitUntil(5_000) {
        await { presenter.loadBookmarks().readingBookmarks.enabled.none { it.name != null } }
      }
    }
  }

  private fun row(slot: ReadingBookmarkType) =
    QuranRow.Builder().withType(QuranRow.PAGE_READING_BOOKMARK).withPage(1).withReadingBookmarkType(slot).build()

  // the database's first write needs the main thread, so this can't block it
  private fun <T> await(block: suspend () -> T): T {
    val result = CoroutineScope(Dispatchers.IO).async { withTimeout(5_000) { block() } }
    while (!result.isCompleted) {
      settle()
      Thread.sleep(5)
    }
    return runBlocking { result.await() }
  }

  private fun settle() = repeat(3) {
    dispatcherRule.testDispatcher.scheduler.runCurrent()
    shadowOf(Looper.getMainLooper()).idle()
  }
}
