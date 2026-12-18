package com.quran.mobile.feature.share

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.AR_BASMALLAH
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

class AyahShareFormatterTest {
  private val numbers = NumberFormat.getIntegerInstance(Locale.US)

  @Test
  fun singleAyahLinkHasNoRange() {
    val link = buildAyahLink(SuraAyah(2, 1), SuraAyah(2, 1), 286, "Surah Al-Baqarah", numbers)
    assertThat(link).isEqualTo(AyahLink("https://mobile.quran.app/2/1", "Surah Al-Baqarah: 1"))
  }

  @Test
  fun sameSuraLinkLocalizesOnlyThePreview() {
    val link = buildAyahLink(
      SuraAyah(2, 3), SuraAyah(2, 5), 286, "سورة البقرة",
      NumberFormat.getIntegerInstance(Locale.forLanguageTag("ar-u-nu-arab"))
    )
    assertThat(link).isEqualTo(AyahLink("https://quran.com/2/3-5", "سورة البقرة: ٣-٥"))
  }

  @Test
  fun crossSuraLinkEndsAtLastAyahOfFirstSura() {
    val link = buildAyahLink(SuraAyah(1, 6), SuraAyah(2, 2), 7, "Surah Al-Fatihah", numbers)
    assertThat(link).isEqualTo(AyahLink("https://quran.com/1/6-7", "Surah Al-Fatihah: 6-7"))
  }

  @Test
  fun crossSuraLinkStartingAtLastAyahHasNoRange() {
    val link = buildAyahLink(SuraAyah(1, 7), SuraAyah(2, 1), 7, "Surah Al-Fatihah", numbers)
    assertThat(link).isEqualTo(AyahLink("https://mobile.quran.app/1/7", "Surah Al-Fatihah: 7"))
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

  private val translations = listOf(
    AyahTranslation(LocalTranslation(filename = "en", translator = "First"), "A[[x]] B[[y]]", footnotes = listOf(1..5, 8..12)),
    AyahTranslation(LocalTranslation(filename = "fr", translatorForeign = "Second"), "C")
  )

  @Test
  fun translatedAyahKeepsTheReferenceAndTranslationOrderWithoutFootnotes() {
    val ayah = QuranAyahInfo(2, 1, "$AR_BASMALLAH الم", translations, 8)
    val text = formatTranslatedAyah(ayah, "Surah Al-Baqarah: 1")
    assertThat(text).isEqualTo("{ الم }\n[Surah Al-Baqarah: 1]\n\nFirst:\nA B\n\nSecond:\nC")
  }

  @Test
  fun translationsWithoutArabicKeepTheTrailingReference() {
    val ayah = QuranAyahInfo(2, 1, null, translations, 8)
    val text = formatTranslatedAyah(ayah, "Surah Al-Baqarah, Ayah 1")
    assertThat(text).isEqualTo("\n\nFirst:\nA B\n\nSecond:\nC\n-Surah Al-Baqarah, Ayah 1")
  }
}
