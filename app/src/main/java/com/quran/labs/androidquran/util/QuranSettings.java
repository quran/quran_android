package com.quran.labs.androidquran.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import com.quran.common.upgrade.PreferencesUpgrade;
import com.quran.labs.androidquran.BuildConfig;
import com.quran.labs.androidquran.R;
import com.quran.labs.androidquran.common.ui.core.AppThemeStyle;
import com.quran.labs.androidquran.data.Constants;
import com.quran.labs.androidquran.service.QuranDownloadService;
import com.quran.mobile.feature.pagetheme.PageTheme;
import com.quran.mobile.feature.pagetheme.PageThemeConstants;
import com.quran.mobile.feature.pagetheme.PageThemeSettings;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;


public class QuranSettings implements PageThemeSettings {
  private static final String PREFS_FILE = "com.quran.labs.androidquran.per_installation";
  private static final Object UNSET = new Object();
  private static final String DEFAULT_DOWNLOAD_AMOUNT_STR =
      Integer.toString(AudioUtils.LookAheadAmount.PAGE);

  private static QuranSettings instance;

  private final Context appContext;
  private final SharedPreferences prefs;
  private final SharedPreferences perInstallationPrefs;

  // Volatile hot-path caches invalidated synchronously via SharedPreferences change listener
  // and setters so repeated reads during startup, page flips, and drawing avoid HashMap locks.
  private volatile String cachedDefaultLocation;
  private volatile Object cachedPageType = UNSET;
  private volatile Object cachedAppTheme = UNSET;
  private volatile Object cachedAppThemeStyle = UNSET;
  private volatile Boolean cachedOledDarkMode;
  private volatile Object cachedPageAppearance = UNSET;
  private volatile Object cachedPageTheme = UNSET;
  private volatile Boolean cachedDisplayMarkerPopup;
  private volatile Boolean cachedOverlayPageInfo;
  private volatile Boolean cachedHighlightBookmarks;
  private volatile Integer cachedNightModeTextBrightness;
  private volatile Integer cachedNightModeBackgroundBrightness;
  private volatile Boolean cachedUseOldBackground;
  private volatile Boolean cachedSplitWithTranslation;
  private volatile Boolean cachedLockOrientation;
  private volatile Boolean cachedLandscapeOrientation;
  private volatile Boolean cachedShowSuraTranslatedName;

  // Strong reference required because Android SharedPreferences stores listeners weakly.
  private final SharedPreferences.OnSharedPreferenceChangeListener cacheInvalidationListener =
      (sharedPreferences, key) -> {
        if (key == null) {
          invalidateHotCaches();
        } else {
          switch (key) {
            case Constants.PREF_PAGE_TYPE:
              cachedPageType = UNSET;
              break;
            case Constants.PREF_APP_THEME:
              cachedAppTheme = UNSET;
              break;
            case Constants.PREF_APP_THEME_STYLE:
              cachedAppThemeStyle = UNSET;
              break;
            case Constants.PREF_OLED_DARK_MODE:
              cachedOledDarkMode = null;
              break;
            case Constants.PREF_PAGE_APPEARANCE:
            case Constants.PREF_NIGHT_MODE:
              cachedPageAppearance = UNSET;
              break;
            case Constants.PREF_PAGE_THEME:
              cachedPageTheme = UNSET;
              break;
            case Constants.PREF_DISPLAY_MARKER_POPUP:
              cachedDisplayMarkerPopup = null;
              break;
            case Constants.PREF_OVERLAY_PAGE_INFO:
              cachedOverlayPageInfo = null;
              break;
            case Constants.PREF_HIGHLIGHT_BOOKMARKS:
              cachedHighlightBookmarks = null;
              break;
            case Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS:
              cachedNightModeTextBrightness = null;
              break;
            case Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS:
              cachedNightModeBackgroundBrightness = null;
              break;
            case Constants.PREF_USE_OLD_BACKGROUND:
              cachedUseOldBackground = null;
              break;
            case Constants.PREF_SPLIT_PAGE_AND_TRANSLATION:
              cachedSplitWithTranslation = null;
              break;
            case Constants.PREF_LOCK_ORIENTATION:
              cachedLockOrientation = null;
              break;
            case Constants.PREF_LANDSCAPE_ORIENTATION:
              cachedLandscapeOrientation = null;
              break;
            case Constants.PREF_SURA_TRANSLATED_NAME:
              cachedShowSuraTranslatedName = null;
              break;
            default:
              break;
          }
        }
      };

  public static synchronized QuranSettings getInstance(@NonNull Context context) {
    if (instance == null) {
      instance = new QuranSettings(context.getApplicationContext());
    }
    return instance;
  }

  @VisibleForTesting
  public static void setInstance(QuranSettings settings) {
    instance = settings;
  }

  private QuranSettings(@NonNull Context appContext) {
    this.appContext = appContext;
    prefs = PreferenceManager.getDefaultSharedPreferences(appContext);
    perInstallationPrefs = appContext.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE);
    prefs.registerOnSharedPreferenceChangeListener(cacheInvalidationListener);
  }

  private void invalidateHotCaches() {
    cachedPageType = UNSET;
    cachedAppTheme = UNSET;
    cachedAppThemeStyle = UNSET;
    cachedOledDarkMode = null;
    cachedPageAppearance = UNSET;
    cachedPageTheme = UNSET;
    cachedDisplayMarkerPopup = null;
    cachedOverlayPageInfo = null;
    cachedHighlightBookmarks = null;
    cachedNightModeTextBrightness = null;
    cachedNightModeBackgroundBrightness = null;
    cachedUseOldBackground = null;
    cachedSplitWithTranslation = null;
    cachedLockOrientation = null;
    cachedLandscapeOrientation = null;
    cachedShowSuraTranslatedName = null;
  }

  public void registerPreferencesListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
    prefs.registerOnSharedPreferenceChangeListener(listener);
  }

  public void unregisterPreferencesListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener);
  }

  public boolean isLockOrientation() {
    Boolean cached = cachedLockOrientation;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_LOCK_ORIENTATION, false);
    cachedLockOrientation = value;
    return value;
  }

  public boolean isLandscapeOrientation() {
    Boolean cached = cachedLandscapeOrientation;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false);
    cachedLandscapeOrientation = value;
    return value;
  }

  public boolean navigateWithVolumeKeys() {
    return prefs.getBoolean(Constants.PREF_USE_VOLUME_KEY_NAV, false);
  }

  public boolean shouldStream() {
    return prefs.getBoolean(Constants.PREF_PREFER_STREAMING, false);
  }

  @Override
  public boolean isNightMode() {
    String appearance = getPageAppearance();
    if (PageThemeConstants.PAGE_APPEARANCE_AUTOMATIC.equals(appearance)) {
      String appTheme = currentTheme();
      if (Constants.THEME_LIGHT.equals(appTheme)) {
        return false;
      }
      if (Constants.THEME_DARK.equals(appTheme)) {
        return true;
      }
      boolean systemNight = (Resources.getSystem().getConfiguration().uiMode
          & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
          || (appContext.getResources().getConfiguration().uiMode
          & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
      return ThemeUtil.isDarkAppearance(appTheme, systemNight);
    }
    return PageThemeConstants.PAGE_APPEARANCE_DARK.equals(appearance);
  }

  @Override
  public boolean hasOldBackgroundOption() {
    return prefs.contains(Constants.PREF_USE_OLD_BACKGROUND);
  }

  @Override
  public boolean useOldBackground() {
    Boolean cached = cachedUseOldBackground;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_USE_OLD_BACKGROUND, false);
    cachedUseOldBackground = value;
    return value;
  }

  @Override
  public void setUseOldBackground(boolean useOldBackground) {
    cachedUseOldBackground = useOldBackground;
    prefs.edit().putBoolean(Constants.PREF_USE_OLD_BACKGROUND, useOldBackground).apply();
  }

  @Override
  public int getNightModeTextBrightness() {
    Integer cached = cachedNightModeTextBrightness;
    if (cached != null) {
      return cached;
    }
    int value = Math.max(PageThemeConstants.MIN_NIGHT_MODE_TEXT_BRIGHTNESS,
        prefs.getInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS,
            Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS));
    cachedNightModeTextBrightness = value;
    return value;
  }

  @Override
  public void setNightModeTextBrightness(int brightness) {
    cachedNightModeTextBrightness = Math.max(
        PageThemeConstants.MIN_NIGHT_MODE_TEXT_BRIGHTNESS, brightness);
    prefs.edit().putInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS, brightness).apply();
  }

  @Override
  public int getNightModeBackgroundBrightness() {
    Integer cached = cachedNightModeBackgroundBrightness;
    if (cached != null) {
      return cached;
    }
    int value = prefs.getInt(Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS,
        Constants.DEFAULT_NIGHT_MODE_BACKGROUND_BRIGHTNESS);
    cachedNightModeBackgroundBrightness = value;
    return value;
  }

  @Override
  public void setNightModeBackgroundBrightness(int brightness) {
    cachedNightModeBackgroundBrightness = brightness;
    prefs.edit().putInt(Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS, brightness).apply();
  }

  @Override
  public int getPageTextBrightness() {
    // avoid damaging the looks of the Quran page
    int brightness = (int) (50 * Math.log1p(getNightModeBackgroundBrightness()) +
        getNightModeTextBrightness());
    return Math.min(brightness, 255);
  }

  public boolean highlightBookmarks() {
    return shouldHighlightBookmarks();
  }

  public boolean shouldOverlayPageInfo() {
    Boolean cached = cachedOverlayPageInfo;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_OVERLAY_PAGE_INFO, true);
    cachedOverlayPageInfo = value;
    return value;
  }

  public void setShouldOverlayPageInfo(boolean shouldOverlay) {
    cachedOverlayPageInfo = shouldOverlay;
    prefs.edit().putBoolean(Constants.PREF_OVERLAY_PAGE_INFO, shouldOverlay).apply();
  }

  public boolean shouldDisplayMarkerPopup() {
    Boolean cached = cachedDisplayMarkerPopup;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_DISPLAY_MARKER_POPUP, true);
    cachedDisplayMarkerPopup = value;
    return value;
  }

  public boolean shouldHighlightBookmarks() {
    Boolean cached = cachedHighlightBookmarks;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_HIGHLIGHT_BOOKMARKS, true);
    cachedHighlightBookmarks = value;
    return value;
  }

  public boolean wantArabicInTranslationView() {
    return prefs.getBoolean(Constants.PREF_AYAH_BEFORE_TRANSLATION, true);
  }

  public boolean wantDyslexicFontInTranslationView() {
    return prefs.getBoolean(Constants.PREF_USE_DYSLEXIC_FONT, false);
  }

  public int getPreferredDownloadAmount() {
    String str = prefs.getString(Constants.PREF_DOWNLOAD_AMOUNT, DEFAULT_DOWNLOAD_AMOUNT_STR);
    int val = AudioUtils.LookAheadAmount.PAGE;
    try {
      val = Integer.parseInt(str);
    } catch (Exception e) {
      // no op
    }

    if (val > AudioUtils.LookAheadAmount.MAX ||
        val < AudioUtils.LookAheadAmount.MIN) {
      return AudioUtils.LookAheadAmount.PAGE;
    }
    return val;
  }

  public int getAyahTextSize() {
    return prefs.getInt(Constants.PREF_AYAH_TEXT_SIZE,
        Constants.DEFAULT_TEXT_SIZE);
  }

  public void setAyahTextSize(int size) {
    prefs.edit().putInt(Constants.PREF_AYAH_TEXT_SIZE, size).apply();
  }

  public int getTranslationTextSize() {
    return prefs.getInt(Constants.PREF_TRANSLATION_TEXT_SIZE,
        Constants.DEFAULT_TEXT_SIZE);
  }

  public int getLastPage() {
    return prefs.getInt(Constants.PREF_LAST_PAGE, Constants.NO_PAGE);
  }

  public int getBookmarksSortOrder() {
    return prefs.getInt(Constants.PREF_SORT_BOOKMARKS, 0);
  }

  public void setBookmarksSortOrder(int sortOrder) {
    prefs.edit().putInt(Constants.PREF_SORT_BOOKMARKS, sortOrder).apply();
  }

  public boolean getBookmarksGroupedByTags() {
    return prefs.getBoolean(Constants.PREF_GROUP_BOOKMARKS_BY_TAG, false);
  }

  public void setBookmarksGroupedByTags(boolean groupedByTags) {
    prefs.edit().putBoolean(Constants.PREF_GROUP_BOOKMARKS_BY_TAG, groupedByTags).apply();
  }

  public String getPageType() {
    Object cached = cachedPageType;
    if (cached != UNSET) {
      return (String) cached;
    }
    String value = prefs.getString(Constants.PREF_PAGE_TYPE, null);
    cachedPageType = value;
    return value;
  }

  // only available for Naskh, should return false by default for non-Naskh pages
  public boolean isSidelines() {
    return prefs.getBoolean(Constants.PREF_SHOW_SIDELINES, false);
  }

  public void setSidelines(boolean sidelines) {
    prefs.edit().putBoolean(Constants.PREF_SHOW_SIDELINES, sidelines).apply();
  }

  // only available for Naskh, should return false by default for non-Naskh pages
  public boolean isShowLineDividers() {
    return prefs.getBoolean(Constants.PREF_SHOW_LINE_DIVIDERS, false);
  }

  public void setShowLineDividers(boolean showLineDividers) {
    prefs.edit().putBoolean(Constants.PREF_SHOW_LINE_DIVIDERS, showLineDividers).apply();
  }

  public void setPageType(String pageType) {
    cachedPageType = pageType;
    prefs.edit().putString(Constants.PREF_PAGE_TYPE, pageType).apply();
    clearDefaultImagesDirectory();
    clearVerifiedPagesSignature();
  }

  public boolean getShowRecents() {
    return prefs.getBoolean(Constants.PREF_SHOW_RECENTS, true);
  }

  public void setShowRecents(boolean minimizeRecents) {
    prefs.edit().putBoolean(Constants.PREF_SHOW_RECENTS, minimizeRecents).apply();
  }

  public boolean getShowDate() {
    return prefs.getBoolean(Constants.PREF_SHOW_DATE, false);
  }

  public void setShowDate(boolean isDateShown) {
    prefs.edit().putBoolean(Constants.PREF_SHOW_DATE, isDateShown).apply();
  }

  public boolean isHighlightsCollapsed(boolean defaultValue) {
    return prefs.getBoolean(Constants.PREF_HIGHLIGHTS_COLLAPSED, defaultValue);
  }

  public void setHighlightsCollapsed(boolean isCollapsed) {
    prefs.edit().putBoolean(Constants.PREF_HIGHLIGHTS_COLLAPSED, isCollapsed).apply();
  }

  public Set<String> getCollapsedCollections() {
    return prefs.getStringSet(Constants.PREF_COLLAPSED_COLLECTIONS, Collections.emptySet());
  }

  public void setCollapsedCollections(Set<String> collapsedCollections) {
    prefs.edit()
        .putStringSet(Constants.PREF_COLLAPSED_COLLECTIONS, new HashSet<>(collapsedCollections))
        .apply();
  }

  public boolean isQuranSplitWithTranslation() {
    Boolean cached = cachedSplitWithTranslation;
    if (cached != null) {
      return cached;
    }
    boolean value = prefs.getBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, false);
    cachedSplitWithTranslation = value;
    return value;
  }

  public boolean isShowSuraTranslatedName() {
    Boolean cached = cachedShowSuraTranslatedName;
    if (cached != null) {
      return cached;
    }
    boolean value;
    if (prefs.contains(Constants.PREF_SURA_TRANSLATED_NAME)) {
      value = prefs.getBoolean(Constants.PREF_SURA_TRANSLATED_NAME, false);
    } else {
      value = appContext.getResources().getBoolean(R.bool.show_sura_names_translation);
    }
    cachedShowSuraTranslatedName = value;
    return value;
  }

  public String currentTheme() {
    Object cached = cachedAppTheme;
    if (cached != UNSET) {
      return (String) cached;
    }
    final String theme = prefs.getString(Constants.PREF_APP_THEME, null);
    if (theme == null) {
      final int version = getVersion();
      final String defaultTheme;
      if (version == 0) {
        defaultTheme = Constants.THEME_DEFAULT;
      } else {
        defaultTheme = Constants.THEME_DARK;
      }
      cachedAppTheme = defaultTheme;
      prefs.edit().putString(Constants.PREF_APP_THEME, defaultTheme).apply();
      return defaultTheme;
    }
    cachedAppTheme = theme;
    return theme;
  }

  public String getAppThemeStyle() {
    Object cached = cachedAppThemeStyle;
    if (cached != UNSET) {
      return (String) cached;
    }
    final String style = prefs.getString(Constants.PREF_APP_THEME_STYLE, null);
    final String resolved = style != null ? style : "default";
    cachedAppThemeStyle = resolved;
    return resolved;
  }

  public void setAppThemeStyle(String style) {
    cachedAppThemeStyle = style != null ? style : "default";
    prefs.edit().putString(Constants.PREF_APP_THEME_STYLE, style).apply();
  }

  public boolean isOledDarkMode() {
    Boolean cached = cachedOledDarkMode;
    if (cached != null) {
      return cached;
    }
    boolean enabled = prefs.getBoolean(Constants.PREF_OLED_DARK_MODE, false);
    cachedOledDarkMode = enabled;
    return enabled;
  }

  public void setOledDarkMode(boolean enabled) {
    cachedOledDarkMode = enabled;
    prefs.edit().putBoolean(Constants.PREF_OLED_DARK_MODE, enabled).apply();
  }

  @Override
  public String getPageAppearance() {
    Object cached = cachedPageAppearance;
    if (cached != UNSET) {
      return (String) cached;
    }
    String appearance = prefs.getString(Constants.PREF_PAGE_APPEARANCE, null);
    if (appearance == null) {
      appearance = prefs.getBoolean(Constants.PREF_NIGHT_MODE, false) ?
          PageThemeConstants.PAGE_APPEARANCE_DARK : PageThemeConstants.PAGE_APPEARANCE_LIGHT;
    }
    cachedPageAppearance = appearance;
    return appearance;
  }

  @Override
  public void setPageAppearance(String appearance) {
    cachedPageAppearance = appearance != null ? appearance : UNSET;
    prefs.edit().putString(Constants.PREF_PAGE_APPEARANCE, appearance).apply();
  }

  @NonNull
  @Override
  public String getPageTheme() {
    Object cached = cachedPageTheme;
    if (cached != UNSET) {
      return (String) cached;
    }
    String resolved = PageTheme.fromKey(prefs.getString(Constants.PREF_PAGE_THEME,
        PageThemeConstants.PAGE_THEME_LIGHT)).getStorageKey();
    cachedPageTheme = resolved;
    return resolved;
  }

  @Override
  public void setPageTheme(@NonNull String pageTheme) {
    cachedPageTheme = PageTheme.fromKey(pageTheme).getStorageKey();
    prefs.edit().putString(Constants.PREF_PAGE_THEME, pageTheme).apply();
  }

  public int getPageThemeBackgroundColor() {
    if (isNightMode()) {
      int brightness = getNightModeBackgroundBrightness();
      return AppThemeStyle.resolveDarkMushafBackgroundArgb(
          getAppThemeStyle(), brightness, isOledDarkMode());
    }
    return getDayPageBackgroundColor();
  }

  public int getDayPageBackgroundColor() {
    return PageTheme.fromKey(getPageTheme()).backgroundColor(appContext);
  }

  public boolean isLightPage() {
    return !isNightMode() && PageThemeConstants.PAGE_THEME_LIGHT.equals(getPageTheme());
  }

  // probably should eventually move this to Application.onCreate..
  public void upgradePreferences(PreferencesUpgrade preferencesUpgrade) {
    int version = getVersion();
    if (version != BuildConfig.VERSION_CODE) {
      if (version == 0) {
        // try fetching from prefs instead of from per installation prefs
        version = prefs.getInt(Constants.PREF_VERSION, 0);
      }

      PageThemePreferences.migrate(prefs, version != 0);
      invalidateHotCaches();

      // allow specific flavors of the app to handle their own upgrade logic.
      // this is important because different flavors have different version codes, so
      // common code here would likely be wrong for other flavors (unless it depends on
      // relative offsets to the version code instead of the actual version code).
      if (preferencesUpgrade.upgrade(appContext, version, BuildConfig.VERSION_CODE)) {
        // make sure that the version code now says that we're up to date.
        setVersion(BuildConfig.VERSION_CODE);
      }

      // remove debug info that is no longer needed
      perInstallationPrefs.edit().remove("debugDidDownloadPages")
          .remove("debugPageDownloadedPath")
          .remove("debugPagesDownloadedTime")
          .remove("debugPagesDownloaded")
          .apply();
    }
  }

  public int getCurrentAudioRevision() {
    return perInstallationPrefs.getInt(Constants.PREF_CURRENT_AUDIO_REVISION, 1);
  }

  public void setCurrentAudioRevision(int version) {
    perInstallationPrefs.edit()
        .putInt(Constants.PREF_CURRENT_AUDIO_REVISION, version).apply();
  }

  public boolean haveMigratedLegacyBookmarksToMobileSync() {
    return perInstallationPrefs.getBoolean(
        Constants.PREF_MOBILE_SYNC_LEGACY_BOOKMARKS_MIGRATED, false);
  }

  public void setMigratedLegacyBookmarksToMobileSync() {
    perInstallationPrefs.edit()
        .putBoolean(Constants.PREF_MOBILE_SYNC_LEGACY_BOOKMARKS_MIGRATED, true)
        .apply();
  }

  public boolean didPresentSdcardPermissionsDialog() {
    return perInstallationPrefs.getBoolean(Constants.PREF_DID_PRESENT_PERMISSIONS_DIALOG, false);
  }

  public void setSdcardPermissionsDialogPresented() {
    perInstallationPrefs.edit()
        .putBoolean(Constants.PREF_DID_PRESENT_PERMISSIONS_DIALOG, true).apply();
  }

  /** Marks the education as seen and returns whether this is its first presentation. */
  public boolean markMovableBookmarkEducationSeen() {
    final boolean isFirstPresentation = !perInstallationPrefs.getBoolean(
        Constants.PREF_HAS_SEEN_MOVABLE_BOOKMARK_EDUCATION, false);
    if (isFirstPresentation) {
      perInstallationPrefs.edit()
          .putBoolean(Constants.PREF_HAS_SEEN_MOVABLE_BOOKMARK_EDUCATION, true).apply();
    }
    return isFirstPresentation;
  }

  public String getAppCustomLocation() {
    final String path = perInstallationPrefs.getString(Constants.PREF_APP_LOCATION, null);
    if (path == null) {
      return getDefaultLocation();
    } else {
      return path;
    }
  }

  public boolean shouldShowAnnouncement(int announcementId) {
    return perInstallationPrefs.getInt(Constants.PREF_LAST_SEEN_ANNOUNCEMENT, 0) < announcementId;
  }

  public void markAnnouncementSeen(int announcementId) {
    if (shouldShowAnnouncement(announcementId)) {
      perInstallationPrefs.edit()
          .putInt(Constants.PREF_LAST_SEEN_ANNOUNCEMENT, announcementId).apply();
    }
  }

  public String getDefaultLocation() {
    String cached = cachedDefaultLocation;
    if (cached == null) {
      cached = appContext.getFilesDir().getAbsolutePath();
      cachedDefaultLocation = cached;
    }
    return cached;
  }

  public void setAppCustomLocation(String newLocation) {
    if (newLocation == null) {
      perInstallationPrefs.edit().remove(Constants.PREF_APP_LOCATION).apply();
    } else {
      perInstallationPrefs.edit().putString(Constants.PREF_APP_LOCATION, newLocation).apply();
    }
  }

  SharedPreferences perInstallationPreferences() {
    return perInstallationPrefs;
  }

  public void setActiveTranslations(Set<String> activeTranslations) {
    perInstallationPrefs.edit()
        .putStringSet(Constants.PREF_ACTIVE_TRANSLATIONS, activeTranslations).apply();
  }

  public Set<String> getActiveTranslations() {
    if (!perInstallationPrefs.contains(Constants.PREF_ACTIVE_TRANSLATIONS)) {
      String translation = perInstallationPrefs.getString(Constants.PREF_ACTIVE_TRANSLATION, null);
      Set<String> active = new HashSet<>();
      if (translation != null) {
        active.add(translation);
      }
      return active;
    } else {
      return new HashSet<>(perInstallationPrefs.getStringSet(
          Constants.PREF_ACTIVE_TRANSLATIONS, Collections.emptySet()));
    }
  }

  public boolean isFreshInstall() {
    return getVersion() == 0 && prefs.getInt(Constants.PREF_VERSION, 0) == 0;
  }

  public int getVersion() {
    return perInstallationPrefs.getInt(Constants.PREF_VERSION, 0);
  }

  public void setVersion(int version) {
    perInstallationPrefs.edit().putInt(Constants.PREF_VERSION, version).apply();
  }

  public boolean shouldFetchPages() {
    return perInstallationPrefs.getBoolean(Constants.PREF_SHOULD_FETCH_PAGES, false);
  }

  public void setShouldFetchPages(boolean shouldFetchPages) {
    perInstallationPrefs.edit().putBoolean(Constants.PREF_SHOULD_FETCH_PAGES, shouldFetchPages)
        .apply();
  }

  public void removeShouldFetchPages() {
    perInstallationPrefs.edit().remove(Constants.PREF_SHOULD_FETCH_PAGES).apply();
  }

  public boolean haveUpdatedTranslations() {
    return perInstallationPrefs.getBoolean(Constants.PREF_HAVE_UPDATED_TRANSLATIONS, false);
  }

  public void setHaveUpdatedTranslations(boolean haveUpdatedTranslations) {
    perInstallationPrefs.edit().putBoolean(Constants.PREF_HAVE_UPDATED_TRANSLATIONS,
        haveUpdatedTranslations).apply();
  }

  public long getLastUpdatedTranslationDate() {
    return perInstallationPrefs.getLong(Constants.PREF_LAST_UPDATED_TRANSLATIONS,
        System.currentTimeMillis());
  }

  public void setLastUpdatedTranslationDate(long date) {
    perInstallationPrefs.edit().putLong(Constants.PREF_LAST_UPDATED_TRANSLATIONS, date).apply();
  }

  public String getLastDownloadItemWithError() {
    return perInstallationPrefs.getString(QuranDownloadService.PREF_LAST_DOWNLOAD_ITEM, "");
  }

  public int getLastDownloadErrorCode() {
    return perInstallationPrefs.getInt(QuranDownloadService.PREF_LAST_DOWNLOAD_ERROR, 0);
  }

  public void setLastDownloadError(String lastDownloadItem, int lastDownloadError) {
    perInstallationPrefs.edit()
        .putInt(QuranDownloadService.PREF_LAST_DOWNLOAD_ERROR, lastDownloadError)
        .putString(QuranDownloadService.PREF_LAST_DOWNLOAD_ITEM, lastDownloadItem)
        .apply();
  }

  public void clearLastDownloadError() {
    perInstallationPrefs.edit()
        .remove(QuranDownloadService.PREF_LAST_DOWNLOAD_ERROR)
        .remove(QuranDownloadService.PREF_LAST_DOWNLOAD_ITEM)
        .apply();
  }

  private void clearDefaultImagesDirectory() {
    perInstallationPrefs.edit().remove(Constants.PREF_DEFAULT_IMAGES_DIR).apply();
  }

  public boolean haveDefaultImagesDirectory() {
    return perInstallationPrefs.contains(Constants.PREF_DEFAULT_IMAGES_DIR);
  }

  public void setDefaultImagesDirectory(String directory) {
    perInstallationPrefs.edit().putString(Constants.PREF_DEFAULT_IMAGES_DIR, directory).apply();
  }

  String getDefaultImagesDirectory() {
    return perInstallationPrefs.getString(Constants.PREF_DEFAULT_IMAGES_DIR, "");
  }

  public void setWasShowingTranslation(boolean wasShowingTranslation) {
    perInstallationPrefs.edit().putBoolean(Constants.PREF_WAS_SHOWING_TRANSLATION,
        wasShowingTranslation).apply();
  }

  public boolean getWasShowingTranslation() {
    return perInstallationPrefs.getBoolean(Constants.PREF_WAS_SHOWING_TRANSLATION, false);
  }

  public boolean didCheckPartialImages(String pageType) {
    final Set<String> checkedSets =
        perInstallationPrefs.getStringSet(Constants.PREF_CHECKED_PARTIAL_IMAGES,
            Collections.emptySet());
    return checkedSets.contains(pageType);
  }

  public void setCheckedPartialImages(String pageType) {
    final Set<String> checkedSets =
        perInstallationPrefs.getStringSet(Constants.PREF_CHECKED_PARTIAL_IMAGES,
            Collections.emptySet());
    final Set<String> setToSave = new HashSet<>(checkedSets);
    setToSave.add(pageType);
    perInstallationPrefs.edit()
        .putStringSet(Constants.PREF_CHECKED_PARTIAL_IMAGES, setToSave).apply();
  }

  private static final String PREF_VERIFIED_PAGES_SIG = "hybrid_verified_pages_sig";

  public boolean hasVerifiedAllPages(String widthParam, int totalPages) {
    final String expected = getPageType() + "|" + widthParam + "|" + totalPages;
    return expected.equals(perInstallationPrefs.getString(PREF_VERIFIED_PAGES_SIG, null));
  }

  public void setVerifiedAllPages(String widthParam, int totalPages) {
    final String sig = getPageType() + "|" + widthParam + "|" + totalPages;
    perInstallationPrefs.edit().putString(PREF_VERIFIED_PAGES_SIG, sig).apply();
  }

  public void clearVerifiedPagesSignature() {
    perInstallationPrefs.edit().remove(PREF_VERIFIED_PAGES_SIG).apply();
  }
}
