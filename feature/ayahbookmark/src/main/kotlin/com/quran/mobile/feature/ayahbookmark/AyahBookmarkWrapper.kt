package com.quran.mobile.feature.ayahbookmark

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.ComposeView
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahbookmark.di.AyahBookmarkWrapperInjector
import com.quran.mobile.feature.ayahbookmark.presenter.AyahBookmarkPresenter
import com.quran.mobile.feature.ayahbookmark.ui.AyahBookmark
import dev.zacsweers.metro.Inject

class AyahBookmarkWrapper(
  context: Context,
  currentAyah: SuraAyah,
  onCollectionCreated: () -> Unit,
  onDismissed: () -> Unit
) : FrameLayout(context) {

  @Inject
  lateinit var ayahBookmarkPresenterFactory: AyahBookmarkPresenter.Factory

  init {
    (context as AyahBookmarkWrapperInjector).injectAyahBookmarkWrapper(this)
    val presenter = ayahBookmarkPresenterFactory.create(currentAyah, onCollectionCreated)
    val composeView = ComposeView(context).apply {
      setContent {
        val scope = rememberCoroutineScope()
        val states = remember {
          scope.launchMolecule(mode = RecompositionMode.ContextClock) { presenter.present() }
        }
        val state by states.collectAsState()
        QuranTheme {
          AyahBookmark(state, onDismissed)
        }
      }
    }
    addView(composeView, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
  }
}
