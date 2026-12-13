package com.quran.labs.androidquran.ui.whatsnew

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.addCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.IntentCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.mobile.feature.sync.QuranSyncActivity
import com.quran.mobile.feature.sync.QuranSyncManager
import com.quran.mobile.feature.sync.QuranWelcomeScreen
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Full-screen announcements, newest last; each id is stored once seen. */
enum class Announcement(val id: Int) {
  IconReveal(2),
  QuranIdWelcome(3)
}

class AnnouncementActivity : AppCompatActivity() {
  @Inject
  lateinit var syncManager: QuranSyncManager

  private lateinit var quranSettings: QuranSettings
  private lateinit var destination: Intent
  private lateinit var announcement: Announcement
  private var signInEnabled by mutableStateOf(true)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    (application as QuranApplication).applicationComponent.inject(this)
    quranSettings = QuranSettings.getInstance(this)
    destination = IntentCompat.getParcelableExtra(intent, EXTRA_DESTINATION, Intent::class.java)
      ?: Intent(this, QuranActivity::class.java).apply {
        putExtra(QuranActivity.EXTRA_SHOW_TRANSLATION_UPGRADE, quranSettings.haveUpdatedTranslations())
      }
    announcement = intent.getStringExtra(EXTRA_ANNOUNCEMENT)
      ?.let { name -> Announcement.entries.firstOrNull { it.name == name } }
      ?: Announcement.IconReveal

    if (!quranSettings.shouldShowAnnouncement(announcement.id)) {
      // a restored copy was superseded, and a reader is already open above or beside it
      if (savedInstanceState != null) finish() else launchDestination()
      return
    }

    when (announcement) {
      Announcement.IconReveal -> {
        enableEdgeToEdge()
        setContentView(ComposeView(this).apply {
          setContent {
            QuranTheme {
              IconRevealScreen(
                onContinue = ::dismissAnnouncement,
                onNightChange = { isNight ->
                  if (isNight) {
                    val night = SystemBarStyle.dark(Color.TRANSPARENT)
                    enableEdgeToEdge(statusBarStyle = night, navigationBarStyle = night)
                  } else {
                    enableEdgeToEdge()
                  }
                }
              )
            }
          }
        })
      }
      Announcement.QuranIdWelcome -> {
        val night = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = night, navigationBarStyle = night)
        setContentView(ComposeView(this).apply {
          setContent {
            QuranWelcomeScreen(
              onSignIn = ::signIn,
              onNotNow = ::dismissAnnouncement,
              signInEnabled = signInEnabled
            )
          }
        })
        // a sign-in elsewhere, such as from the reader while this waited behind it, ends the welcome
        lifecycleScope.launch {
          repeatOnLifecycle(Lifecycle.State.STARTED) {
            syncManager.isSignedInFlow.collect { signedIn ->
              if (signedIn == true) dismissAnnouncement() else signInEnabled = signedIn == false
            }
          }
        }
      }
    }
    onBackPressedDispatcher.addCallback(this) { dismissAnnouncement() }
  }

  override fun onStart() {
    super.onStart()
    // a copy from a later launch, or a newer announcement, may have been dismissed meanwhile
    if (!isFinishing && !quranSettings.shouldShowAnnouncement(announcement.id)) finish()
  }

  private fun dismissAnnouncement() {
    if (!isFinishing) {
      quranSettings.markAnnouncementSeen(announcement.id)
      launchDestination()
    }
  }

  /** Opens the reader with the Quran ID sign-in on top, which returns to it either way. */
  private fun signIn() {
    if (!isFinishing && signInEnabled) {
      quranSettings.markAnnouncementSeen(announcement.id)
      startActivities(arrayOf(destination, QuranSyncActivity.signInIntent(this)))
      finish()
    }
  }

  private fun launchDestination() {
    startActivity(destination)
    finish()
  }

  companion object {
    private const val EXTRA_DESTINATION = "announcementDestination"
    private const val EXTRA_ANNOUNCEMENT = "announcement"
    private val SignInRestoreTimeout = 2.seconds

    @Suppress("KotlinConstantConditions")
    private val showsIconReveal = BuildConfig.FLAVOR == "madani"

    /** Fresh installs skip what changed for upgraders, but still get the Quran ID welcome. */
    fun skipForFreshInstall(quranSettings: QuranSettings) {
      quranSettings.markAnnouncementSeen(Announcement.IconReveal.id)
    }

    /** The announcement to show now; signed-in users skip the Quran ID welcome for good. */
    suspend fun next(quranSettings: QuranSettings, syncManager: QuranSyncManager): Announcement? {
      return next(
        quranSettings,
        showsIconReveal = showsIconReveal,
        isSignedIn = {
          if (syncManager.isConfigured) {
            withTimeoutOrNull(SignInRestoreTimeout) { syncManager.isSignedIn() }
          } else {
            null
          }
        }
      )
    }

    /**
     * [isSignedIn] is null when the welcome can't be shown this launch: sync isn't set up, the stored
     * session wasn't read in time, or a sign-in is already underway.
     */
    internal suspend fun next(
      quranSettings: QuranSettings,
      showsIconReveal: Boolean,
      isSignedIn: suspend () -> Boolean?
    ): Announcement? {
      if (quranSettings.shouldShowAnnouncement(Announcement.QuranIdWelcome.id)) {
        when (isSignedIn()) {
          false -> return Announcement.QuranIdWelcome
          true -> {
            quranSettings.markAnnouncementSeen(Announcement.QuranIdWelcome.id)
            return null
          }
          null -> {}
        }
      }
      return Announcement.IconReveal.takeIf {
        showsIconReveal && quranSettings.shouldShowAnnouncement(it.id)
      }
    }

    /**
     * What a launch opens once it's in front: [destination], or [announcement] over it. Null when another
     * launch showed [announcement] while this one waited, leaving nothing for this one to open.
     */
    fun launchIntent(
      context: Context,
      quranSettings: QuranSettings,
      destination: Intent,
      announcement: Announcement?
    ): Intent? = when {
      announcement == null -> destination
      quranSettings.shouldShowAnnouncement(announcement.id) -> createIntent(context, destination, announcement)
      else -> null
    }

    fun createIntent(context: Context, destination: Intent, announcement: Announcement): Intent {
      return Intent(context, AnnouncementActivity::class.java)
        .putExtra(EXTRA_DESTINATION, destination)
        .putExtra(EXTRA_ANNOUNCEMENT, announcement.name)
    }
  }
}
