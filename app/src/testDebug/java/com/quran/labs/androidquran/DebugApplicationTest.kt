package com.quran.labs.androidquran

import android.app.Application
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.util.RecordingLogTree
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import timber.log.Timber

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class DebugApplicationTest {
  @After fun tearDown() = Timber.uprootAll()

  @Test fun `debug logs are also available for sharing`() {
    DebugApplication().setupTimber()
    Timber.d("debug message")

    assertThat(Timber.forest().any { it is Timber.DebugTree }).isTrue()
    val recording = Timber.forest().filterIsInstance<RecordingLogTree>().single()
    assertThat(recording.getLogs()).contains("debug message")
  }
}
