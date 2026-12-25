package com.quran.labs.androidquran.di.module.application

import android.content.Context
import android.graphics.Point
import android.net.Uri
import android.view.Display
import android.view.WindowManager
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.core.QuranFileManager
import com.quran.data.core.QuranInfo
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.data.model.Page
import com.quran.data.source.DisplaySize
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.labs.androidquran.common.audio.cache.QariDownloadInfoManager
import com.quran.labs.androidquran.common.audio.cache.QariDownloadInfoSource
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.data.QuranDisplayInterface
import com.quran.labs.androidquran.data.validPageForAyah
import com.quran.labs.androidquran.presenter.ContentResolverOps
import com.quran.labs.androidquran.ui.helpers.QuranNavigator
import com.quran.labs.androidquran.util.AudioFileUtils
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.AudioUtilsInterface
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.SettingsImpl
import com.quran.labs.feature.autoquran.common.DownloadedAudioProvider
import com.quran.mobile.di.ExtraPreferencesProvider
import com.quran.mobile.di.ExtraScreenProvider
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.mobile.feature.notes.NoteEditorActivity
import com.quran.mobile.feature.notes.NotesNavigator
import com.quran.mobile.feature.sync.NoteEditorNavigator
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ElementsIntoSet
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Scheduler
import okio.FileSystem
import java.io.File

@BindingContainer
object ApplicationModule {

  @Provides
  fun provideDisplay(@ApplicationContext appContext: Context): Display {
    val w = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    return w.defaultDisplay
  }

  @Provides
  fun provideDisplaySize(display: Display): DisplaySize {
    val point = Point()
    display.getRealSize(point)
    return DisplaySize(point.x, point.y)
  }

  @Provides
  fun provideQuranPageSizeCalculator(
    pageProvider: PageProvider,
    displaySize: DisplaySize
  ): PageSizeCalculator {
    return pageProvider.getPageSizeCalculator(displaySize)
  }

  @Provides
  @SingleIn(AppScope::class)
  fun provideQuranSettings(@ApplicationContext appContext: Context): QuranSettings {
    return QuranSettings.getInstance(appContext)
  }

  @Provides
  @SingleIn(AppScope::class)
  fun provideSettings(settingsImpl: SettingsImpl): Settings {
    return settingsImpl
  }

  @Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE)
  @Provides
  fun provideCurrentPageType(settings: SettingsImpl): String = settings.currentPageType()

  @Provides
  fun provideQuranFileManager(quranFileUtils: QuranFileUtils): QuranFileManager {
    return quranFileUtils
  }

  @Provides
  fun provideDownloadedAudioProvider(
    fileManager: QuranFileManager,
    audioExtensionDecider: AudioExtensionDecider,
  ): DownloadedAudioProvider = DownloadedAudioProvider(fileManager::audioFileDirectory, audioExtensionDecider)

  @Provides
  @SingleIn(AppScope::class)
  fun provideQariDownloadInfoSource(manager: QariDownloadInfoManager): QariDownloadInfoSource {
    return manager
  }

  @Provides
  fun provideFileSystem(): FileSystem {
    return FileSystem.SYSTEM
  }

  @Provides
  fun provideMainThreadScheduler(): Scheduler {
    return AndroidSchedulers.mainThread()
  }

  @Provides
  fun provideCacheDirectory(@ApplicationContext appContext: Context): File {
    return appContext.cacheDir
  }

  @Provides
  @ElementsIntoSet
  fun provideExtraPreferences(): Set<ExtraPreferencesProvider> {
    return emptySet()
  }

  @Provides
  @ElementsIntoSet
  fun provideExtraScreens(): Set<ExtraScreenProvider> {
    return emptySet()
  }

  @Provides
  fun provideAudioUtilsInterface(impl: AudioUtils): AudioUtilsInterface = impl

  @Provides
  fun provideAudioFileUtils(impl: QuranFileUtils): AudioFileUtils = impl

  @Provides
  fun provideQuranNaming(impl: QuranDisplayData): QuranNaming = impl

  @Provides
  fun provideNotesNavigator(
    factory: QuranNavigator.Factory,
    settings: QuranSettings,
    quranInfo: QuranInfo
  ): NotesNavigator = NotesNavigator { activity, ayah ->
    val location = if (quranInfo.validPageForAyah(ayah) != null) ayah else Page(1)
    factory.create(activity).jumpTo(location, showTranslation = settings.wasShowingTranslation)
  }

  @Provides
  fun provideNoteEditorNavigator(): NoteEditorNavigator = NoteEditorNavigator { activity, id ->
    activity.startActivity(NoteEditorActivity.editNoteIntent(activity, id))
  }

  @Provides
  fun provideQuranDisplayInterface(impl: QuranDisplayData): QuranDisplayInterface = impl

  @Provides
  fun provideContentResolverOps(@ApplicationContext context: Context): ContentResolverOps =
    object : ContentResolverOps {
      override fun openInputStream(uri: Uri) = context.contentResolver.openInputStream(uri)
      override fun openFileDescriptor(uri: Uri, mode: String) =
        context.contentResolver.openFileDescriptor(uri, mode)
    }
}
