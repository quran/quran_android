package com.quran.labs.androidquran.util;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Color;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.quran.common.upgrade.PreferencesUpgrade;
import com.quran.data.model.SyncRecording;
import com.quran.labs.androidquran.BuildConfig;
import com.quran.labs.androidquran.R;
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

  private static final String LEGACY_BOOKMARK_PAGE_TYPE = "legacyBookmarkPageType";
  private static final String LEGACY_BOOKMARKS_DAMAGED_SEEN = "legacyBookmarksDamagedSeen";
  private static final String SYNC_RECORDING_ID = "sync_recording_id";
  private static final String SYNC_RECORDING_OWNER = "sync_recording_owner";
  private static final String SYNC_RECORDING_START = "sync_recording_start_ms";
  private static final String SYNC_RECORDING_STOPPED = "sync_recording_stopped";

  private static QuranSettings instance;

  private final Context appContext;
  private final SharedPreferences prefs;
  private final SharedPreferences perInstallationPrefs;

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
  }

  public void registerPreferencesListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
    prefs.registerOnSharedPreferenceChangeListener(listener);
  }

  public void unregisterPreferencesListener(SharedPreferences.OnSharedPreferenceChangeListener listener) {
    prefs.unregisterOnSharedPreferenceChangeListener(listener);
  }

  public boolean isLockOrientation() {
    return prefs.getBoolean(Constants.PREF_LOCK_ORIENTATION, false);
  }

  public boolean isLandscapeOrientation() {
    return prefs.getBoolean(Constants.PREF_LANDSCAPE_ORIENTATION, false);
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
      boolean systemNight = (Resources.getSystem().getConfiguration().uiMode
          & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
      return ThemeUtil.isDarkAppearance(currentTheme(), systemNight);
    }
    return PageThemeConstants.PAGE_APPEARANCE_DARK.equals(appearance);
  }

  @Override
  public boolean hasOldBackgroundOption() {
    return prefs.contains(Constants.PREF_USE_OLD_BACKGROUND);
  }

  @Override
  public boolean useOldBackground() {
    return prefs.getBoolean(Constants.PREF_USE_OLD_BACKGROUND, false);
  }

  @Override
  public void setUseOldBackground(boolean useOldBackground) {
    prefs.edit().putBoolean(Constants.PREF_USE_OLD_BACKGROUND, useOldBackground).apply();
  }

  @Override
  public int getNightModeTextBrightness() {
    return Math.max(PageThemeConstants.MIN_NIGHT_MODE_TEXT_BRIGHTNESS,
        prefs.getInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS,
            Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS));
  }

  @Override
  public void setNightModeTextBrightness(int brightness) {
    prefs.edit().putInt(Constants.PREF_NIGHT_MODE_TEXT_BRIGHTNESS, brightness).apply();
  }

  @Override
  public int getNightModeBackgroundBrightness() {
    return prefs.getInt(Constants.PREF_NIGHT_MODE_BACKGROUND_BRIGHTNESS,
        Constants.DEFAULT_NIGHT_MODE_BACKGROUND_BRIGHTNESS);
  }

  @Override
  public void setNightModeBackgroundBrightness(int brightness) {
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
    return prefs.getBoolean(Constants.PREF_HIGHLIGHT_BOOKMARKS, true);
  }

  public boolean shouldOverlayPageInfo() {
    return prefs.getBoolean(Constants.PREF_OVERLAY_PAGE_INFO, true);
  }

  public void setShouldOverlayPageInfo(boolean shouldOverlay) {
    prefs.edit().putBoolean(Constants.PREF_OVERLAY_PAGE_INFO, shouldOverlay).apply();
  }

  public boolean shouldDisplayMarkerPopup() {
    return prefs.getBoolean(Constants.PREF_DISPLAY_MARKER_POPUP, true);
  }

  public boolean shouldHighlightBookmarks() {
    return prefs.getBoolean(Constants.PREF_HIGHLIGHT_BOOKMARKS, true);
  }

  public boolean wantArabicInTranslationView() {
    return prefs.getBoolean(Constants.PREF_AYAH_BEFORE_TRANSLATION, true);
  }

  public boolean wantDyslexicFontInTranslationView() {
    return prefs.getBoolean(Constants.PREF_USE_DYSLEXIC_FONT, false);
  }

  public int getPreferredDownloadAmount() {
    String str = prefs.getString(Constants.PREF_DOWNLOAD_AMOUNT,
        "" + AudioUtils.LookAheadAmount.PAGE);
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
    return prefs.getString(Constants.PREF_PAGE_TYPE, null);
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
    // the page type that legacy bookmarks were saved under
    SharedPreferences.Editor editor = prefs.edit();
    String previous = getPageType();
    if (previous != null && !previous.equals(pageType) && !haveMigratedLegacyBookmarksToMobileSync()
        && !prefs.contains(LEGACY_BOOKMARK_PAGE_TYPE)) {
      editor.putString(LEGACY_BOOKMARK_PAGE_TYPE, previous);
    }
    editor.putString(Constants.PREF_PAGE_TYPE, pageType).apply();
    clearDefaultImagesDirectory();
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
    return prefs.getBoolean(Constants.PREF_SPLIT_PAGE_AND_TRANSLATION, false);
  }

  public boolean isShowSuraTranslatedName() {
    return prefs.getBoolean(Constants.PREF_SURA_TRANSLATED_NAME,
        appContext.getResources().getBoolean(R.bool.show_sura_names_translation));
  }

  public String currentTheme() {
    final String theme = prefs.getString(Constants.PREF_APP_THEME, null);
    if (theme == null) {
      final int version = getVersion();
      final String defaultTheme;
      if (version == 0) {
        defaultTheme = Constants.THEME_DEFAULT;
      } else {
        defaultTheme = Constants.THEME_DARK;
      }
      prefs.edit().putString(Constants.PREF_APP_THEME, defaultTheme).apply();
      return defaultTheme;
    }
    return theme;
  }

  @Override
  public String getPageAppearance() {
    String appearance = prefs.getString(Constants.PREF_PAGE_APPEARANCE, null);
    if (appearance == null) {
      return prefs.getBoolean(Constants.PREF_NIGHT_MODE, false) ?
          PageThemeConstants.PAGE_APPEARANCE_DARK : PageThemeConstants.PAGE_APPEARANCE_LIGHT;
    }
    return appearance;
  }

  @Override
  public void setPageAppearance(String appearance) {
    prefs.edit().putString(Constants.PREF_PAGE_APPEARANCE, appearance).apply();
  }

  @NonNull
  @Override
  public String getPageTheme() {
    return PageTheme.fromKey(prefs.getString(Constants.PREF_PAGE_THEME,
        PageThemeConstants.PAGE_THEME_LIGHT)).getStorageKey();
  }

  @Override
  public void setPageTheme(@NonNull String pageTheme) {
    prefs.edit().putString(Constants.PREF_PAGE_THEME, pageTheme).apply();
  }

  public int getPageThemeBackgroundColor() {
    if (isNightMode()) {
      int brightness = getNightModeBackgroundBrightness();
      return Color.rgb(brightness, brightness, brightness);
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

  @NonNull
  public String legacyBookmarkPageType(@NonNull String currentPageType) {
    return prefs.getString(LEGACY_BOOKMARK_PAGE_TYPE, currentPageType);
  }

  public boolean haveMigratedLegacyBookmarksToMobileSync() {
    return perInstallationPrefs.getBoolean(
        Constants.PREF_MOBILE_SYNC_LEGACY_BOOKMARKS_MIGRATED, false);
  }

  public void setMigratedLegacyBookmarksToMobileSync() {
    prefs.edit().remove(LEGACY_BOOKMARK_PAGE_TYPE).apply();
    perInstallationPrefs.edit()
        .putBoolean(Constants.PREF_MOBILE_SYNC_LEGACY_BOOKMARKS_MIGRATED, true)
        .remove(LEGACY_BOOKMARKS_DAMAGED_SEEN)
        .apply();
  }

  public boolean shouldShowOldPageBookmarksCard() {
    return perInstallationPrefs.getBoolean(Constants.PREF_SHOW_OLD_PAGE_BOOKMARKS_CARD, false);
  }

  /** Does nothing once the card has been dismissed, since a migration can be replayed. */
  public void offerOldPageBookmarksCard() {
    if (!perInstallationPrefs.contains(Constants.PREF_SHOW_OLD_PAGE_BOOKMARKS_CARD)) {
      perInstallationPrefs.edit()
          .putBoolean(Constants.PREF_SHOW_OLD_PAGE_BOOKMARKS_CARD, true).apply();
    }
  }

  public void dismissOldPageBookmarksCard() {
    perInstallationPrefs.edit()
        .putBoolean(Constants.PREF_SHOW_OLD_PAGE_BOOKMARKS_CARD, false).apply();
  }

  public boolean sawDamagedLegacyBookmarksNotice() {
    return perInstallationPrefs.getBoolean(LEGACY_BOOKMARKS_DAMAGED_SEEN, false);
  }

  public void setSawDamagedLegacyBookmarksNotice() {
    perInstallationPrefs.edit().putBoolean(LEGACY_BOOKMARKS_DAMAGED_SEEN, true).apply();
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
    final String path = perInstallationPrefs.getString(Constants.PREF_APP_LOCATION, getDefaultLocation());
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
    return appContext.getFilesDir().getAbsolutePath();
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

  @Nullable
  SyncRecording getSyncRecording() {
    // A deadline from a previous release only authorized in-memory recording.
    String id = perInstallationPrefs.getString(SYNC_RECORDING_ID, null);
    String owner = perInstallationPrefs.getString(SYNC_RECORDING_OWNER, null);
    if (id == null || id.isEmpty() || owner == null || owner.isEmpty()) return null;
    return new SyncRecording(id, owner,
        perInstallationPrefs.getLong(SYNC_RECORDING_START, 0L),
        perInstallationPrefs.getBoolean(SYNC_RECORDING_STOPPED, true));
  }

  void setSyncRecording(@Nullable SyncRecording recording) {
    SharedPreferences.Editor editor = perInstallationPrefs.edit().remove("sync_full_logging_until_ms");
    if (recording == null) {
      editor.remove(SYNC_RECORDING_ID).remove(SYNC_RECORDING_OWNER)
          .remove(SYNC_RECORDING_START).remove(SYNC_RECORDING_STOPPED);
    } else {
      editor.putString(SYNC_RECORDING_ID, recording.getId())
          .putString(SYNC_RECORDING_OWNER, recording.getOwner())
          .putLong(SYNC_RECORDING_START, recording.getStartedAtMillis())
          .putBoolean(SYNC_RECORDING_STOPPED, recording.getStopped());
    }
    editor.apply();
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
}
