package com.quran.mobile.feature.ayahmenu

import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntRect
import androidx.core.view.ViewCompat
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.QuranReadingScope
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.isAt
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahmenu.presenter.PageBookmarkPresenter
import com.quran.mobile.feature.ayahmenu.state.PageBookmarkState
import com.quran.mobile.feature.ayahmenu.ui.PageRibbon as PageRibbonContent
import com.quran.page.common.ribbon.PageRibbon
import com.quran.page.common.ribbon.PageRibbonFactory
import com.quran.page.common.ribbon.PageRibbonSpace
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@ContributesBinding(QuranReadingScope::class)
class PageRibbonViewFactory @Inject constructor(
  private val presenterFactory: PageBookmarkPresenter.Factory,
  private val readingBookmarkTracker: ReadingBookmarkTracker
) : PageRibbonFactory {
  override fun create(context: Context, page: Int, onMoveLabel: (Int) -> Unit): PageRibbon {
    val target = ReadingBookmarkTarget.Page(page)
    val presenter = presenterFactory.create(flowOf(target), isFromToolbar = false)
    return PageRibbonView(context, target, presenter, readingBookmarkTracker, onMoveLabel)
  }
}

internal class PageRibbonView(
  context: Context,
  private val target: ReadingBookmarkTarget.Page,
  private val presenter: PageBookmarkPresenter,
  private val readingBookmarkTracker: ReadingBookmarkTracker,
  private val onMoveLabel: (Int) -> Unit
) : FrameLayout(context), PageRibbon {
  override val view: View get() = this
  override var space by mutableStateOf<PageRibbonSpace?>(null)
  override var isNightMode by mutableStateOf(false)

  private val scope = MainScope()
  private var waitForBookmark: Job? = null

  init {
    // pages are always left to right, but the card isn't
    layoutDirection = LAYOUT_DIRECTION_LOCALE
  }

  // most pages never have one, so they don't pay for a composition
  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    if (childCount == 0) {
      waitForBookmark = scope.launch {
        readingBookmarkTracker.bookmarks.first { bookmarks -> bookmarks.all.any { it.isAt(target) } }
        addView(ComposeView(context).apply { setContent { Ribbon() } })
      }
    }
  }

  override fun onDetachedFromWindow() {
    waitForBookmark?.cancel()
    super.onDetachedFromWindow()
  }

  @Composable
  private fun Ribbon() {
    val scope = rememberCoroutineScope()
    val states = remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
    val state = states.collectAsState().value as? PageBookmarkState.Loaded ?: return
    val space = space ?: return
    QuranTheme {
      PageRibbonContent(
        state, space, isNightMode, onMoveLabel, cameras = remember(space) { camerasFrom(space) }
      )
    }
  }

  private fun camerasFrom(space: PageRibbonSpace): List<IntRect> {
    // two pages meet in the middle, away from any corner
    if (space.hasFacingPage) return emptyList()
    val cutout = ViewCompat.getRootWindowInsets(this)?.displayCutout
    return cutout?.boundingRects.orEmpty().map {
      if (space.isFoldOnLeft) {
        IntRect(it.left, it.top, it.right, it.bottom)
      } else {
        IntRect(width - it.right, it.top, width - it.left, it.bottom)
      }
    }
  }
}
