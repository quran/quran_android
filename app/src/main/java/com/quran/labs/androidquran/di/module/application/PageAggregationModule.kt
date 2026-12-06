package com.quran.labs.androidquran.di.module.application

import com.quran.data.constant.DependencyInjectionConstants
import com.quran.data.di.AppScope
import com.quran.data.source.PageProvider
import com.quran.data.source.QuranDataSource
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Named
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.Provides
import dev.zacsweers.metro.SingleIn

/**
 * Caches the active [PageProvider] and [QuranDataSource] keyed by [pageType] and resolves
 * [PageProvider] map entries lazily via [Provider] so unused mushaf providers are never
 * class-loaded or instantiated on cold start or reader open.
 */
@SingleIn(AppScope::class)
class PageProviderCache @Inject constructor(
  private val providers: Map<@JvmSuppressWildcards String, @JvmSuppressWildcards Provider<PageProvider>>
) {
  private class CachedEntry(
    val pageType: String,
    val provider: PageProvider,
    val dataSource: QuranDataSource
  )

  @Volatile
  private var cached: CachedEntry? = null

  fun getProvider(pageType: String): PageProvider = getEntry(pageType).provider

  fun getDataSource(pageType: String): QuranDataSource = getEntry(pageType).dataSource

  private fun getEntry(pageType: String): CachedEntry {
    val current = cached
    if (current != null && current.pageType == pageType) {
      return current
    }
    val provider = providers[pageType]!!()
    val entry = CachedEntry(pageType, provider, provider.getDataSource())
    cached = entry
    return entry
  }
}

@BindingContainer
object PageAggregationModule {

  @Provides
  fun provideQuranPageProvider(
    cache: PageProviderCache,
    @Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE) pageType: String
  ): PageProvider {
    return cache.getProvider(pageType)
  }

  @Provides
  fun provideQuranDataSource(
    cache: PageProviderCache,
    @Named(DependencyInjectionConstants.CURRENT_PAGE_TYPE) pageType: String
  ): QuranDataSource {
    return cache.getDataSource(pageType)
  }
}
