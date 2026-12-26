package com.quran.mobile.feature.sync

import android.content.Context
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.dao.ReadingBookmarkSlotStore
import androidx.activity.ComponentActivity
import androidx.core.app.LocaleManagerCompat
import androidx.core.content.edit
import androidx.lifecycle.ProcessLifecycleOwner
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.shared.auth.di.AuthFlowFactoryProvider
import com.quran.shared.auth.model.AuthConfig
import com.quran.shared.auth.model.AuthState
import com.quran.shared.persistence.DriverFactory
import com.quran.shared.pipeline.AppEnvironment
import com.quran.shared.pipeline.di.AppGraph
import com.quran.shared.pipeline.di.SharedDependencyGraph
import com.quran.shared.pipeline.storage.createMobileSyncStorage
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.SingleIn
import io.ktor.http.URLBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.publicvalue.multiplatform.oidc.OpenIdConnectClient
import org.publicvalue.multiplatform.oidc.appsupport.AndroidCodeAuthFlowFactory
import org.publicvalue.multiplatform.oidc.appsupport.HandleRedirectActivity
import org.publicvalue.multiplatform.oidc.flows.CodeAuthFlow
import org.publicvalue.multiplatform.oidc.flows.CodeAuthFlowFactory
import org.publicvalue.multiplatform.oidc.flows.EndSessionFlow
import org.publicvalue.multiplatform.oidc.tokenstore.AndroidSettingsTokenStore
import timber.log.Timber
import java.io.File
import java.util.UUID

/**
 * Owns the app-scoped Quran sync graph and the Android OAuth activity registration.
 *
 * The graph is application-context safe and is created eagerly so local sync-backed data is
 * available in configured, unconfigured, logged-in, and logged-out states. Android activity
 * registration is only required before launching an interactive login flow.
 */
@OptIn(org.publicvalue.multiplatform.oidc.ExperimentalOpenIdConnect::class)
@SingleIn(AppScope::class)
@Inject
class QuranSyncManager(
  @param:ApplicationContext private val context: Context,
  settings: Settings,
  private val readingBookmarkSlotStore: ReadingBookmarkSlotStore,
  // the bookmarks come from here, so it can only be asked for later
  private val readingBookmarksInUse: Provider<ReadingBookmarksInUse>
) {
  private val config = QuranSyncConfig(context)
  private val authActionScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
  private val authActionMutex = Mutex()
  private var codeAuthFlowFactory: AndroidCodeAuthFlowFactory? = null
  private var registeredAuthActivityId: Int? = null
  private var nextAuthActivityId = 0
  private var activeAuthActions = 0
  // The pending-logout marker is only recovery state for a later process. Same-process OIDC
  // redirect Activities are expected during a normal logout and must not consume the marker.
  private val logoutRecoveryProcessId = UUID.randomUUID().toString()
  internal val syncPreferences = context.getSharedPreferences(
    SYNC_PREFERENCES_NAME,
    Context.MODE_PRIVATE
  )
  private val tokenStore = AndroidSettingsTokenStore(context)
  private val safeLog = SyncLogStore(
    directory = File(context.noBackupFilesDir, "sync-logs"),
    fileSizeBytes = 512 * 1024,
    fileCount = 5
  )
  internal val diagnostics = SyncDiagnostics(
    environment = config.appEnvironment.name,
    safeLog = safeLog,
    privateLog = SyncLogStore.privateRecording(File(context.noBackupFilesDir, "sync-detail")),
    history = { quranDataService.syncHistory.first() },
    status = { quranDataService.syncStatus.value },
    initialRecording = settings.syncRecording,
    saveRecording = { settings.syncRecording = it }
  )
  private val graph: AppGraph = createGraph()

  private val syncNowInProgressState = MutableStateFlow(false)
  private var pendingLogin: Deferred<Unit>? = null
  private val hasPendingLoginState = MutableStateFlow(false)

  internal val quranDataService get() = graph.quranDataService

  val syncNowInProgress: StateFlow<Boolean> = syncNowInProgressState.asStateFlow()

  val isConfigured: Boolean
    get() = graph.authService.isAuthenticationConfigured

  val authState: StateFlow<AuthState>
    get() = graph.authService.authState

  val readingSessionWrites = ReadingSessionWrites(authState.trackAccountChanges(authActionScope))

  internal val signedInSession = authState.trackSignedInSession(
    authActionScope,
    syncPreferences.getInt(KEY_AUTH_SESSION, 0),
    onSession = diagnostics::onSession
  ) { session -> syncPreferences.edit { putInt(KEY_AUTH_SESSION, session) } }

  internal val hasSignedInBefore: Boolean
    get() = syncPreferences.getInt(KEY_AUTH_SESSION, 0) > 0

  internal val profileUrl: String
    get() = if (config.appEnvironment == AppEnvironment.PRELIVE) PRELIVE_PROFILE_URL else PROFILE_URL

  /**
   * Emits whether UI can offer a manual sync action.
   *
   * The value is `true` only when this build has usable sync configuration and the current auth
   * session is signed in. Callers outside the sync feature can use this without depending on
   * mobile-sync's auth model classes.
   */
  val canTriggerSyncFlow: Flow<Boolean>
    get() = authState
      .map { authState -> isConfigured && authState is AuthState.Success }
      .distinctUntilChanged()

  /**
   * Returns whether a manual sync trigger is currently valid.
   *
   * This is a snapshot of [canTriggerSyncFlow] for event handlers that need to re-check state at
   * the time of a user action.
   */
  val canTriggerSync: Boolean
    get() = isConfigured && authState.value is AuthState.Success

  /**
   * Whether the user is signed in, or null while that's unsettled: the stored session is still being
   * read, or a login is in progress or queued. Callers outside the sync feature can use this without
   * depending on mobile-sync's auth model classes.
   */
  val isSignedInFlow: Flow<Boolean?>
    get() = combine(authState, hasPendingLoginState) { auth, pendingLogin ->
      signedInState(auth, configured = isConfigured, hasPendingLogin = pendingLogin)
    }.distinctUntilChanged()

  /** [isSignedInFlow] once the stored session is read; still null while a login is in progress. */
  suspend fun isSignedIn(): Boolean? {
    val auth = authState.first { it != AuthState.Restoring }
    return signedInState(auth, configured = isConfigured, hasPendingLogin = hasPendingLoginState.value)
  }

  /** Whether a login from this process hasn't finished, including one queued behind a logout. */
  internal val hasPendingLogin: StateFlow<Boolean> = hasPendingLoginState.asStateFlow()

  /** Waits for the last login from this process, rethrowing its failure; returns at once if there was none. */
  internal suspend fun awaitPendingLogin() {
    pendingLogin?.await()
  }

  /**
   * Cancels a login that hasn't finished, which mobile-sync ends as signed out, unless a newer screen
   * registered after [registration] and may be waiting on it.
   */
  internal fun cancelPendingLogin(registration: AuthActivityRegistration?) {
    if (registration != null && registration.id == registeredAuthActivityId) pendingLogin?.cancel()
  }

  /**
   * Registers the activity-backed OIDC flow factory required for Android login and pending redirect handling.
   *
   * Graph construction is independent from Activity registration; Android only needs the activity-backed
   * factory before an interactive browser login can be launched. OIDC's internal redirect bridge is ignored
   * because it cannot own future browser flow launches.
   *
   * @param activity activity that owns browser/web auth result launchers for the current foreground lifecycle.
   * @return registration token that must be passed to [unregisterAuthActivity] from the same activity instance.
   */
  fun registerAuthActivity(activity: ComponentActivity): AuthActivityRegistration? {
    if (!isConfigured) return null
    if (activity is HandleRedirectActivity) return null

    val codeAuthFlowFactory = codeAuthFlowFactory ?: AndroidCodeAuthFlowFactory(useWebView = false)
      .also { codeAuthFlowFactory = it }
    val registration = AuthActivityRegistration(++nextAuthActivityId)
    registeredAuthActivityId = registration.id
    codeAuthFlowFactory.registerActivity(activity)
    AuthFlowFactoryProvider.initialize(codeAuthFlowFactory)
    return registration
  }

  /**
   * Releases the activity-backed OIDC factory when the matching foreground sync Activity is destroyed.
   *
   * During an active browser auth action the factory is kept until the action completes so the
   * shared result flow can survive Activity recreation.
   */
  fun unregisterAuthActivity(registration: AuthActivityRegistration?) {
    if (registeredAuthActivityId != registration?.id) return

    registeredAuthActivityId = null
    clearAuthFlowFactoryIfIdle()
  }

  /**
   * Starts OAuth login with the app's preferred languages followed by the phone's fallback languages.
   * mobile-sync handles the initial sync after sign-in.
   *
   * mobile-sync's login always forces provider-side reauthentication (`prompt=login`), so signing in
   * after a logout never silently reuses a previous Quran.com browser session.
   *
   * The browser redirect continuation is owned by this app-scoped manager rather than the calling
   * UI coroutine, so Activity recreation while the browser is open does not strand the pending login.
   */
  suspend fun login() {
    // a second request joins the queued login, so the browser doesn't open twice
    val login = pendingLogin?.takeUnless { it.isCompleted } ?: startAuthAction {
      if (!isConfigured || codeAuthFlowFactory == null) return@startAuthAction
      // Before Android 13, reading saved app locales can access disk.
      val uiLocales = withContext(Dispatchers.IO) {
        signInUiLocales(
          appLanguageTags = LocaleManagerCompat.getApplicationLocales(context).toLanguageTags(),
          systemLanguageTags = LocaleManagerCompat.getSystemLocales(context).toLanguageTags()
        )
      }
      graph.authService.login(uiLocales = uiLocales)
    }.also { login ->
      pendingLogin = login
      hasPendingLoginState.value = true
      login.invokeOnCompletion { hasPendingLoginState.value = false }
      login.start()
    }
    login.await()
  }

  /**
   * Logs out of the shared sync account using mobile-sync's managed reset path.
   *
   * A persisted recovery marker lets a later process clear retained tokens if the current process
   * dies while the browser end-session flow is in progress.
   */
  suspend fun logout() {
    runAuthAction {
      if (!markLogoutPending()) {
        error("Unable to persist sync logout recovery marker")
      }

      try {
        readingSessionWrites.serialized { graph.quranDataService.logout() }
        readingBookmarksInUse().reset()
      } catch (e: Exception) {
        graph.authService.clearError()
        throw e
      } finally {
        clearLogoutPending()
      }
    }
  }

  /**
   * Signs out without waiting for completion, for UI entry points that can't suspend directly
   * (e.g. a Preference click listener).
   */
  fun signOut() {
    authActionScope.launch {
      runCatching { logout() }
    }
  }

  internal fun refreshProfile() {
    authActionScope.launch {
      try {
        quranDataService.refreshProfile()
      } catch (exception: CancellationException) {
        throw exception
      } catch (exception: Exception) {
        Timber.w("Unable to refresh profile after Manage account (%s)", exception.javaClass.simpleName)
      }
    }
  }

  /**
   * Requests a sync right away through the shared data service, for a user's explicit "sync now".
   *
   * The call schedules sync work and returns immediately; progress and completion are owned by the
   * underlying sync engine. A request while a sync runs runs right after it.
   */
  fun triggerSync() {
    graph.quranDataService.triggerSync(immediately = true)
  }

  fun syncNow() {
    if (syncNowInProgressState.compareAndSet(expect = false, update = true)) {
      authActionScope.launch {
        try {
          graph.quranDataService.syncNow()
        } catch (exception: CancellationException) {
          throw exception
        } catch (exception: Exception) {
          Timber.w("Sync now failed (%s)", exception.javaClass.simpleName)
        } finally {
          syncNowInProgressState.value = false
        }
      }
    }
  }

  fun startForegroundSync() {
    if (isConfigured) {
      ProcessLifecycleOwner.get().lifecycle.addObserver(
        ForegroundSync {
          diagnostics.checkExpiry()
          graph.quranDataService.syncOnForeground()
        }
      )
    }
  }

  private suspend fun runAuthAction(action: suspend () -> Unit) {
    startAuthAction(action).await()
  }

  // Browser auth flows can outlive the settings Activity that started them. Run the shared
  // operation in the app-scoped manager so Activity recreation does not cancel redirect handling.
  private fun startAuthAction(action: suspend () -> Unit): Deferred<Unit> =
    authActionScope.async(start = CoroutineStart.LAZY) {
      authActionMutex.withLock {
        activeAuthActions++
        try {
          action()
        } finally {
          activeAuthActions--
          clearAuthFlowFactoryIfIdle()
        }
      }
    }

  private fun clearAuthFlowFactoryIfIdle() {
    if (registeredAuthActivityId != null || activeAuthActions > 0) return
    if (codeAuthFlowFactory == null) return

    codeAuthFlowFactory = null
    AuthFlowFactoryProvider.initialize(InactiveAuthFlowFactory)
  }

  private fun createGraph(): AppGraph {
    clearInterruptedLogoutIfNeeded()

    return if (config.isConfigured) {
      SharedDependencyGraph.init(
        driverFactory = DriverFactory(context),
        storage = createMobileSyncStorage(context),
        environment = config.appEnvironment.synchronizationEnvironment(),
        authConfig = AuthConfig(
          environment = config.appEnvironment.authEnvironment,
          clientId = config.clientId,
          clientSecret = null,
          redirectUri = config.redirectUri,
          postLogoutRedirectUri = config.redirectUri
        )
      )
    } else {
      SharedDependencyGraph.init(
        driverFactory = DriverFactory(context),
        storage = createMobileSyncStorage(context),
        appEnvironment = config.appEnvironment,
        clientId = config.clientId,
        clientSecret = null
      )
    }
  }

  private fun markLogoutPending(): Boolean {
    return syncPreferences.edit()
      .putString(KEY_LOGOUT_PENDING_PROCESS_ID, logoutRecoveryProcessId)
      .commit()
  }

  private fun clearLogoutPending() {
    syncPreferences.edit().remove(KEY_LOGOUT_PENDING_PROCESS_ID).commit()
  }

  private fun clearInterruptedLogoutIfNeeded() {
    val pendingProcessId = syncPreferences.getString(KEY_LOGOUT_PENDING_PROCESS_ID, null) ?: return
    if (pendingProcessId == logoutRecoveryProcessId) return

    diagnostics.clear()
    runBlocking(Dispatchers.IO) {
      safeLog.clear()
      tokenStore.removeTokens()
    }
    readingBookmarkSlotStore.save(emptyMap())
    clearLogoutPending()
  }

  private companion object {
    const val SYNC_PREFERENCES_NAME = "quran_sync"
    const val KEY_AUTH_SESSION = "auth_session_generation"
    const val KEY_LOGOUT_PENDING_PROCESS_ID = "logout_pending_process_id"
    const val PROFILE_URL = "https://quran.com/profile"
    const val PRELIVE_PROFILE_URL = "https://prelive.quran.com/profile"
  }

  class AuthActivityRegistration internal constructor(
    internal val id: Int
  )
}

internal fun signInUiLocales(appLanguageTags: String, systemLanguageTags: String): List<String> =
  (appLanguageTags.split(',') + systemLanguageTags.split(',')).filter(String::isNotEmpty).distinct()

private object InactiveAuthFlowFactory : CodeAuthFlowFactory {
  override fun createAuthFlow(client: OpenIdConnectClient): CodeAuthFlow {
    error("Quran sync auth is not registered with a foreground Activity.")
  }

  override fun createEndSessionFlow(client: OpenIdConnectClient): EndSessionFlow {
    return InactiveEndSessionFlow
  }
}

private object InactiveEndSessionFlow : EndSessionFlow {
  override suspend fun startLogout(
    idToken: String?,
    configureEndSessionUrl: (URLBuilder.() -> Unit)?
  ) = Unit

  override suspend fun canContinueLogout(): Boolean = false

  override suspend fun continueLogout() = Unit
}
