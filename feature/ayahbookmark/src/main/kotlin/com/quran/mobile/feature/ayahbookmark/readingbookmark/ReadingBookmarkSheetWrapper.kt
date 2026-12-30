package com.quran.mobile.feature.ayahbookmark.readingbookmark

import android.content.Context
import android.widget.FrameLayout
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahbookmark.readingbookmark.di.ReadingBookmarkSheetWrapperInjector
import com.quran.mobile.feature.ayahbookmark.readingbookmark.presenter.ReadingBookmarkSheetPresenter
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetEvent
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetState
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ui.ReadingBookmarkNameDialog
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ui.ReadingBookmarkSheet
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch

class ReadingBookmarkSheetWrapper(
  context: Context,
  private val target: ReadingBookmarkTarget,
  private val isNested: Boolean = false,
  private val isAddingOnly: Boolean = false,
  private val onDismissed: () -> Unit
) : FrameLayout(context) {

  @Inject
  lateinit var readingBookmarkSheetPresenterFactory: ReadingBookmarkSheetPresenter.Factory

  @Inject
  lateinit var readingBookmarkUpdater: ReadingBookmarkUpdater

  private var chosenAction: ReadingBookmarkAction? = null

  private val actionSink: (ReadingBookmarkAction) -> Unit = { chosenAction = it }

  init {
    (context as? ReadingBookmarkSheetWrapperInjector)?.injectReadingBookmarkSheetWrapper(this)

    val composeView = ComposeView(context).apply {
      setContent {
        QuranTheme {
          ReadingBookmarkBottomSheet()
        }
      }
    }
    addView(composeView, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
  }

  @Composable
  private fun ReadingBookmarkBottomSheet() {
    val presenter = remember {
      readingBookmarkSheetPresenterFactory.create(target, isNested, isAddingOnly, actionSink)
    }
    val moleculeScope = rememberCoroutineScope()
    val stateFlow = remember {
      moleculeScope.launchMolecule(mode = RecompositionMode.ContextClock) {
        presenter.present()
      }
    }
    val state by stateFlow.collectAsState()

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(state.isDismissed) {
      if (state.isDismissed) {
        // a tap can cancel the hide animation, but must not skip finish()
        if (!isAddingOnly) launch { sheetState.hide() }.join()
        finish()
      }
    }

    if (!isAddingOnly) {
      ModalBottomSheet(
        onDismissRequest = { state.eventSink(ReadingBookmarkSheetEvent.Dismiss) },
        sheetState = sheetState,
        dragHandle = null,
        shape = RectangleShape,
        containerColor = Color.Transparent,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
        contentColor = MaterialTheme.colorScheme.onSurface
      ) {
        ReadingBookmarkSheet(state = state)
      }
    }
    NewReadingBookmarkDialog(state)
  }

  @Composable
  private fun NewReadingBookmarkDialog(state: ReadingBookmarkSheetState) {
    val slot = state.newSlot
    if (!state.isNamingNew || slot == null) return
    ReadingBookmarkNameDialog(
      slot = slot,
      name = null,
      isNew = true,
      isNameRequired = true,
      placeName = state.targetNameResolver(LocalContext.current, state.target),
      onConfirm = { state.eventSink(ReadingBookmarkSheetEvent.AddNew(slot, it.orEmpty())) },
      onDismiss = { state.eventSink(ReadingBookmarkSheetEvent.CancelNew) }
    )
  }

  // the ayah menu opens it for an ayah
  private val isFromToolbar: Boolean
    get() = target is ReadingBookmarkTarget.Page

  private fun finish() {
    val action = chosenAction
    chosenAction = null
    onDismissed()
    when (action) {
      is ReadingBookmarkAction.Place ->
        readingBookmarkUpdater.placeReadingBookmark(action.slot, action.target, isFromToolbar)

      is ReadingBookmarkAction.Add ->
        readingBookmarkUpdater.addReadingBookmark(action.slot, action.name, action.target)

      is ReadingBookmarkAction.Clear -> readingBookmarkUpdater.clearReadingBookmark(action.slot, isFromToolbar)
      null -> Unit
    }
  }
}
