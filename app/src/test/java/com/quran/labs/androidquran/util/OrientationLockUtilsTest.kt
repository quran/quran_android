package com.quran.labs.androidquran.util

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrientationLockUtilsTest {
  @Test
  fun `returns unspecified when orientation lock is disabled`() {
    assertEquals(
      ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
      OrientationLockUtils.getRequestedOrientation(
        isLockEnabled = false,
        isLandscape = true,
        isSupported = true
      )
    )
  }

  @Test
  fun `returns unspecified when orientation lock is unsupported`() {
    assertEquals(
      ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
      OrientationLockUtils.getRequestedOrientation(
        isLockEnabled = true,
        isLandscape = false,
        isSupported = false
      )
    )
  }

  @Test
  fun `requests portrait when portrait lock is enabled`() {
    assertEquals(
      ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
      OrientationLockUtils.getRequestedOrientation(
        isLockEnabled = true,
        isLandscape = false,
        isSupported = true
      )
    )
  }

  @Test
  fun `requests landscape when landscape lock is enabled`() {
    assertEquals(
      ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
      OrientationLockUtils.getRequestedOrientation(
        isLockEnabled = true,
        isLandscape = true,
        isSupported = true
      )
    )
  }

  @Test
  fun `supports orientation lock on compact screens on Android 16 and above`() {
    assertTrue(
      OrientationLockUtils.isOrientationLockSupported(
        smallestScreenWidthDp = 599,
        sdkInt = 36
      )
    )
  }

  @Test
  fun `disables orientation lock on large screens on Android 16 and above`() {
    assertFalse(
      OrientationLockUtils.isOrientationLockSupported(
        smallestScreenWidthDp = 600,
        sdkInt = 36
      )
    )
  }

  @Test
  fun `supports orientation lock on large screens below Android 16`() {
    assertTrue(
      OrientationLockUtils.isOrientationLockSupported(
        smallestScreenWidthDp = 600,
        sdkInt = 35
      )
    )
  }

  @Test
  fun `detects pending orientation change only when locked orientation mismatches current`() {
    assertTrue(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        currentOrientation = Configuration.ORIENTATION_LANDSCAPE
      )
    )
    assertTrue(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
        currentOrientation = Configuration.ORIENTATION_PORTRAIT
      )
    )
    assertFalse(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        currentOrientation = Configuration.ORIENTATION_PORTRAIT
      )
    )
    assertFalse(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
        currentOrientation = Configuration.ORIENTATION_LANDSCAPE
      )
    )
    assertFalse(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED,
        currentOrientation = Configuration.ORIENTATION_LANDSCAPE
      )
    )
    assertFalse(
      OrientationLockUtils.isOrientationChangePending(
        targetOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
        currentOrientation = Configuration.ORIENTATION_UNDEFINED
      )
    )
  }
}
