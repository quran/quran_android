package com.quran.labs.androidquran.hybrid.hub

import android.content.Context
import android.os.Build
import android.util.SparseArray
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.util.QuranUtils
import java.text.NumberFormat
import java.util.Locale

object HybridNumberFormatter {

  private class LocaleNumberFormatHolder {
    var locale: Locale? = null
    var format: NumberFormat? = null
  }

  private val threadLocalNumberFormat = object : ThreadLocal<LocaleNumberFormatHolder>() {
    override fun initialValue(): LocaleNumberFormatHolder = LocaleNumberFormatHolder()
  }

  private class MetaCacheState(
    val resourcesId: Int,
    val configLocaleTags: String,
    val defaultLocaleTag: String,
    val makkiLabel: String,
    val madaniLabel: String,
    val templatePrefix: String,
    val templateMid: String,
    val templateSuffix: String,
    val swapArgs: Boolean,
    val entries: SparseArray<String> = SparseArray(128)
  )

  @Volatile
  private var metaCacheState: MetaCacheState? = null

  fun formatNumber(value: Int, locale: Locale? = null): String {
    if (locale == null) {
      return QuranUtils.getLocalizedNumber(value)
    }
    val holder = threadLocalNumberFormat.get()!!
    val fmt = if (holder.locale == locale && holder.format != null) {
      holder.format!!
    } else {
      NumberFormat.getIntegerInstance(locale).apply {
        isGroupingUsed = false
      }.also {
        holder.locale = locale
        holder.format = it
      }
    }
    return fmt.format(value)
  }

  fun formatPercent(percent: Int, locale: Locale? = null): String {
    val clamped = percent.coerceIn(0, 100)
    val resolvedLocale = locale ?: QuranUtils.getCurrentLocale()
    val digits = formatNumber(clamped, locale)
    val suffix = if (resolvedLocale.language == "ar") "٪" else "%"
    return digits + suffix
  }

  fun formatSurahMeta(context: Context, isMakki: Boolean, ayahCount: Int): String {
    val state = getOrCreateMetaCache(context)
    val cacheKey = (ayahCount shl 1) or (if (isMakki) 1 else 0)
    synchronized(state) {
      state.entries.get(cacheKey)?.let { return it }
    }
    val origin = if (isMakki) state.makkiLabel else state.madaniLabel
    val verses = context.resources.getQuantityString(
      R.plurals.verses,
      ayahCount,
      QuranUtils.getLocalizedNumber(ayahCount)
    )
    val formatted = if (state.swapArgs) {
      state.templatePrefix + verses + state.templateMid + origin + state.templateSuffix
    } else {
      state.templatePrefix + origin + state.templateMid + verses + state.templateSuffix
    }
    synchronized(state) {
      state.entries.put(cacheKey, formatted)
    }
    return formatted
  }

  private fun getOrCreateMetaCache(context: Context): MetaCacheState {
    val resources = context.resources
    val resId = System.identityHashCode(resources)
    val configLocaleTags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
      resources.configuration.locales.toLanguageTags()
    } else {
      @Suppress("DEPRECATION")
      resources.configuration.locale?.toLanguageTag().orEmpty()
    }
    val defaultLocaleTag = QuranUtils.getCurrentLocale().toLanguageTag()
    val existing = metaCacheState
    if (existing != null &&
      existing.resourcesId == resId &&
      existing.configLocaleTags == configLocaleTags &&
      existing.defaultLocaleTag == defaultLocaleTag
    ) {
      return existing
    }
    val s1 = "\u0001"
    val s2 = "\u0002"
    val rendered = context.getString(R.string.hybrid_hub_sura_meta_format, s1, s2)
    val idx1 = rendered.indexOf(s1)
    val idx2 = rendered.indexOf(s2)
    val swapArgs: Boolean
    val prefix: String
    val mid: String
    val suffix: String
    if (idx1 >= 0 && idx2 >= 0) {
      if (idx1 < idx2) {
        swapArgs = false
        prefix = rendered.substring(0, idx1)
        mid = rendered.substring(idx1 + 1, idx2)
        suffix = rendered.substring(idx2 + 1)
      } else {
        swapArgs = true
        prefix = rendered.substring(0, idx2)
        mid = rendered.substring(idx2 + 1, idx1)
        suffix = rendered.substring(idx1 + 1)
      }
    } else {
      swapArgs = false
      prefix = ""
      mid = " — "
      suffix = ""
    }
    val created = MetaCacheState(
      resourcesId = resId,
      configLocaleTags = configLocaleTags,
      defaultLocaleTag = defaultLocaleTag,
      makkiLabel = context.getString(R.string.makki),
      madaniLabel = context.getString(R.string.madani),
      templatePrefix = prefix,
      templateMid = mid,
      templateSuffix = suffix,
      swapArgs = swapArgs
    )
    metaCacheState = created
    return created
  }
}
