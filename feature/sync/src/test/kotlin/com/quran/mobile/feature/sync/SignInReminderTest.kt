package com.quran.mobile.feature.sync

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class SignInReminderTest {
  private val now = Instant.parse("2026-12-15T12:00:00Z")

  @Test fun `the reminder shows twice at most, a week apart`() {
    assertEquals(true, canShowSignInReminder(timesShown = 0, lastShown = Instant.fromEpochMilliseconds(0), now))
    assertEquals(false, canShowSignInReminder(timesShown = 1, lastShown = now - 7.days + 1.seconds, now))
    assertEquals(true, canShowSignInReminder(timesShown = 1, lastShown = now - 7.days, now))
    assertEquals(false, canShowSignInReminder(timesShown = 2, lastShown = now - 365.days, now))
  }
}
