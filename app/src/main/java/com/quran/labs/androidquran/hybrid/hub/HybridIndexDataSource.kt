package com.quran.labs.androidquran.hybrid.hub

import android.content.Context
import android.os.Build
import com.quran.data.core.QuranConstants
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppScope
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.data.QuranFileConstants
import com.quran.labs.androidquran.presenter.data.JuzListPresenter
import com.quran.labs.androidquran.util.QuranSettings
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
class HybridIndexDataSource @Inject constructor(
  private val quranInfo: QuranInfo,
  private val quranDisplayData: QuranDisplayData,
  private val settings: QuranSettings,
  private val juzListPresenter: Provider<JuzListPresenter>
) {

  private data class SurasCacheKey(
    val locales: String,
    val wantPrefix: Boolean,
    val wantTranslation: Boolean
  )

  private data class QuarterListCacheKey(
    val locales: String,
    val wantPrefix: Boolean,
    val quartersSize: Int,
    val firstQuarter: String,
    val lastQuarter: String
  )

  @Volatile
  private var cachedSurasKey: SurasCacheKey? = null

  @Volatile
  private var cachedSuras: List<SuraIndexItem>? = null

  @Volatile
  private var cachedPartialSurasKey: SurasCacheKey? = null

  @Volatile
  private var cachedPartialSuras: List<SuraIndexItem>? = null

  @Volatile
  private var cachedJuzsKey: QuarterListCacheKey? = null

  @Volatile
  private var cachedJuzs: List<JuzIndexItem>? = null

  @Volatile
  private var cachedHizbsKey: QuarterListCacheKey? = null

  @Volatile
  private var cachedHizbs: List<HizbIndexItem>? = null

  private fun localeTags(context: Context): String {
    val config = context.resources.configuration
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      config.locales.toLanguageTags()
    } else {
      @Suppress("DEPRECATION")
      config.locale?.toLanguageTag().orEmpty()
    }
  }

  private fun currentCacheKey(context: Context): SurasCacheKey {
    return SurasCacheKey(
      locales = localeTags(context),
      wantPrefix = context.resources.getBoolean(R.bool.show_surat_prefix),
      wantTranslation = settings.isShowSuraTranslatedName
    )
  }

  private fun quarterCacheKey(
    context: Context,
    wantPrefix: Boolean,
    quarters: Array<String>
  ): QuarterListCacheKey {
    return QuarterListCacheKey(
      locales = localeTags(context),
      wantPrefix = wantPrefix,
      quartersSize = quarters.size,
      firstQuarter = quarters.firstOrNull().orEmpty(),
      lastQuarter = quarters.lastOrNull().orEmpty()
    )
  }

  fun getCachedSurasOrNull(context: Context): List<SuraIndexItem>? {
    val existing = cachedSuras ?: return null
    return if (cachedSurasKey == currentCacheKey(context)) existing else null
  }

  fun prewarmSuras(context: Context): List<SuraIndexItem> {
    return buildSuras(context)
  }

  fun buildSuras(context: Context): List<SuraIndexItem> {
    val key = currentCacheKey(context)
    if (cachedSurasKey == key) {
      cachedSuras?.let { return it }
    }
    val partial = if (cachedPartialSurasKey == key) cachedPartialSuras else null
    val built = if (partial != null && partial.isNotEmpty() && partial[0].sura == QuranConstants.FIRST_SURA) {
      val list = ArrayList<SuraIndexItem>(QuranConstants.LAST_SURA)
      list.addAll(partial)
      val nextStart = partial.size + 1
      if (nextStart <= QuranConstants.LAST_SURA) {
        appendSurasRange(
          out = list,
          context = context,
          startSura = nextStart,
          endSura = QuranConstants.LAST_SURA,
          wantPrefix = key.wantPrefix,
          wantTranslation = key.wantTranslation
        )
      }
      list
    } else {
      val list = ArrayList<SuraIndexItem>(QuranConstants.LAST_SURA)
      appendSurasRange(
        out = list,
        context = context,
        startSura = QuranConstants.FIRST_SURA,
        endSura = QuranConstants.LAST_SURA,
        wantPrefix = key.wantPrefix,
        wantTranslation = key.wantTranslation
      )
      list
    }
    cachedSurasKey = key
    cachedSuras = built
    return built
  }

  fun buildSurasRange(context: Context, startSura: Int, endSura: Int): List<SuraIndexItem> {
    val safeStart = startSura.coerceAtLeast(QuranConstants.FIRST_SURA)
    val safeEnd = endSura.coerceAtMost(QuranConstants.LAST_SURA)
    if (safeEnd < safeStart) return emptyList()
    val key = currentCacheKey(context)
    if (cachedSurasKey == key) {
      val full = cachedSuras
      if (full != null && full.size >= safeEnd) {
        return full.subList(safeStart - 1, safeEnd)
      }
    }
    val list = ArrayList<SuraIndexItem>(safeEnd - safeStart + 1)
    appendSurasRange(
      out = list,
      context = context,
      startSura = safeStart,
      endSura = safeEnd,
      wantPrefix = key.wantPrefix,
      wantTranslation = key.wantTranslation
    )
    if (safeStart == QuranConstants.FIRST_SURA && safeEnd < QuranConstants.LAST_SURA) {
      cachedPartialSurasKey = key
      cachedPartialSuras = list
    }
    return list
  }

  private fun appendSurasRange(
    out: ArrayList<SuraIndexItem>,
    context: Context,
    startSura: Int,
    endSura: Int,
    wantPrefix: Boolean,
    wantTranslation: Boolean
  ) {
    for (sura in startSura..endSura) {
      val startPage = quranInfo.getPageNumberForSura(sura)
      val juz = quranInfo.getJuzFromPage(startPage)
      val isMakki = quranInfo.isMakki(sura)
      val ayahCount = quranInfo.getNumberOfAyahs(sura)
      out.add(
        SuraIndexItem(
          sura = sura,
          name = quranDisplayData.getSuraName(
            context = context,
            sura = sura,
            wantPrefix = wantPrefix,
            wantTranslation = wantTranslation
          ),
          metaText = HybridNumberFormatter.formatSurahMeta(context, isMakki, ayahCount),
          startPage = startPage,
          juz = juz,
          isMakki = isMakki,
          ayahCount = ayahCount
        )
      )
    }
  }

  fun buildJuzs(context: Context, quarters: Array<String>): List<JuzIndexItem> {
    val wantPrefix = context.resources.getBoolean(R.bool.show_surat_prefix)
    val key = quarterCacheKey(context, wantPrefix, quarters)
    if (cachedJuzsKey == key) {
      cachedJuzs?.let { return it }
    }
    val list = ArrayList<JuzIndexItem>(QuranConstants.JUZ2_COUNT)
    for (juz in 1..QuranConstants.JUZ2_COUNT) {
      val quarterIndex = (juz - 1) * QUARTERS_PER_JUZ
      val startAyah = quranInfo.getQuarterByIndex(quarterIndex)
      val startPage = quranInfo.getStartingPageForJuz(juz)
      list.add(
        JuzIndexItem(
          juz = juz,
          title = quranDisplayData.getJuzDisplayString(context, juz),
          startSuraName = quranDisplayData.getSuraName(
            context = context,
            sura = startAyah.sura,
            wantPrefix = wantPrefix,
            wantTranslation = false
          ),
          startAyah = startAyah.ayah,
          startPage = startPage,
          previewText = quarters.getOrNull(quarterIndex)?.trim().orEmpty()
        )
      )
    }
    cachedJuzsKey = key
    cachedJuzs = list
    return list
  }

  fun buildHizbs(context: Context, quarters: Array<String>): List<HizbIndexItem> {
    val wantPrefix = context.resources.getBoolean(R.bool.show_surat_prefix)
    val key = quarterCacheKey(context, wantPrefix, quarters)
    if (cachedHizbsKey == key) {
      cachedHizbs?.let { return it }
    }
    val list = ArrayList<HizbIndexItem>(HIZB_COUNT)
    for (hizb in 1..HIZB_COUNT) {
      val quarterIndex = (hizb - 1) * QUARTERS_PER_HIZB
      val startAyah = quranInfo.getQuarterByIndex(quarterIndex)
      val startPage = quranInfo.getPageFromSuraAyah(startAyah.sura, startAyah.ayah)
      val juz = ((hizb - 1) / HIZBS_PER_JUZ) + 1
      list.add(
        HizbIndexItem(
          hizb = hizb,
          juz = juz,
          startSuraName = quranDisplayData.getSuraName(
            context = context,
            sura = startAyah.sura,
            wantPrefix = wantPrefix,
            wantTranslation = false
          ),
          startAyah = startAyah.ayah,
          startPage = startPage,
          previewText = quarters.getOrNull(quarterIndex)?.trim().orEmpty()
        )
      )
    }
    cachedHizbsKey = key
    cachedHizbs = list
    return list
  }

  fun loadResourceQuartersOrEmpty(context: Context): Array<String> {
    return if (QuranFileConstants.FETCH_QUARTER_NAMES_FROM_DATABASE) {
      emptyArray()
    } else {
      context.resources.getStringArray(R.array.quarter_prefix_array)
    }
  }

  suspend fun loadQuarterTexts(context: Context): Array<String> {
    return if (QuranFileConstants.FETCH_QUARTER_NAMES_FROM_DATABASE) {
      withContext(Dispatchers.IO) {
        runCatching { juzListPresenter().quarters().toTypedArray() }
          .getOrDefault(emptyArray())
      }
    } else {
      context.resources.getStringArray(R.array.quarter_prefix_array)
    }
  }

  companion object {
    const val HIZB_COUNT: Int = 60
    const val QUARTERS_PER_HIZB: Int = 4
    const val QUARTERS_PER_JUZ: Int = 8
    const val HIZBS_PER_JUZ: Int = 2
  }
}
