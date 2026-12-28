package com.quran.labs.androidquran.ui.helpers

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.displayTime
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class DisplayTimeTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val timeZone = TimeZone.getDefault()

  @Before
  fun setUp() = TimeZone.setDefault(TimeZone.getTimeZone("UTC"))

  @After
  fun tearDown() = TimeZone.setDefault(timeZone)

  @Test
  fun `relative times never say 0 minutes ago`() {
    val now = Clock.System.now()
    assertThat(displayTime(context, now - 5.minutes, isExact = false)).isEqualTo("5 minutes ago")
    assertThat(displayTime(context, now, isExact = false)).isEqualTo("1 minute ago")
  }

  @Test
  fun `exact times have a weekday, follow the clock setting and name only other years`() {
    Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    SystemClock.setCurrentTimeMillis(Instant.parse("2026-12-29T09:00:00Z").toEpochMilliseconds())
    assertThat(exactTime("2026-12-24T14:05:00Z")).isEqualTo("Thu, Dec 24, 14:05")
    assertThat(exactTime("2025-12-24T14:05:00Z")).isEqualTo("Wed, Dec 24, 2025, 14:05")

    Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
    assertThat(exactTime("2026-12-24T14:05:00Z")).matches("Thu, Dec 24, 2:05\\p{Zs}PM")
  }

  private fun exactTime(at: String) = displayTime(context, Instant.parse(at), isExact = true)
}
