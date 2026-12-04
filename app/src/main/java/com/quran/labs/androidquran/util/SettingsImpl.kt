package com.quran.labs.androidquran.util

import android.content.SharedPreferences
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.data.model.PageAppearance
import com.quran.labs.androidquran.data.Constants
import com.quran.mobile.feature.pagetheme.PageThemeConstants
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn

@SingleIn(AppScope::class)
class SettingsImpl @Inject constructor(
  private val quranSettings: QuranSettings,
  @param:Named(DependencyInjectionConstants.FALLBACK_PAGE_TYPE) private val fallbackPageType: String
) : Settings {
  private val scope by lazy(LazyThreadSafetyMode.SYNCHRONIZED) { MainScope() }

  private val preferencesFlow by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
    callbackFlow {
      val prefsCallback =
        SharedPreferences.OnSharedPreferenceChangeListener { _, pref ->
          if (pref != null) {
            trySendBlocking(pref)
              .onFailure {}
          }
        }
      quranSettings.registerPreferencesListener(prefsCallback)
      awaitClose { quranSettings.unregisterPreferencesListener(prefsCallback) }
    }

      // removing WhileSubscribed here breaks release versions of the app most likely
      // due to being garbage collection with no strong references to the job (note
      // that the callbacks are WeakReferences within SharedPreferences). see
      // this issue for https://github.com/Kotlin/kotlinx.coroutines/issues/2557
      // details. While the aforementioned issue is fixed in coroutines, this issue
      // still happens unless we either use WhileSubscribed as here, or we keep a
      // strong reference to the SharedPreferenceChangeListener. See also this issue
      // https://github.com/Kotlin/kotlinx.coroutines/issues/1061.
      .shareIn(scope, SharingStarted.WhileSubscribed())
  }

  override suspend fun setVersion(version: Int) {
    quranSettings.version = version
  }

  override suspend fun setShouldOverlayPageInfo(shouldOverlay: Boolean) {
    quranSettings.setShouldOverlayPageInfo(shouldOverlay)
  }

  override suspend fun lastPage(): Int {
    return quranSettings.lastPage
  }

  override suspend fun pageAppearance(): PageAppearance {
    return when (quranSettings.pageAppearance) {
      PageThemeConstants.PAGE_APPEARANCE_DARK -> PageAppearance.Dark
      PageThemeConstants.PAGE_APPEARANCE_AUTOMATIC -> PageAppearance.Automatic
      else -> PageAppearance.Light
    }
  }

  override suspend fun appTheme(): String {
    return quranSettings.currentTheme()
  }

  override suspend fun pageTextBrightness(): Int {
    return quranSettings.pageTextBrightness
  }

  override suspend fun nightModeBackgroundBrightness(): Int {
    return quranSettings.nightModeBackgroundBrightness
  }

  override suspend fun dayPageBackgroundColor(): Int? {
    return if (quranSettings.pageTheme == PageThemeConstants.PAGE_THEME_LIGHT) {
      null
    } else {
      quranSettings.dayPageBackgroundColor
    }
  }

  override suspend fun shouldShowHeaderFooter(): Boolean {
    return quranSettings.shouldOverlayPageInfo()
  }

  override suspend fun shouldShowBookmarks(): Boolean {
    return quranSettings.shouldHighlightBookmarks()
  }

  override suspend fun pageType(): String = currentPageType()

  internal fun currentPageType(): String {
    return quranSettings.pageType ?: fallbackPageType.also { quranSettings.pageType = it }
  }

  override fun pageTypeFlow(): Flow<String> {
    return callbackFlow {
      val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == Constants.PREF_PAGE_TYPE || key == null) {
          trySend(Unit)
        }
      }
      quranSettings.registerPreferencesListener(listener)
      trySend(Unit)
      awaitClose { quranSettings.unregisterPreferencesListener(listener) }
    }.conflate().map { currentPageType() }.distinctUntilChanged()
  }

  override suspend fun setPageType(pageType: String) {
    quranSettings.pageType = pageType
  }

  override suspend fun showSidelines(): Boolean {
    return quranSettings.isSidelines
  }

  override suspend fun setShowSidelines(show: Boolean) {
    quranSettings.isSidelines = show
  }

  override suspend fun showLineDividers(): Boolean {
    return quranSettings.isShowLineDividers
  }

  override suspend fun setShouldShowLineDividers(show: Boolean) {
    quranSettings.isShowLineDividers = show
  }

  override suspend fun setAyahTextSize(value: Int) {
    quranSettings.ayahTextSize = value
  }

  override fun ayahTextSizeFlow(): Flow<Int> =
    preferenceFlow(Constants.PREF_AYAH_TEXT_SIZE) { quranSettings.ayahTextSize }

  override suspend fun translationTextSize(): Int = quranSettings.translationTextSize

  override fun translationTextSizeFlow(): Flow<Int> =
    preferenceFlow(Constants.PREF_TRANSLATION_TEXT_SIZE) { quranSettings.translationTextSize }

  private fun <T> preferenceFlow(key: String, read: () -> T): Flow<T> {
    return callbackFlow {
      val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
        if (changed == key || changed == null) {
          trySend(Unit)
        }
      }
      quranSettings.registerPreferencesListener(listener)
      trySend(Unit)
      awaitClose { quranSettings.unregisterPreferencesListener(listener) }
    }.conflate().map { read() }.distinctUntilChanged()
  }

  override fun activeTranslationsFlow(): Flow<Set<String>> {
    return callbackFlow {
      val prefs = quranSettings.perInstallationPreferences()
      val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == null || key == Constants.PREF_ACTIVE_TRANSLATIONS || key == Constants.PREF_ACTIVE_TRANSLATION) {
          trySend(Unit)
        }
      }
      prefs.registerOnSharedPreferenceChangeListener(listener)
      trySend(Unit)
      awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().map { quranSettings.activeTranslations }.distinctUntilChanged()
  }

  override fun setActiveTranslations(filenames: Set<String>) {
    quranSettings.activeTranslations = filenames
  }

  override fun preferencesFlow(): Flow<String> = preferencesFlow
}
