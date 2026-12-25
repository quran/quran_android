package com.quran.labs.test

import com.quran.data.dao.Settings
import com.quran.data.model.PageAppearance
import com.quran.data.model.SyncRecording
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeSettings : Settings {
  private val preferences = MutableSharedFlow<String>(extraBufferCapacity = 1)
  private val pageType = MutableStateFlow("madani")
  private val activeTranslations = MutableStateFlow(emptySet<String>())
  private val ayahTextSize = MutableStateFlow(15)
  private val translationTextSize = MutableStateFlow(15)

  override var syncRecording: SyncRecording? = null

  override suspend fun setVersion(version: Int) = Unit

  override suspend fun setShouldOverlayPageInfo(shouldOverlay: Boolean) = Unit

  override suspend fun lastPage(): Int = 1

  override suspend fun pageAppearance(): PageAppearance = PageAppearance.Light

  override suspend fun pageTextBrightness(): Int = 0

  override suspend fun nightModeBackgroundBrightness(): Int = 0

  override suspend fun dayPageBackgroundColor(): Int? = null

  override suspend fun shouldShowHeaderFooter(): Boolean = false

  override suspend fun shouldShowBookmarks(): Boolean = false

  override suspend fun pageType(): String = pageType.value

  override fun pageTypeFlow(): Flow<String> = pageType

  override suspend fun setPageType(pageType: String) {
    this.pageType.value = pageType
    preferences.emit("pageType")
  }

  override suspend fun showSidelines(): Boolean = false

  override suspend fun setShowSidelines(show: Boolean) = Unit

  override suspend fun showLineDividers(): Boolean = false

  override suspend fun setShouldShowLineDividers(show: Boolean) = Unit

  override suspend fun setAyahTextSize(value: Int) {
    ayahTextSize.value = value
  }

  override fun ayahTextSizeFlow(): Flow<Int> = ayahTextSize

  override suspend fun translationTextSize(): Int = translationTextSize.value

  override fun translationTextSizeFlow(): Flow<Int> = translationTextSize

  fun setTranslationTextSize(value: Int) {
    translationTextSize.value = value
  }

  override fun activeTranslationsFlow(): Flow<Set<String>> = activeTranslations

  override fun setActiveTranslations(filenames: Set<String>) {
    activeTranslations.value = filenames.toSet()
  }

  override fun preferencesFlow(): Flow<String> = preferences
}
