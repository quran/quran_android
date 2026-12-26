package com.quran.labs.androidquran.common.search

import com.google.common.truth.Truth.assertThat
import com.quran.common.search.NoteTextIndex
import com.quran.common.search.NoteTextQuery
import com.quran.common.search.foldNoteTextForSearch
import org.junit.Test

class NoteTextSearchTest {
  @Test
  fun `a substring ignores case and composed or combining accents`() {
    val text = foldNoteTextForSearch("Read Ṣabr and CAFE\u0301 today")
    assertThat(NoteTextQuery("SABR and café").matches(text)).isTrue()
    assertThat(NoteTextQuery("sa\u0323br").matches(text)).isTrue()
  }

  @Test
  fun `Arabic vowel marks tatweel and carrier variants fold alike`() {
    assertThat(foldNoteTextForSearch("ٱلرَّحْمَـٰنِ آمَنَ إِيمَان أَجْر")).isEqualTo("الرحمن امن ايمان اجر")
    assertThat(foldNoteTextForSearch("مُؤۡمِن سُئِلَ على کی")).isEqualTo("مومن سيل علي كي")
    assertThat(foldNoteTextForSearch("آ أ إ ؤ ئ")).isEqualTo("ا ا ا و ي")
  }

  @Test
  fun `Turkish dotted and dotless letters match in either case`() {
    for (query in listOf("ışık", "Işık", "IŞIK", "isik")) {
      assertThat(NoteTextQuery(query).matches(foldNoteTextForSearch("Işık ve iman"))).isTrue()
    }
    assertThat(NoteTextQuery("iman").matches(foldNoteTextForSearch("İMAN"))).isTrue()
  }

  @Test
  fun `Urdu and Persian letters match with a composed or separate hamza`() {
    for ((composed, separate) in listOf("حلقۂ ذکر" to "حلقہ\u0654 ذکر", "مجموعۀ" to "مجموعە\u0654", "ۓ" to "ے\u0654")) {
      assertThat(foldNoteTextForSearch(composed)).isEqualTo(foldNoteTextForSearch(separate))
    }
  }

  @Test
  fun `a line break matches a space and a final sigma its capital`() {
    assertThat(NoteTextQuery("patience and").matches(foldNoteTextForSearch("Patience\nand gratitude"))).isTrue()
    assertThat(NoteTextQuery("ΘΕΟΣ").matches(foldNoteTextForSearch("Ο Θεός"))).isTrue()
  }

  @Test
  fun `invisible joiners and direction marks are ignored`() {
    val text = foldNoteTextForSearch("یادداشت\u200cهای \u200fمن")
    assertThat(NoteTextQuery("یادداشتهای من").matches(text)).isTrue()
    assertThat(NoteTextQuery("\u202bیادداشت\u200cهای\u202c").matches(text)).isTrue()
  }

  @Test
  fun `ta marbuta and ha match in either direction`() {
    assertThat(NoteTextQuery("رحمه").matches(foldNoteTextForSearch("رَحْمَةٌ واسعة"))).isTrue()
    assertThat(NoteTextQuery("رحمة").matches(foldNoteTextForSearch("رحمه واسعه"))).isTrue()
    assertThat(NoteTextIndex("رَحْمَةٌ واسعة").matchRanges(NoteTextQuery("رحمه"))).containsExactly(0..7)
  }

  @Test
  fun `other Arabic script letters and punctuation remain distinct`() {
    val letters = "ء ه ت پ چ ژ گ ے ٹ ڈ ڑ ھ ں ہ ە ۆ ۇ ۈ ڭ نۇھ،"
    assertThat(foldNoteTextForSearch(letters)).isEqualTo(letters)
    assertThat(NoteTextQuery("نه").matches(foldNoteTextForSearch("نۇھ"))).isFalse()
  }

  @Test
  fun `vowel signs in other scripts are significant`() {
    assertThat(foldNoteTextForSearch("कुल কুল กิน")).isEqualTo("कुल কুল กิน")
    assertThat(NoteTextQuery("कल").matches(foldNoteTextForSearch("कुल"))).isFalse()
  }

  @Test
  fun `emphasis disappears but punctuation and internal spaces matter`() {
    val text = foldNoteTextForSearch("**sabr** and _shukr_,  today!")
    assertThat(NoteTextQuery("sabr and shukr").matches(text)).isTrue()
    assertThat(NoteTextQuery("_SHUKR_,  to").matches(text)).isTrue()
    for (query in listOf("sabrand", "shukr  today", "shukr, today", "today?")) {
      assertThat(NoteTextQuery(query).matches(text)).isFalse()
    }
  }

  @Test
  fun `a query folded to nothing never matches`() {
    val text = NoteTextIndex("text")
    for (query in listOf("", "   ", "**_ـ", "َّ", "\u0301")) {
      assertThat(NoteTextQuery(query).matches("text")).isFalse()
      assertThat(text.matchRanges(NoteTextQuery(query))).isEmpty()
    }
  }

  @Test
  fun `first match covers the original letters and marks after dropped emphasis`() {
    val text = NoteTextIndex("وَ**صَبْرٌ** وصبر")
    assertThat(text.firstMatchRange(NoteTextQuery("صبر"))).isEqualTo(4..9)
    assertThat(text.firstMatchRange(NoteTextQuery("شكر"))).isNull()
    assertThat(text.firstMatchRange(NoteTextQuery("ـَ"))).isNull()
  }

  @Test
  fun `original ranges include composed and combining accents through the end of the text`() {
    val text = NoteTextIndex("🌙 **Café** CAFE\u0301")
    assertThat(text.matchRanges(NoteTextQuery("café"))).containsExactly(5..8, 12..16).inOrder()
  }

  @Test
  fun `a match starts at its first letter and keeps its vowels and trailing tatweel`() {
    val text = NoteTextIndex("وَصَـبْرٌّـ!")
    assertThat(text.matchRanges(NoteTextQuery("صبر"))).containsExactly(2..10)
    assertThat(text.matchRanges(NoteTextQuery("ب"))).containsExactly(5..6)
    assertThat(text.matchRanges(NoteTextQuery("و"))).containsExactly(0..1)
  }

  @Test
  fun `a match keeps the vowel sign of its last letter in other scripts`() {
    assertThat(NoteTextIndex("किताब").matchRanges(NoteTextQuery("कित"))).containsExactly(0..3)
    assertThat(NoteTextIndex("কিতাব").matchRanges(NoteTextQuery("কিত"))).containsExactly(0..3)
  }

  @Test
  fun `matches are non-overlapping and exclude adjacent direction marks and emphasis`() {
    val text = NoteTextIndex("\u200fAaA_aA\u200e")
    assertThat(text.matchRanges(NoteTextQuery("aa"))).containsExactly(1..2, 3..5).inOrder()
    assertThat(text.matchRanges(NoteTextQuery("b"))).isEmpty()
  }
}
