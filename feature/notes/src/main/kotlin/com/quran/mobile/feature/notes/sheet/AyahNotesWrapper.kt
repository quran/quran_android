package com.quran.mobile.feature.notes.sheet

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.dao.NotesDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.QuranReadingScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.feature.notes.presenter.NotesSession
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject

@ContributesTo(QuranReadingScope::class)
interface AyahNotesComponent {
  fun inject(view: AyahNotesWrapper)
}

/** Keep the sheet attached while editing. Remove it in [onDismissed]. */
class AyahNotesWrapper(
  context: Context,
  provider: QuranReadingActivityComponentProvider,
  start: SuraAyah,
  end: SuraAyah,
  onOpenNote: (String) -> Unit,
  onAddNote: (SuraAyah, SuraAyah) -> Unit,
  private val onDismissed: () -> Unit
) : AbstractComposeView(context) {
  @Inject lateinit var notesDao: NotesDao
  @Inject lateinit var quranNaming: QuranNaming
  @Inject lateinit var appScope: AppCoroutineScope

  private val presenter: AyahNotesPresenter

  init {
    (provider.provideQuranReadingActivityComponent() as AyahNotesComponent).inject(this)
    presenter = AyahNotesPresenter(NotesSession(notesDao, appScope), NoteRange(start, end), onOpenNote, onAddNote)
  }

  @Composable
  override fun Content() {
    val scope = rememberCoroutineScope()
    val states = remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
    val state by states.collectAsState()
    LifecycleStartEffect(Unit) {
      onStopOrDispose { state.eventSink(AyahNotesEvent.Stop) }
    }
    if (state.isDismissed) {
      LaunchedEffect(Unit) { onDismissed() }
      return
    }

    QuranTheme {
      ModalBottomSheet(
        onDismissRequest = { state.eventSink(AyahNotesEvent.Dismiss) },
        sheetState = rememberBottomSheetState(
          initialValue = SheetValue.Hidden,
          enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
        ),
        dragHandle = null,
        shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp),
        contentWindowInsets = { WindowInsets.safeDrawing },
        containerColor = MaterialTheme.colorScheme.surface
      ) {
        AyahNotesSheet(state, quranNaming)
      }
    }
  }
}
