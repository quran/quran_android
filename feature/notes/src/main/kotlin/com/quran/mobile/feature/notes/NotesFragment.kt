package com.quran.mobile.feature.notes

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.data.dao.NotesDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.source.ArabicShareTextSource
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.findSuraNameMatches
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.notes.presenter.NotesEvent
import com.quran.mobile.feature.notes.presenter.NotesPresenter
import com.quran.mobile.feature.notes.presenter.NotesSession
import com.quran.mobile.feature.notes.presenter.NotesState
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.UthmaniTypefaceProvider
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject

@ContributesTo(AppScope::class)
interface NotesComponent {
  fun inject(fragment: NotesFragment)
}

fun interface NotesNavigator {
  /** Open the reader above [activity] in the last reading mode, highlighting [ayah]. */
  fun openAyah(activity: Activity, ayah: SuraAyah)
}

/** The Notes tab of the home screen. */
class NotesFragment : Fragment() {
  @Inject lateinit var notesDao: NotesDao
  @Inject lateinit var arabicSource: ArabicShareTextSource
  @Inject lateinit var uthmaniSource: UthmaniAyahTextSource
  @Inject lateinit var quranNaming: QuranNaming
  @Inject lateinit var typefaceProvider: UthmaniTypefaceProvider
  @Inject lateinit var navigator: NotesNavigator
  @Inject lateinit var appScope: AppCoroutineScope

  private var isCurrentTab by mutableStateOf(false)
  private var isInView by mutableStateOf(false)
  private var state: NotesState? = null
  private var shareAllItem: MenuItem? = null

  override fun onAttach(context: Context) {
    super.onAttach(context)
    val provider = context.applicationContext as QuranApplicationComponentProvider
    (provider.provideQuranApplicationComponent() as NotesComponent).inject(this)
    setHasOptionsMenu(true)
  }

  override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
    val composeView = ComposeView(requireContext()).apply {
      id = R.id.notes_compose_view
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
      setContent {
        QuranTheme { NotesTab() }
      }
    }
    return NotesTabLayout(requireContext(), onSwipedIntoView = { isInView = true }).apply { addView(composeView) }
  }

  override fun onDestroyView() {
    state = null
    super.onDestroyView()
  }

  // The pager calls this when the selected tab changes.
  override fun setMenuVisibility(menuVisible: Boolean) {
    super.setMenuVisibility(menuVisible)
    isCurrentTab = menuVisible
    if (menuVisible) isInView = true
  }

  override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
    super.onCreateOptionsMenu(menu, inflater)
    shareAllItem = menu.findItem(R.id.notes_share_all)
    shareAllItem?.isVisible = state?.canShareAll == true
  }

  override fun onDestroyOptionsMenu() {
    shareAllItem = null
    super.onDestroyOptionsMenu()
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    if (item.itemId != R.id.notes_share_all) return super.onOptionsItemSelected(item)
    state?.eventSink?.invoke(NotesEvent.ShareAll)
    return true
  }

  @Composable
  private fun NotesTab() {
    // the pager creates every tab at startup, so wait until this one is selected or swiped into view
    var wasSeen by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isInView) {
      if (isInView) wasSeen = true
    }
    if (wasSeen) {
      Notes()
    } else {
      Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
    }
  }

  @Composable
  private fun Notes() {
    val session = retain { NotesSession(notesDao, appScope) }
    val presenter = remember {
      val activity = requireActivity()
      NotesPresenter(
        session,
        uthmaniSource,
        matchingSuras = { findSuraNameMatches(activity, it).keys },
        onOpenNote = { startActivity(NoteEditorActivity.readNoteIntent(activity, it)) },
        onOpenAyah = { navigator.openAyah(activity, it) },
        onShare = ::share
      )
    }
    val scope = rememberCoroutineScope()
    val states = remember { scope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
    val state by states.collectAsState()
    SideEffect {
      this.state = state
      shareAllItem?.isVisible = state.canShareAll
    }
    val focusManager = LocalFocusManager.current
    LifecycleStartEffect(Unit) {
      onStopOrDispose {
        focusManager.clearFocus()
        state.eventSink(NotesEvent.Stop)
      }
    }
    LaunchedEffect(isCurrentTab) {
      if (!isCurrentTab) focusManager.clearFocus()
    }
    BackHandler(enabled = isCurrentTab && state.canGoBack) { state.eventSink(NotesEvent.Back) }
    NotesScreen(state, quranNaming, typefaceProvider)
  }

  private suspend fun share(notes: List<Note>) {
    val activity = requireActivity()
    val send = notesShareIntent(activity, notes, arabicSource, quranNaming) { file ->
      FileProvider.getUriForFile(activity, "${activity.packageName}.fileprovider", file)
    }
    if (activity.lifecycle.currentState == Lifecycle.State.RESUMED && !activity.isFinishing) {
      startActivity(Intent.createChooser(send, getString(R.string.notes_share)))
    }
  }
}
