package com.quran.labs.androidquran.data

import android.content.Context
import android.text.TextUtils
import androidx.annotation.StringRes
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.SuraAyahIterator
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.Inject
import timber.log.Timber
import com.quran.mobile.common.ui.core.R as UiCoreR

class QuranDisplayData @Inject constructor(private val quranInfo: QuranInfo): QuranNaming, QuranDisplayInterface {

  /**
   * Get localized sura name from resources
   *
   * @param context    Application context
   * @param sura       Sura number (1~114)
   * @param wantPrefix Whether or not to show prefix "Sura"
   * @return Compiled sura name without translations
   */
  override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean): String {
    return getSuraName(context, sura, wantPrefix, false)
  }

  override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean): String {
    val name = getSuraName(context, sura, wantPrefix)
    val prefix = QuranUtils.getLocalizedNumber(sura)
    return "$prefix. $name"
  }

  /**
   * Get localized sura name from resources
   *
   * @param context         Application context
   * @param sura            Sura number (1~114)
   * @param wantPrefix      Whether or not to show prefix "Sura"
   * @param wantTranslation Whether or not to show sura name translations
   * @return Compiled sura name based on provided arguments
   */
  fun getSuraName(
    context: Context, sura: Int, wantPrefix: Boolean, wantTranslation: Boolean
  ): String {
    if (sura < Constants.SURA_FIRST || sura > Constants.SURA_LAST) return ""

    val builder = StringBuilder()
    val suraNames = context.resources.getStringArray(UiCoreR.array.sura_names)
    if (wantPrefix) {
      builder.append(context.getString(R.string.quran_sura_title, suraNames[sura - 1]))
    } else {
      builder.append(suraNames[sura - 1])
    }
    if (wantTranslation) {
      val translation = context.resources.getStringArray(UiCoreR.array.sura_names_translation)[sura - 1]
      if (!TextUtils.isEmpty(translation)) {
        // Some sura names may not have translation
        builder.append(" (")
        builder.append(translation)
        builder.append(")")
      }
    }

    return builder.toString()
  }

  fun getSuraNameFromPage(context: Context, page: Int, wantTitle: Boolean): String {
    val sura = quranInfo.getSuraNumberFromPage(page)
    return if (sura > 0) getSuraName(context, sura, wantTitle, false) else ""
  }

  override fun getPageSubtitle(context: Context, ayah: SuraAyah): String {
    val page = quranInfo.validPageForAyah(ayah) ?: return getPageSubtitle(context, 1)
    // a juz' can start partway through a page
    val juz = quranInfo.getJuzFromSuraAyah(ayah.sura, ayah.ayah, quranInfo.getJuzForDisplayFromPage(page))
    return pageSubtitle(context, page, juz)
  }

  fun getPageSubtitle(context: Context, page: Int): String =
    pageSubtitle(context, page, quranInfo.getJuzForDisplayFromPage(page))

  private fun pageSubtitle(context: Context, page: Int, juz: Int): String {
    val description = context.getString(R.string.page_description)
    return String.format(description, QuranUtils.getLocalizedNumber(page), QuranUtils.getLocalizedNumber(juz))
  }

  fun getJuzDisplayStringForPage(context: Context, page: Int): String {
    val description = context.getString(R.string.juz2_description)
    return String.format(description,
      QuranUtils.getLocalizedNumber(quranInfo.getJuzForDisplayFromPage(page)))
  }

  fun getManzilForPage(context: Context, page: Int): String {
    val manzil = quranInfo.manzilForPage(page)
    return if (manzil > 0) {
      context.getString(R.string.comma) + ' ' + context.getString(R.string.manzil_description, QuranUtils.getLocalizedNumber(manzil))
    } else {
      ""
    }
  }

  override fun getSuraAyahString(context: Context, sura: Int, ayah: Int): String {
    return getSuraAyahString(context, sura, ayah, R.string.sura_ayah_notification_str)
  }

  override fun getSuraPageString(context: Context, page: Int): String {
    val suraName = getAllSuraNamesForPageString(context, page)
    val pageText = context.getString(R.string.quran_page) + ' ' + QuranUtils.getLocalizedNumber(page)
    return if (suraName.isEmpty()) pageText else "$suraName ($pageText)"
  }

  fun getSuraAyahString(context: Context, sura: Int, ayah: Int, @StringRes resource: Int): String {
    val suraName = getSuraName(context, sura, wantPrefix = false, wantTranslation = false)
    return context.getString(resource, suraName, ayah)
  }

  override fun getNotificationTitle(
    context: Context, minVerse: SuraAyah, maxVerse: SuraAyah, isGapless: Boolean
  ): String {
    val minSura = minVerse.sura
    var maxSura = maxVerse.sura

    val notificationTitle = getSuraName(context, minSura, wantPrefix = true, wantTranslation = false)
    if (isGapless) {
      // for gapless, don't show the ayah numbers since we're
      // downloading the entire sura(s).
      return if (minSura == maxSura) {
        notificationTitle
      } else {
        "$notificationTitle - " + getSuraName(
          context, maxSura, wantPrefix = true, wantTranslation = false
        )
      }
    }

    var maxAyah = maxVerse.ayah
    if (maxAyah == 0) {
      maxSura--
      maxAyah = quranInfo.getNumberOfAyahs(maxSura)
    }

    val minAyahText = QuranUtils.getLocalizedNumber(minVerse.ayah)
    val maxAyahText = QuranUtils.getLocalizedNumber(maxAyah)
    return notificationTitle.plus(
      if (minSura == maxSura) {
        if (minVerse.ayah == maxAyah) {
          " ($maxAyahText)"
        } else {
          " ($minAyahText-$maxAyahText)"
        }
      } else {
        " ($minAyahText) - " +
            getSuraName(context, maxSura, wantPrefix = true, wantTranslation = false) +
            " ($maxAyahText)"
      }
    )
  }

  fun getSuraListMetaString(context: Context, sura: Int): String {
    val info = context.getString(if (quranInfo.isMakki(sura)) R.string.makki else R.string.madani) + " - "

    val ayahs = quranInfo.getNumberOfAyahs(sura)
    return info + context.resources.getQuantityString(
      R.plurals.verses, ayahs,
      QuranUtils.getLocalizedNumber(ayahs))
  }

  fun safelyGetSuraOnPage(page: Int): Int {
    return if (!quranInfo.isValidPage(page)) {
      Timber.e(IllegalArgumentException("safelyGetSuraOnPage with page: $page"))
      quranInfo.getSuraOnPage(1)
    } else {
      quranInfo.getSuraOnPage(page)
    }
  }

  fun getAyahString(sura: Int, ayah: Int, context: Context): String {
    return getSuraName(context, sura, true) + " - " + context.getString(R.string.quran_ayah, ayah)
  }

  fun getAyahMetadata(sura: Int, ayah: Int, page: Int, context: Context): String {
    val juz = quranInfo.getJuzForDisplayFromPage(page)
    return context.getString(R.string.quran_ayah_details,
      getSuraName(context, sura, true),
      QuranUtils.getLocalizedNumber(ayah),
      QuranUtils.getLocalizedNumber(quranInfo.getJuzFromSuraAyah(sura, ayah, juz)))
  }

  fun getAllSuraNamesForPageString(context: Context, page: Int): String {
    return if (!quranInfo.isValidPage(page)) {
      ""
    } else {
      val bounds = quranInfo.getPageBounds(page)
      val suraNames = (bounds[0]..bounds[2]).joinToString(context.getString(R.string.comma) + ' ') {
        getSuraName(context, it, wantPrefix = false)
      }
      context.getString(R.string.quran_sura_title, suraNames)
    }
  }

  fun getAyahKeysOnPage(page: Int): Set<String> {
    val ayahKeys: MutableSet<String> = LinkedHashSet()
    val bounds = quranInfo.getPageBounds(page)
    val start = SuraAyah(bounds[0], bounds[1])
    val end = SuraAyah(bounds[2], bounds[3])

    val iterator = SuraAyahIterator(quranInfo, start, end)
    while (iterator.next()) {
      ayahKeys.add(iterator.sura.toString() + ":" + iterator.ayah.toString())
    }
    return ayahKeys
  }
}

internal fun QuranInfo.validPageForAyah(ayah: SuraAyah): Int? {
  if (ayah.ayah !in 1..getNumberOfAyahs(ayah.sura)) return null
  return getPageFromSuraAyah(ayah.sura, ayah.ayah).takeIf(::isValidPage)
}
