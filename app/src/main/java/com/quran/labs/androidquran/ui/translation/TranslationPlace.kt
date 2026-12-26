package com.quran.labs.androidquran.ui.translation

import android.os.Bundle
import com.quran.data.model.SuraAyah

/** Where the reader is in a translation: an ayah, and which of its rows. */
data class TranslationPlace(val suraAyah: SuraAyah, val row: Int)

// saved as numbers, since an app update can rename the class
fun Bundle.putPlace(key: String, place: TranslationPlace?) =
  putIntArray(key, place?.let { intArrayOf(it.suraAyah.sura, it.suraAyah.ayah, it.row) })

fun Bundle.getPlace(key: String): TranslationPlace? =
  getIntArray(key)?.let { (sura, ayah, row) -> TranslationPlace(SuraAyah(sura, ayah), row) }
