package com.quran.labs.androidquran.ui

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import androidx.preference.PreferenceManager
import androidx.viewpager.widget.ViewPager
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.startSuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.util.QuranSettings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class PagerActivityOrientationLockTest {
  private lateinit var appContext: Context

  @Before
  fun setup() {
    appContext = RuntimeEnvironment.getApplication()
    QuranSettings.setInstance(null)
    PreferenceManager.getDefaultSharedPreferences(appContext).edit().clear().commit()
  }

  @After
  fun teardown() {
    PreferenceManager.getDefaultSharedPreferences(appContext).edit().clear().commit()
    QuranSettings.setInstance(null)
  }

  @Test
  fun updatesRequestedOrientationImmediatelyWhenPreferencesChange() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    prefs.edit()
      .putBoolean(Constants.PREF_LOCK_ORIENTATION, true)
      .putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, true)
      .commit()

    val intent = Intent(appContext, PagerActivity::class.java).apply {
      putExtra("page", 1)
    }
    val controller = Robolectric.buildActivity(PagerActivity::class.java, intent).setup()
    try {
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, controller.get().requestedOrientation)

      prefs.edit().putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false).commit()
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)

      prefs.edit().putBoolean(Constants.PREF_LOCK_ORIENTATION, false).commit()
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().requestedOrientation)
    } finally {
      controller.pause().stop().destroy()
    }
  }

  @Test
  fun reappliesRequestedOrientationOnResumeAfterPreferenceChangeWhilePaused() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    prefs.edit()
      .putBoolean(Constants.PREF_LOCK_ORIENTATION, true)
      .putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false)
      .commit()

    val intent = Intent(appContext, PagerActivity::class.java).apply {
      putExtra("page", 1)
    }
    val controller = Robolectric.buildActivity(PagerActivity::class.java, intent).setup()
    try {
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)

      controller.pause()
      prefs.edit().putBoolean(Constants.PREF_LOCK_ORIENTATION, false).commit()

      controller.resume()
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED, controller.get().requestedOrientation)
    } finally {
      controller.pause().stop().destroy()
    }
  }

  @Test
  @Config(qualifiers = "w800dp-h400dp-land-xhdpi")
  fun preservesEvenPageAndHighlightedAyahAcrossInitialOrientationLockRecreation() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    prefs.edit()
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, true)
      .putBoolean(Constants.PREF_LOCK_ORIENTATION, true)
      .putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false)
      .commit()

    val intent = Intent(appContext, PagerActivity::class.java).apply {
      putExtra("page", 2)
      putExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, 2)
      putExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, 5)
    }
    val controller = Robolectric.buildActivity(PagerActivity::class.java, intent).setup()
    try {
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)

      RuntimeEnvironment.setQualifiers("w400dp-h800dp-port-xhdpi")
      controller.recreate()

      val recreated = controller.get()
      val viewPager = recreated.findViewById<ViewPager>(R.id.quran_pager)
      assertEquals(2, recreated.quranInfo.getPageFromPosition(viewPager.currentItem, false))
      assertEquals(
        SuraAyah(2, 5),
        recreated.readingEventPresenter.currentAyahSelection().startSuraAyah()
      )
    } finally {
      controller.pause().stop().destroy()
    }
  }

  @Test
  @Config(qualifiers = "w400dp-h800dp-port-xhdpi")
  fun preservesSavedEvenPageWhenRecreatedInOppositeOrientationBeforeLockApplies() {
    val prefs = PreferenceManager.getDefaultSharedPreferences(appContext)
    prefs.edit()
      .putBoolean(Constants.PREF_DUAL_PAGE_ENABLED, true)
      .putBoolean(Constants.PREF_LOCK_ORIENTATION, false)
      .commit()

    val intent = Intent(appContext, PagerActivity::class.java).apply {
      putExtra("page", 2)
    }
    val controller = Robolectric.buildActivity(PagerActivity::class.java, intent).setup()
    try {
      prefs.edit()
        .putBoolean(Constants.PREF_LOCK_ORIENTATION, true)
        .putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false)
        .commit()

      // Simulate returning from Settings while physically in landscape so Android first
      // recreates the stopped portrait reader in landscape, then immediately recreates it
      // back in portrait to satisfy the portrait lock.
      RuntimeEnvironment.setQualifiers("w800dp-h400dp-land-xhdpi")
      controller.recreate()
      assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, controller.get().requestedOrientation)

      RuntimeEnvironment.setQualifiers("w400dp-h800dp-port-xhdpi")
      controller.recreate()

      val settled = controller.get()
      val viewPager = settled.findViewById<ViewPager>(R.id.quran_pager)
      assertEquals(2, settled.quranInfo.getPageFromPosition(viewPager.currentItem, false))
    } finally {
      controller.pause().stop().destroy()
    }
  }
}
