package com.quran.data.core

const val AR_BASMALLAH = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
const val AR_BASMALLAH_IN_TEXT = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَـٰنِ ٱلرَّحِیمِ"

/** Removes the prefixed basmallah from a sura's opening ayah in the Arabic database. */
fun getAyahWithoutBasmallah(sura: Int, ayah: Int, ayahText: String): String {
  if (ayah != 1 || sura == 1 || sura == 9) return ayahText
  return when {
    ayahText.startsWith(AR_BASMALLAH_IN_TEXT) -> ayahText.drop(AR_BASMALLAH_IN_TEXT.length + 1)
    ayahText.startsWith(AR_BASMALLAH) -> ayahText.drop(AR_BASMALLAH.length + 1)
    else -> ayahText
  }
}
