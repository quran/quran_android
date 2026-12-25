package com.quran.data.core

const val AR_BASMALLAH = "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ"
const val AR_BASMALLAH_IN_TEXT = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَـٰنِ ٱلرَّحِیمِ"

// share_text has a shadda here for suras 95 and 97, as the suras before them end in a silent ba.
private val AR_BASMALLAH_WITH_SHADDA = AR_BASMALLAH_IN_TEXT.replaceFirst("ب", "ب\u0651")

private val basmallahSpellings = listOf(AR_BASMALLAH_IN_TEXT, AR_BASMALLAH_WITH_SHADDA, AR_BASMALLAH)

/** Removes the prefixed basmallah from a sura's opening ayah in the Arabic database. */
fun getAyahWithoutBasmallah(sura: Int, ayah: Int, ayahText: String): String {
  if (ayah != 1 || sura == 1 || sura == 9) return ayahText
  val basmallah = basmallahSpellings.firstOrNull { ayahText.startsWith(it) } ?: return ayahText
  return ayahText.drop(basmallah.length + 1)
}
