package com.quran.data.page.provider

import com.quran.common.upgrade.LocalDataUpgrade
import com.quran.common.upgrade.PreferencesUpgrade
import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.page.provider.warsh.WarshPageProvider
import com.quran.data.page.provider.warsh.upgrade.WarshPreferencesUpgrade
import com.quran.data.page.provider.warsh.upgrade.WarshUpgrade
import com.quran.data.pageinfo.mapper.AyahMapper
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.common.drawing.AyahMarkerDrawable
import com.quran.labs.androidquran.common.drawing.helper.AyahMarkerDrawer
import com.quran.labs.androidquran.common.drawing.helper.SuraHeaderDrawer
import com.quran.labs.androidquran.common.mapper.MadaniToKufiMapper
import com.quran.labs.androidquran.pages.warsh.R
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
  fun provideFallbackPageType(): String = "warsh"

  @JvmStatic
  @Provides
  @IntoMap
  @StringKey("warsh")
  fun provideWarshPageSet(): PageProvider {
    return WarshPageProvider()
  }

  @JvmStatic
  @Provides
  @ElementsIntoSet
  fun provideImageDrawHelpers(): Set<ImageDrawHelper> {
    return setOf(
      AyahMarkerDrawer(AyahMarkerDrawable(0x794c0000, 0x306d3434)),
        SuraHeaderDrawer(R.drawable.chapter_hdr, 0xff4c0000.toInt())
    )
  }

  @JvmStatic
  @Provides
  fun provideLocalDataUpgrade(warshUpgrade: WarshUpgrade): LocalDataUpgrade = warshUpgrade

  @JvmStatic
  @Provides
  fun providePreferencesUpgrade(
    warshPreferencesUpgrade: WarshPreferencesUpgrade
  ): PreferencesUpgrade = warshPreferencesUpgrade

  @JvmStatic
  @Provides
  fun provideAyahMapper(madaniToKufiMapper: MadaniToKufiMapper): AyahMapper = madaniToKufiMapper
}
