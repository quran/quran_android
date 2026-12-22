package com.quran.mobile.feature.notes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.retain.retain
import androidx.compose.ui.platform.LocalFocusManager
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.dao.NotesDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.source.ArabicShareTextSource
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.findSuraNameMatches
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.presenter.NotesEvent
import com.quran.mobile.feature.notes.presenter.NotesPresenter
import com.quran.mobile.feature.notes.presenter.NotesSession
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject

@ContributesTo(AppScope::class)
interface NotesComponent {
  fun inject(activity: NotesActivity)
}

fun interface NotesNavigator {
  /** Open the reader above [activity] in the last reading mode, highlighting [ayah]. */
  fun openAyah(activity: Activity, ayah: SuraAyah)
}

class NotesActivity : AppCompatActivity() {
  @Inject lateinit var notesDao: NotesDao
  @Inject lateinit var arabicSource: ArabicShareTextSource
  @Inject lateinit var uthmaniSource: UthmaniAyahTextSource
  @Inject lateinit var quranNaming: QuranNaming
  @Inject lateinit var typefaceProvider: UthmaniTypefaceProvider
  @Inject lateinit var navigator: NotesNavigator
  @Inject lateinit var appScope: AppCoroutineScope

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val provider = application as QuranApplicationComponentProvider
    (provider.provideQuranApplicationComponent() as NotesComponent).inject(this)
    enableEdgeToEdge()
    setContent {
      QuranTheme {
        val session = retain { NotesSession(notesDao, appScope) }
        val presenter = remember {
          NotesPresenter(
            session,
            uthmaniSource,
            matchingSuras = { findSuraNameMatches(this, it).keys },
            onOpenNote = { startActivity(NoteEditorActivity.readNoteIntent(this, it)) },
            onOpenAyah = { navigator.openAyah(this, it) },
            onShare = { notes ->
              val send = notesShareIntent(this, notes, arabicSource, quranNaming) { file ->
                FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
              }
              if (lifecycle.currentState == Lifecycle.State.RESUMED && !isFinishing) {
                startActivity(Intent.createChooser(send, getString(R.string.notes_share)))
              }
            },
            onBack = ::finish
          )
        }
        val scope = rememberCoroutineScope()
        val states = remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
        val state by states.collectAsState()
        val focusManager = LocalFocusManager.current
        LifecycleStartEffect(Unit) {
          onStopOrDispose {
            if (state.search != null) focusManager.clearFocus()
            state.eventSink(NotesEvent.Stop)
          }
        }
        NotesScreen(state, quranNaming, typefaceProvider)
      }
    }
  }

  companion object {
    fun intent(context: Context): Intent = Intent(context, NotesActivity::class.java)
  }
}
