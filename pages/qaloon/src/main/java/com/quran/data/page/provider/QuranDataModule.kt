package com.quran.data.page.provider

import com.quran.common.upgrade.LocalDataUpgrade
import com.quran.common.upgrade.PreferencesUpgrade
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.page.provider.qaloon.QaloonPageProvider
import com.quran.data.page.provider.qaloon.upgrade.QaloonPreferencesUpgrade
import com.quran.data.page.provider.qaloon.upgrade.QaloonUpgrade
import com.quran.data.pageinfo.mapper.AyahMapper
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.common.mapper.MadaniToKufiMapper
import com.quran.page.common.draw.ImageDrawHelper
import com.quran.page.common.factory.PageViewFactoryProvider
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ElementsIntoSet
import dev.zacsweers.metro.IntoMap
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.StringKey

@BindingContainer
object QuranDataModule {

  @Provides
  fun providePageViewFactoryProvider(): PageViewFactoryProvider {
    return PageViewFactoryProvider { null }
  }

  @Named(DependencyInjectionConstants.FALLBACK_PAGE_TYPE)
  @JvmStatic
  @Provides
  fun provideFallbackPageType(): String = "qaloon"

  @JvmStatic
  @Provides
  @IntoMap
  @StringKey("qaloon")
  fun provideQaloonPageSet(): PageProvider {
    return QaloonPageProvider()
  }

  @JvmStatic
  @Provides
  @ElementsIntoSet
  fun provideImageDrawHelpers(): Set<ImageDrawHelper> {
    return emptySet()
  }

  @JvmStatic
  @Provides
  fun provideLocalDataUpgrade(qaloonUpgrade: QaloonUpgrade): LocalDataUpgrade = qaloonUpgrade

  @JvmStatic
  @Provides
  fun providePreferencesUpgrade(qaloonPreferencesUpgrade: QaloonPreferencesUpgrade): PreferencesUpgrade =
    qaloonPreferencesUpgrade

  @JvmStatic
  @Provides
  fun provideAyahMapper(madaniToKufiMapper: MadaniToKufiMapper): AyahMapper = madaniToKufiMapper
}
