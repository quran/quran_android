package com.quran.labs.androidquran.util

import android.content.Context
import android.content.SharedPreferences
import android.preference.PreferenceManager
import androidx.fragment.app.FragmentActivity
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.AppThemeStyle
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.di.module.application.PageProviderCache
import com.quran.labs.androidquran.pages.common.madani.MadaniPageProvider
import com.quran.mobile.feature.pagetheme.PageThemeConstants
import dev.zacsweers.metro.Provider
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [33])
class StartupAndSettingsPerfTest {

  private lateinit var context: Context
  private lateinit var prefs: SharedPreferences
  private lateinit var perInstallPrefs: SharedPreferences

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    prefs = PreferenceManager.getDefaultSharedPreferences(context)
    perInstallPrefs = context.getSharedPreferences(
      "com.quran.labs.androidquran.per_installation",
      Context.MODE_PRIVATE
    )
    prefs.edit().clear().commit()
    perInstallPrefs.edit().clear().commit()
    QuranSettings.setInstance(null)
  }

  @After
  fun tearDown() {
    prefs.edit().clear().commit()
    perInstallPrefs.edit().clear().commit()
    QuranSettings.setInstance(null)
    AppThemeStyle.select(AppThemeStyle.DEFAULT)
    AppThemeStyle.setOledDarkMode(false)
  }

  @Test
  fun `PageProviderCache lazily constructs only requested pageType and refreshes on pageType switch`() {
    var madaniBuilds = 0
    var unusedBuilds = 0
    var altBuilds = 0
    val cache = PageProviderCache(
      mapOf(
        "madani" to Provider<PageProvider> {
          madaniBuilds++
          MadaniPageProvider()
        },
        "unused_mushaf" to Provider<PageProvider> {
          unusedBuilds++
          MadaniPageProvider()
        },
        "alt" to Provider<PageProvider> {
          altBuilds++
          MadaniPageProvider()
        }
      )
    )

    val first = cache.getProvider("madani")
    val second = cache.getProvider("madani")
    val ds1 = cache.getDataSource("madani")
    val ds2 = cache.getDataSource("madani")

    assertThat(madaniBuilds).isEqualTo(1)
    assertThat(unusedBuilds).isEqualTo(0)
    assertThat(altBuilds).isEqualTo(0)
    assertThat(second).isSameInstanceAs(first)
    assertThat(ds2).isSameInstanceAs(ds1)

    val switched = cache.getProvider("alt")
    assertThat(altBuilds).isEqualTo(1)
    assertThat(unusedBuilds).isEqualTo(0)
    assertThat(switched).isNotSameInstanceAs(first)
  }

  @Test
  fun `QuranSettings hot caches stay coherent across setters, direct SharedPreferences edits, and clear`() {
    val settings = QuranSettings.getInstance(context)

    // Initial reads populate caches
    assertThat(settings.pageType).isNull()
    assertThat(settings.isOledDarkMode).isFalse()
    assertThat(settings.appThemeStyle).isEqualTo("default")
    assertThat(settings.shouldDisplayMarkerPopup()).isTrue()
    assertThat(settings.shouldOverlayPageInfo()).isTrue()
    assertThat(settings.shouldHighlightBookmarks()).isTrue()

    // Setter writes immediately update caches
    settings.pageType = "madani_1441_lines"
    settings.isOledDarkMode = true
    settings.appThemeStyle = AppThemeStyle.GREEN.storageKey
    settings.pageAppearance = PageThemeConstants.PAGE_APPEARANCE_DARK
    settings.pageTheme = PageThemeConstants.PAGE_THEME_SEPIA
    assertThat(settings.pageType).isEqualTo("madani_1441_lines")
    assertThat(settings.isOledDarkMode).isTrue()
    assertThat(settings.appThemeStyle).isEqualTo(AppThemeStyle.GREEN.storageKey)
    assertThat(settings.isNightMode).isTrue()
    assertThat(settings.pageTheme).isEqualTo(PageThemeConstants.PAGE_THEME_SEPIA)

    // Direct SharedPreferences edits invalidate caches coherently
    prefs.edit()
      .putString(Constants.PREF_PAGE_TYPE, "madani")
      .putBoolean(Constants.PREF_OLED_DARK_MODE, false)
      .putString(Constants.PREF_APP_THEME, Constants.THEME_LIGHT)
      .putString(Constants.PREF_PAGE_APPEARANCE, PageThemeConstants.PAGE_APPEARANCE_AUTOMATIC)
      .putBoolean(Constants.PREF_DISPLAY_MARKER_POPUP, false)
      .commit()

    assertThat(settings.pageType).isEqualTo("madani")
    assertThat(settings.isOledDarkMode).isFalse()
    assertThat(settings.currentTheme()).isEqualTo(Constants.THEME_LIGHT)
    assertThat(settings.isNightMode).isFalse()
    assertThat(settings.shouldDisplayMarkerPopup()).isFalse()

    // Clearing SharedPreferences invalidates all hot caches
    prefs.edit().clear().commit()
    assertThat(settings.pageType).isNull()
    assertThat(settings.appThemeStyle).isEqualTo("default")
    assertThat(settings.shouldDisplayMarkerPopup()).isTrue()

    // Custom location fast path does not drop fallback when unset and honors custom path when set
    val defaultLoc = settings.defaultLocation
    assertThat(settings.appCustomLocation).isEqualTo(defaultLoc)
    settings.appCustomLocation = "/tmp/custom_quran"
    assertThat(settings.appCustomLocation).isEqualTo("/tmp/custom_quran")
  }

  @Test
  fun `QuranSettings reader and hub hot caches stay coherent across setters, direct prefs edits, and clear`() {
    val settings = QuranSettings.getInstance(context)

    // Initial reads populate all 7 caches
    assertThat(settings.nightModeTextBrightness).isEqualTo(Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS)
    assertThat(settings.nightModeBackgroundBrightness).isEqualTo(Constants.DEFAULT_NIGHT_MODE_BACKGROUND_BRIGHTNESS)
    assertThat(settings.useOldBackground()).isFalse()
    assertThat(settings.isQuranSplitWithTranslation).isFalse()
    assertThat(settings.isLockOrientation).isFalse()
    assertThat(settings.isLandscapeOrientation).isFalse()
    val defaultSuraTranslated = settings.isShowSuraTranslatedName

    // Setter writes immediately update caches (including min brightness clamp)
    settings.nightModeTextBrightness = 10
    assertThat(settings.nightModeTextBrightness).isEqualTo(PageThemeConstants.MIN_NIGHT_MODE_TEXT_BRIGHTNESS)
    settings.nightModeTextBrightness = 210
    settings.nightModeBackgroundBrightness = 42
    settings.setUseOldBackground(true)
    assertThat(settings.nightModeTextBrightness).isEqualTo(210)
    assertThat(settings.nightModeBackgroundBrightness).isEqualTo(42)
    assertThat(settings.useOldBackground()).isTrue()

    // Direct SharedPreferences edits invalidate caches coherently
    prefs.edit()
      .putInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS, 180)
      .putInt(Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS, 15)
      .putBoolean(Constants.PREF_USE_OLD_BACKGROUND, false)
      .putBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, true)
      .putBoolean(Constants.PREF_LOCK_ORIENTATION, true)
      .putBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, true)
      .putBoolean(Constants.PREF_SURA_TRANSLATED_NAME, !defaultSuraTranslated)
      .commit()

    assertThat(settings.nightModeTextBrightness).isEqualTo(180)
    assertThat(settings.nightModeBackgroundBrightness).isEqualTo(15)
    assertThat(settings.useOldBackground()).isFalse()
    assertThat(settings.isQuranSplitWithTranslation).isTrue()
    assertThat(settings.isLockOrientation).isTrue()
    assertThat(settings.isLandscapeOrientation).isTrue()
    assertThat(settings.isShowSuraTranslatedName).isEqualTo(!defaultSuraTranslated)

    // Clear invalidates all 7 caches back to defaults
    prefs.edit().clear().commit()
    assertThat(settings.nightModeTextBrightness).isEqualTo(Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS)
    assertThat(settings.nightModeBackgroundBrightness).isEqualTo(Constants.DEFAULT_NIGHT_MODE_BACKGROUND_BRIGHTNESS)
    assertThat(settings.useOldBackground()).isFalse()
    assertThat(settings.isQuranSplitWithTranslation).isFalse()
    assertThat(settings.isLockOrientation).isFalse()
    assertThat(settings.isLandscapeOrientation).isFalse()
    assertThat(settings.isShowSuraTranslatedName).isEqualTo(defaultSuraTranslated)
  }

  @Test
  fun `ThemeUtil applyActivityTheme skips window background when requested and preserves style and OLED state`() {
    val settings = QuranSettings.getInstance(context)
    settings.appThemeStyle = AppThemeStyle.BLUE.storageKey
    settings.isOledDarkMode = true
    prefs.edit().putString(Constants.PREF_APP_THEME, Constants.THEME_DARK).commit()

    Robolectric.buildActivity(FragmentActivity::class.java).use { controller ->
      val activity = controller.create().get()
      activity.setTheme(R.style.QuranToolBarDayNight)
      activity.window.setBackgroundDrawable(null)

      val applied = ThemeUtil.applyActivityTheme(activity, setWindowBackground = false)
      assertThat(applied).isEqualTo(AppThemeStyle.BLUE)
      assertThat(AppThemeStyle.current).isEqualTo(AppThemeStyle.BLUE)
      assertThat(AppThemeStyle.isOledDarkMode).isTrue()
      assertThat(activity.window.decorView.background).isNull()

      // Calling with default setWindowBackground=true sets surface background
      ThemeUtil.applyActivityTheme(activity)
      assertThat(activity.window.decorView.background).isNotNull()
    }
  }
}
