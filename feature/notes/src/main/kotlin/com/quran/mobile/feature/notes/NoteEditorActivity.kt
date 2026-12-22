package com.quran.mobile.feature.notes

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.core.content.IntentCompat
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.dao.NotesDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.presenter.NoteEditorPresenter
import com.quran.mobile.feature.notes.presenter.rememberNoteEditorPresenter
import com.quran.mobile.feature.notes.state.NoteEditorEvent
import com.quran.mobile.feature.notes.state.NoteEditorResult
import com.quran.mobile.feature.notes.state.NoteEditorTarget
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject

@ContributesTo(AppScope::class)
interface NoteEditorComponent {
  fun inject(activity: NoteEditorActivity)
}

class NoteEditorActivity : AppCompatActivity() {
  @Inject lateinit var notesDao: NotesDao
  @Inject lateinit var uthmaniSource: UthmaniAyahTextSource
  @Inject lateinit var quranNaming: QuranNaming
  @Inject lateinit var typefaceProvider: UthmaniTypefaceProvider
  @Inject lateinit var appScope: AppCoroutineScope

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val target = target()
    if (target == null) {
      finish()
      return
    }

    val provider = application as QuranApplicationComponentProvider
    (provider.provideQuranApplicationComponent() as NoteEditorComponent).inject(this)
    enableEdgeToEdge()
    setContent {
      QuranTheme {
        val presenter = rememberNoteEditorPresenter(target, notesDao, uthmaniSource, appScope)
        NoteEditor(presenter, quranNaming, typefaceProvider) { result ->
          if (result == NoteEditorResult.NewNoteSaved) setResult(RESULT_OK)
          finish()
        }
      }
    }
  }

  private fun target(): NoteEditorTarget? {
    intent.getStringExtra(EXTRA_ID)?.let {
      return NoteEditorTarget.Existing(it, startReading = intent.getBooleanExtra(EXTRA_READ, false))
    }
    val start = IntentCompat.getSerializableExtra(intent, EXTRA_START, SuraAyah::class.java) ?: return null
    val end = IntentCompat.getSerializableExtra(intent, EXTRA_END, SuraAyah::class.java) ?: return null
    return NoteEditorTarget.New(NoteRange(start, end))
  }

  companion object {
    private const val EXTRA_START = "start"
    private const val EXTRA_END = "end"
    private const val EXTRA_ID = "noteId"
    private const val EXTRA_READ = "read"

    /** Returns RESULT_OK only when a new note was saved for the inclusive range. */
    fun newNoteIntent(context: Context, start: SuraAyah, end: SuraAyah): Intent =
      Intent(context, NoteEditorActivity::class.java).putExtra(EXTRA_START, start).putExtra(EXTRA_END, end)

    fun editNoteIntent(context: Context, id: String): Intent =
      Intent(context, NoteEditorActivity::class.java).putExtra(EXTRA_ID, id)

    internal fun readNoteIntent(context: Context, id: String): Intent =
      editNoteIntent(context, id).putExtra(EXTRA_READ, true)
  }
}

@Composable
internal fun NoteEditor(
  presenter: NoteEditorPresenter,
  quranNaming: QuranNaming,
  typefaceProvider: UthmaniTypefaceProvider,
  onResult: (NoteEditorResult) -> Unit
) {
  val scope = rememberCoroutineScope()
  val states = remember(presenter) { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
  val state by states.collectAsState()
  val result = state.result
  if (result != null) {
    LaunchedEffect(result) { onResult(result) }
  } else {
    BackHandler { state.eventSink(NoteEditorEvent.Close) }
    NoteEditorScreen(state, quranNaming, typefaceProvider)
  }
}
