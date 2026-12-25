package com.quran.mobile.feature.ayahmenu

import android.content.Context
import android.util.AttributeSet
import android.widget.FrameLayout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.di.QuranReadingScope
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.feature.ayahmenu.presenter.PageBookmarkPresenter
import com.quran.mobile.feature.ayahmenu.ui.PageBookmarkButton
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlin.math.roundToInt

@ContributesTo(QuranReadingScope::class)
interface PageBookmarkComponent {
  fun inject(view: PageBookmarkWrapper)
}

/** The reader toolbar's ribbon for the page on screen, and the card it opens. */
class PageBookmarkWrapper @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {
  @Inject lateinit var presenterFactory: PageBookmarkPresenter.Factory
  private var presenter by mutableStateOf<PageBookmarkPresenter?>(null)
  private var label by mutableStateOf("")
  private val content = ComposeView(context).apply { setContent { Ribbon() } }

  init {
    val size = (48 * resources.displayMetrics.density).roundToInt()
    minimumWidth = size
    minimumHeight = size
  }

  fun bind(
    provider: QuranReadingActivityComponentProvider,
    label: String,
    targets: Flow<ReadingBookmarkTarget.Page>,
    onShowOthers: (ReadingBookmarkTarget.Page) -> Unit
  ) {
    (provider.provideQuranReadingActivityComponent() as PageBookmarkComponent).inject(this)
    this.label = label
    presenter = presenterFactory.create(targets, onShowOthers)
  }

  // a toolbar measures its action views before attaching them, which Compose can't do
  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    addView(content)
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    removeView(content)
  }

  @Composable
  private fun Ribbon() {
    val presenter = presenter ?: return
    val states = key(presenter) {
      val scope = rememberCoroutineScope()
      remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
    }
    QuranTheme {
      PageBookmarkButton(states.collectAsState().value, label)
    }
  }
}
