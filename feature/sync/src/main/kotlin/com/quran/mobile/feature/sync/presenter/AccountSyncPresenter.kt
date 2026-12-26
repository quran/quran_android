package com.quran.mobile.feature.sync.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.quran.mobile.bookmark.model.ReadingBookmarkPageMapper
import com.quran.mobile.feature.sync.QuranSyncManager
import com.quran.mobile.feature.sync.state.AccountSettingsEvent
import com.quran.mobile.feature.sync.state.AccountSyncEvent
import com.quran.mobile.feature.sync.state.AccountSyncState
import com.quran.mobile.feature.sync.state.HeldItemLookup
import com.quran.mobile.feature.sync.state.heldItemRows
import com.quran.mobile.feature.sync.state.signOutWarning
import com.quran.shared.auth.model.AuthState
import com.quran.shared.persistence.model.CollectionWithAyahBookmarks
import com.quran.shared.persistence.model.Note
import com.quran.shared.persistence.model.ReadingBookmark
import com.quran.shared.pipeline.UnsyncedItemCounts
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.seconds
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

internal class AccountSyncPresenter(
  private val authState: StateFlow<AuthState>,
  private val signedInSession: StateFlow<Int?>,
  private val accountPresenter: AccountSettingsPresenter,
  private val notes: Flow<List<Note>>,
  private val collections: Flow<List<CollectionWithAyahBookmarks>>,
  private val readingBookmarks: Flow<List<ReadingBookmark>>,
  private val unsyncedItems: Flow<UnsyncedItemCounts>,
  private val signOut: suspend () -> Unit
) {
  @Inject
  @OptIn(ExperimentalCoroutinesApi::class)
  constructor(syncManager: QuranSyncManager, pageMapper: ReadingBookmarkPageMapper) : this(
    syncManager.authState,
    syncManager.signedInSession,
    AccountSettingsPresenter(syncManager),
    syncManager.quranDataService.notes,
    syncManager.quranDataService.collectionsWithBookmarks,
    pageMapper.pageTypeFlow().flatMapLatest { pageType ->
      syncManager.quranDataService.readingBookmarks(pageMapper.mushafFor(pageType)).map { it.all }
    },
    syncManager.quranDataService.unsyncedItems,
    syncManager::logout
  )

  fun launchIn(
    scope: CoroutineScope,
    observing: Flow<Boolean>,
    savedReviewSession: Int? = null
  ): StateFlow<AccountSyncState> =
    scope.launchMolecule(RecompositionMode.Immediate) { present(observing, savedReviewSession) }

  @Composable
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun present(observing: Flow<Boolean>, savedReviewSession: Int?): AccountSyncState {
    // Bind this screen to its first login. The app tracker also knows about account changes
    // that started before this presenter was created, while a profile was unavailable.
    var firstSession by remember { mutableStateOf(signedInSession.value) }
    var sessionEnded by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
      if (firstSession == null) firstSession = signedInSession.filterNotNull().first()
      signedInSession.first { it != firstSession }
      sessionEnded = true
    }
    val session = firstSession ?: return AccountSyncState.WaitingForSession(savedReviewSession)
    fun isCurrentSession() = !sessionEnded && signedInSession.value == session && authState.value is AuthState.Success
    if (!isCurrentSession()) return AccountSyncState.SessionEnded

    val account = accountPresenter.presentSignedIn(observing)
    var isSigningOut by remember { mutableStateOf(false) }
    var signOutError by remember { mutableStateOf<String?>(null) }
    var isReadingSignOutCounts by remember { mutableStateOf(false) }
    var isConfirmingSignOut by remember { mutableStateOf(false) }
    var reviewingSignOut by remember { mutableStateOf(savedReviewSession == session) }
    var signOutCounts by remember { mutableStateOf<UnsyncedItemCounts?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(isReadingSignOutCounts) {
      if (isReadingSignOutCounts) {
        try {
          // the sdk skips failed snapshots, so the first value may never arrive.
          signOutCounts = withTimeoutOrNull(5.seconds) { unsyncedItems.first() }
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          signOutCounts = null
        } finally {
          isReadingSignOutCounts = false
        }
        isConfirmingSignOut = true
      }
    }

    val lookup by remember {
      observing.distinctUntilChanged().flatMapLatest { isObserving ->
        if (isObserving) {
          combine(notes, collections, readingBookmarks) { notes, collections, bookmarks ->
            HeldItemLookup(notes, collections.map { it.collection }, bookmarks)
          }
        } else {
          emptyFlow()
        }
      }
    }.collectAsState(initial = HeldItemLookup())

    val activity = account.activity
    return AccountSyncState.SignedIn(
      session = session,
      profile = account.profile,
      activity = activity,
      heldRows = heldItemRows(if (reviewingSignOut) activity.heldItems else activity.shownHeldItems, lookup),
      reviewingSignOut = reviewingSignOut,
      recentRuns = activity.runs.take(PREVIEW_COUNT).toImmutableList(),
      signOutWarning = if (isConfirmingSignOut) {
        signOutWarning(signOutCounts, activity.blockingItems.size)
      } else {
        null
      },
      isSigningOut = isSigningOut,
      signOutError = signOutError,
      eventSink = handle@{ event ->
        if (!isCurrentSession()) return@handle
        when (event) {
          AccountSyncEvent.SyncNow -> {
            if (!isSigningOut) {
              account.eventSink(AccountSettingsEvent.SyncNow)
            }
          }
          AccountSyncEvent.RequestSignOut -> {
            if (!isSigningOut && !isReadingSignOutCounts && !isConfirmingSignOut) {
              isReadingSignOutCounts = true
            }
          }
          AccountSyncEvent.DismissSignOutConfirmation -> isConfirmingSignOut = false
          AccountSyncEvent.ReviewUnsyncedItems -> {
            if (isConfirmingSignOut) {
              isConfirmingSignOut = false
              reviewingSignOut = true
            }
          }
          AccountSyncEvent.ConfirmSignOut -> {
            if (!isSigningOut && isConfirmingSignOut) {
              isConfirmingSignOut = false
              isSigningOut = true
              signOutError = null
              scope.launch {
                try {
                  signOut()
                  sessionEnded = true
                } catch (e: CancellationException) {
                  throw e
                } catch (e: Exception) {
                  signOutError = e.message.orEmpty()
                } finally {
                  isSigningOut = false
                }
              }
            }
          }
          AccountSyncEvent.DismissSignOutError -> signOutError = null
        }
      }
    )
  }

  private companion object {
    const val PREVIEW_COUNT = 3
  }
}
