package com.quran.labs.androidquran.di.module.application

import android.content.Context
import android.graphics.Point
import android.net.Uri
import android.view.Display
import android.view.WindowManager
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.core.QuranFileManager
import com.quran.data.dao.Settings
import com.quran.data.di.AppScope
import com.quran.data.source.DisplaySize
import com.quran.data.source.PageProvider
import com.quran.data.source.PageSizeCalculator
import com.quran.labs.androidquran.common.audio.cache.QariDownloadInfoManager
import com.quran.labs.androidquran.common.audio.cache.QariDownloadInfoSource
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.data.QuranDisplayInterface
import com.quran.labs.androidquran.hybrid.contract.HybridSearchHost
import com.quran.labs.androidquran.hybrid.search.RealHybridSearchHost
import com.quran.labs.androidquran.presenter.ContentResolverOps
import com.quran.labs.androidquran.util.AudioFileUtils
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.AudioUtilsInterface
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.SettingsImpl
import com.quran.mobile.di.ExtraPreferencesProvider
import com.quran.mobile.di.ExtraScreenProvider
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ElementsIntoSet
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Scheduler
import okio.FileSystem
import java.io.File

/**
 * Caches physical [DisplaySize] keyed by screen configuration dimensions/orientation so repeated
 * DI injections of [QuranScreenInfo] / [PageSizeCalculator] avoid redundant WindowManager IPCs
 * while still refreshing automatically on rotation, foldable posture, or density changes.
 */
@SingleIn(AppScope::class)
class DisplaySizeCache @Inject constructor(
  @ApplicationContext private val appContext: Context,
  private val display: Display
) {
  private class CachedDisplaySize(
    val orientation: Int,
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val densityDpi: Int,
    val size: DisplaySize
  )

  @Volatile
  private var cached: CachedDisplaySize? = null

  fun get(): DisplaySize {
    val config = appContext.resources.configuration
    val current = cached
    if (current != null &&
      current.orientation == config.orientation &&
      current.screenWidthDp == config.screenWidthDp &&
      current.screenHeightDp == config.screenHeightDp &&
      current.densityDpi == config.densityDpi
    ) {
      return current.size
    }
    val point = Point()
    display.getRealSize(point)
    val resolved = DisplaySize(point.x, point.y)
    cached = CachedDisplaySize(
      orientation = config.orientation,
      screenWidthDp = config.screenWidthDp,
      screenHeightDp = config.screenHeightDp,
      densityDpi = config.densityDpi,
      size = resolved
    )
    return resolved
  }
}

@BindingContainer
object ApplicationModule {

  @Provides
  @SingleIn(AppScope::class)
  fun provideDisplay(@ApplicationContext appContext: Context): Display {
    val w = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    return w.defaultDisplay
  }

  @Provides
  fun provideDisplaySize(cache: DisplaySizeCache): DisplaySize {
    return cache.get()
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
  @SingleIn(AppScope::class)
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
  fun provideQuranDisplayInterface(impl: QuranDisplayData): QuranDisplayInterface = impl

  @Provides
  @SingleIn(AppScope::class)
  fun provideHybridSearchHost(impl: RealHybridSearchHost): HybridSearchHost = impl

  @Provides
  fun provideContentResolverOps(@ApplicationContext context: Context): ContentResolverOps =
    object : ContentResolverOps {
      override fun openInputStream(uri: Uri) = context.contentResolver.openInputStream(uri)
      override fun openFileDescriptor(uri: Uri, mode: String) =
        context.contentResolver.openFileDescriptor(uri, mode)
    }
}
