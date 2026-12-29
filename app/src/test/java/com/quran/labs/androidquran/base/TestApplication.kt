package com.quran.labs.androidquran.base

import android.os.Looper
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.di.component.application.ApplicationComponent
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.shared.auth.model.AuthState
import com.quran.shared.persistence.DriverFactory
import com.quran.shared.pipeline.di.SharedDependencyGraph
import com.quran.shared.pipeline.storage.createMobileSyncStorage
import dev.zacsweers.metro.createGraphFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowPausedLooper
import kotlin.time.Duration.Companion.seconds

class TestApplication : QuranApplication() {

  override fun onCreate() {
    super.onCreate()
    if (!syncStarted) {
      syncStarted = true
      finishStartingSync()
    }
  }

  // Tests in a process share one sync graph, and Robolectric drops unfinished main looper work
  // between tests. A half started graph would leave later tests waiting forever.
  private fun finishStartingSync() {
    // the graph the app already made
    val graph = SharedDependencyGraph.init(DriverFactory(this), createMobileSyncStorage(this), clientId = "")
    val startup = CoroutineScope(Dispatchers.Default).async {
      withTimeout(30.seconds) {
        graph.authService.authState.first { it != AuthState.Restoring }
        // while signed out, only waits for the data service
        graph.authService.refreshAuthentication()
      }
    }
    val mainLooper = shadowOf(Looper.getMainLooper()) as ShadowPausedLooper
    while (!startup.isCompleted) {
      mainLooper.poll(10)
      mainLooper.idle()
    }
    startup.getCompleted()
  }

  override fun initializeInjector(): ApplicationComponent {
    // an earlier test may have left its settings behind
    QuranSettings.setInstance(null)
    return createGraphFactory<ApplicationComponent.Factory>()
      .generate(this)
  }

  override fun setupTimber() {
  }

  override fun initializeWorkManager() {
  }

  private companion object {
    var syncStarted = false
  }
}
