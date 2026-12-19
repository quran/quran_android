package com.quran.page.common.data

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.AR_BASMALLAH
import com.quran.data.model.QuranText
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

class ArabicVerseFormatterTest {
  private val numbers = NumberFormat.getIntegerInstance(Locale.US)

  @Test
  fun joinedTextDefaultsToArabicIndicDigitsAndOmitsTheReference() {
    val verses = listOf(QuranText(2, 286, " الأخيرة "), QuranText(3, 1, "$AR_BASMALLAH الم"))
    assertThat(joinArabicVerses(verses)).isEqualTo("الأخيرة (٢٨٦) الم (١)")
  }

  @Test
  fun singleAyahTextOmitsPrefixedBasmallahAndInlineNumber() {
    val text = formatArabicVerses(listOf(QuranText(2, 1, " $AR_BASMALLAH الم ")), numbers) { "Surah $it" }
    assertThat(text).isEqualTo("{ الم }\n[Surah 2: 1]")
  }

  @Test
  fun sameSuraTextNumbersEachAyah() {
    val verses = listOf(QuranText(1, 1, AR_BASMALLAH), QuranText(1, 2, "الحمد لله رب العالمين"))
    val text = formatArabicVerses(verses, numbers) { "Surah $it" }
    assertThat(text).isEqualTo("{ $AR_BASMALLAH (1) الحمد لله رب العالمين (2) }\n[Surah 1: 1-2]")
  }

  @Test
  fun crossSuraTextNamesBothSurasAndRestartsNumbering() {
    val verses = listOf(QuranText(1, 7, "الأخيرة"), QuranText(2, 1, "$AR_BASMALLAH الم"))
    val text = formatArabicVerses(verses, numbers) { "Surah $it" }
    assertThat(text).isEqualTo("{ الأخيرة (7) الم (1) }\n[Surah 1: 7 - Surah 2: 1]")
  }
}
