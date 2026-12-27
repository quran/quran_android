package com.quran.mobile.feature.sync

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import com.quran.data.core.QuranConstants
import com.quran.data.core.QuranInfo
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.bookmark.model.ReadingBookmarkPageMapper
import com.quran.mobile.di.QuranApplicationComponentProvider
import com.quran.mobile.feature.sync.di.QuranSyncComponentInterface
import com.quran.mobile.feature.sync.presenter.AccountSyncPresenter
import com.quran.mobile.feature.sync.state.AccountSyncEvent
import com.quran.mobile.feature.sync.state.AccountSyncState
import com.quran.mobile.feature.sync.state.HeldItemRowState.Edit
import com.quran.shared.auth.model.AuthState
import com.quran.shared.auth.model.AuthenticationCancelledException
import com.quran.shared.persistence.model.ReadingBookmarkSlot
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

fun interface NoteEditorNavigator {
  /** Open the existing note by [id]. The editor loads its contents locally. */
  fun openNote(activity: Activity, id: String)
}

class QuranSyncActivity : FragmentActivity() {

  @Inject
  lateinit var syncManager: QuranSyncManager

  @Inject
  lateinit var quranInfo: QuranInfo

  @Inject
  lateinit var collectionRenameDialogFactory: CollectionRenameDialogFactory

  @Inject
  lateinit var noteEditorNavigator: NoteEditorNavigator

  @Inject
  lateinit var readingBookmarksDao: ReadingBookmarksDao

  @Inject
  lateinit var pageMapper: ReadingBookmarkPageMapper

  private var readingBookmarkToRename by mutableStateOf<Edit.ReadingBookmark?>(null)
  private var isSigningIn by mutableStateOf(false)
  private var signInError by mutableStateOf<String?>(null)
  private var editError by mutableStateOf(false)
  private var editJob: Job? = null
  private var refreshProfileOnResume = false
  private var profileRefreshJob: Job? = null
  private var authActivityRegistration: QuranSyncManager.AuthActivityRegistration? = null
  private var accountSyncState: StateFlow<AccountSyncState>? = null

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    val injector = (application as? QuranApplicationComponentProvider)
      ?.provideQuranApplicationComponent() as? QuranSyncComponentInterface
    injector?.quranSyncComponentFactory()?.generate()?.inject(this)

    if (!syncManager.isConfigured) {
      finish()
      return
    }

    refreshProfileOnResume = savedInstanceState?.getBoolean("refreshProfileOnResume") ?: false
    savedInstanceState?.getString("renameBookmarkId")?.let { id ->
      readingBookmarkToRename = Edit.ReadingBookmark(
        id,
        ReadingBookmarkSlot.valueOf(savedInstanceState.getString("renameBookmarkSlot")!!),
        savedInstanceState.getString("renameBookmarkName").orEmpty()
      )
    }
    authActivityRegistration = syncManager.registerAuthActivity(this)
    enableEdgeToEdge()

    signInError = savedInstanceState?.getString("signInError")
    if (isSignInOnly) {
      if (savedInstanceState == null) {
        signIn()
      } else if (signInError == null) {
        // takes over the previous instance's login; a new process has none
        runSignIn { syncManager.awaitPendingLogin() }
      }
    }

    val savedReviewSession = savedInstanceState?.takeIf { it.containsKey("reviewSession") }?.getInt("reviewSession")
    val isStarted = lifecycle.currentStateFlow.map { it.isAtLeast(Lifecycle.State.STARTED) }
    val states = AccountSyncPresenter(syncManager, pageMapper).launchIn(lifecycleScope, isStarted, savedReviewSession)
    accountSyncState = states
    lifecycleScope.launch {
      states.first { it == AccountSyncState.SessionEnded }
      finish()
    }

    val verses = QuranVerses((1..QuranConstants.NUMBER_OF_SURAS).map(quranInfo::getNumberOfAyahs))
    setContent {
      QuranTheme {
        val state = states.collectAsState().value
        if (state is AccountSyncState.WaitingForSession) {
          val hasPendingLogin by syncManager.hasPendingLogin.collectAsState()
          QuranSyncScreen(
            syncManager = syncManager,
            isSigningIn = isSigningIn || hasPendingLogin,
            signInError = signInError,
            onSignIn = ::signIn,
            onBackPressed = { finish() }
          )
        } else if (state is AccountSyncState.SignedIn) {
          key(state.session) {
            var showSyncActivity by rememberSaveable { mutableStateOf(false) }
            val screenState = rememberSaveableStateHolder()
            BackHandler(enabled = showSyncActivity) { showSyncActivity = false }
            screenState.SaveableStateProvider(if (showSyncActivity) "activity" else "account") {
              if (showSyncActivity) {
                SyncActivityScreen(
                  activity = state.activity,
                  heldRows = state.heldRows,
                  verses = verses,
                  onBackPressed = { showSyncActivity = false },
                  onSyncNow = { state.eventSink(AccountSyncEvent.SyncNow) },
                  onEdit = ::editHeldItem
                )
              } else {
                AccountSyncScreen(
                  state = state,
                  verses = verses,
                  onBackPressed = { finish() },
                  onManageAccount = ::openProfile,
                  onSyncActivity = { showSyncActivity = true },
                  onEdit = ::editHeldItem
                )
              }
            }
          }
          readingBookmarkToRename?.let { bookmark ->
            ReadingBookmarkRenameDialog(
              bookmark = bookmark,
              onRename = { name ->
                check(currentReadingBookmarks().any { it.id == bookmark.id })
                readingBookmarksDao.renameReadingBookmark(bookmark.slot.type, name)
              },
              onDismiss = { readingBookmarkToRename = null }
            )
          }
          if (editError) {
            AlertDialog(
              onDismissRequest = { editError = false },
              text = { Text(stringResource(R.string.quran_sync_error_unknown)) },
              confirmButton = {
                TextButton(onClick = { editError = false }) {
                  Text(stringResource(android.R.string.ok))
                }
              }
            )
          }
        }
      }
    }
  }

  private val isSignInOnly: Boolean
    get() = intent.getBooleanExtra(EXTRA_SIGN_IN, false)

  private fun signIn() = runSignIn {
    // the browser launcher registers with the activity as it's created
    lifecycle.withStarted {}
    syncManager.login()
  }

  private fun runSignIn(login: suspend () -> Unit) {
    if (!isSigningIn) {
      isSigningIn = true
      signInError = null
      lifecycleScope.launch {
        try {
          login()
          val state =
            syncManager.authState.first { it != AuthState.Restoring && it != AuthState.Loading }
          if (isSignInOnly && state !is AuthState.Error) finish()
        } catch (_: AuthenticationCancelledException) {
          if (isSignInOnly) finish()
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          signInError = e.message.orEmpty()
        } finally {
          isSigningIn = false
        }
      }
    }
  }

  private fun editHeldItem(edit: Edit) {
    if (editJob?.isActive == true) return
    editJob = lifecycleScope.launch {
      try {
        when (edit) {
          is Edit.Note -> noteEditorNavigator.openNote(this@QuranSyncActivity, edit.id)
          is Edit.Collection -> {
            val collection = syncManager.quranDataService.collectionsWithBookmarks.first()
              .first { it.collection.id == edit.id }.collection
            check(!collection.isDefault && !collection.isReadOnly)
            if (!supportFragmentManager.isStateSaved &&
              supportFragmentManager.findFragmentByTag("collectionRename") == null) {
              collectionRenameDialogFactory.create(collection.id, collection.name)
                .show(supportFragmentManager, "collectionRename")
            }
          }
          is Edit.ReadingBookmark -> {
            val bookmark = currentReadingBookmarks().first { it.id == edit.id }
            readingBookmarkToRename = Edit.ReadingBookmark(bookmark.id, bookmark.slot, bookmark.name.orEmpty())
          }
        }
      } catch (exception: CancellationException) {
        throw exception
      } catch (_: Exception) {
        editError = true
      }
    }
  }

  private suspend fun currentReadingBookmarks() = syncManager.quranDataService
    .readingBookmarks(pageMapper.mushafFor(pageMapper.currentPageType())).first().all

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putBoolean("refreshProfileOnResume", refreshProfileOnResume)
    signInError?.let { outState.putString("signInError", it) }
    accountSyncState?.value?.reviewSession?.let { outState.putInt("reviewSession", it) }
    readingBookmarkToRename?.let { bookmark ->
      outState.putString("renameBookmarkId", bookmark.id)
      outState.putString("renameBookmarkSlot", bookmark.slot.name)
      outState.putString("renameBookmarkName", bookmark.name)
    }
    super.onSaveInstanceState(outState)
  }

  override fun onResume() {
    super.onResume()
    // Custom Tabs have no close callback; refresh once when this screen resumes.
    if (refreshProfileOnResume) {
      profileRefreshJob?.cancel()
      profileRefreshJob = lifecycleScope.launch {
        // Activity restoration can finish before the stored sign-in session is restored.
        syncManager.authState.first { it is AuthState.Success }
        syncManager.refreshProfile()
        refreshProfileOnResume = false
      }
    }
  }

  override fun onDestroy() {
    // the browser result comes back to this screen, so a login can't outlive it being closed
    if (isFinishing) syncManager.cancelPendingLogin(authActivityRegistration)
    syncManager.unregisterAuthActivity(authActivityRegistration)
    authActivityRegistration = null
    super.onDestroy()
  }

  private fun openProfile() {
    try {
      CustomTabsIntent.Builder()
        .setShowTitle(true)
        .build()
        .launchUrl(this, Uri.parse(syncManager.profileUrl))
      refreshProfileOnResume = true
    } catch (_: ActivityNotFoundException) {
      // no browser to open the profile in
    }
  }

  companion object {
    private const val EXTRA_SIGN_IN = "signIn"

    fun signInIntent(context: Context): Intent =
      Intent(context, QuranSyncActivity::class.java).putExtra(EXTRA_SIGN_IN, true)
  }
}
