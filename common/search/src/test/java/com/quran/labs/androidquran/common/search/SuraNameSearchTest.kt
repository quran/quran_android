package com.quran.labs.androidquran.common.search

import com.google.common.truth.Truth.assertThat
import com.quran.common.search.findSurasByName
import org.junit.Test

class SuraNameSearchTest {
  private val names = listOf(
    listOf("Al-Fātihah", "Al-Baqarah", "Āli-ʿImrān", "An-Nisāʾ"),
    listOf("الفَاتِحَةِ", "البَقَرَةِ", "آلِ عِمۡرَانَ", "النِّسَاءِ")
  )

  @Test
  fun `matches Latin names regardless of case accents or separators`() {
    for (query in listOf("fatih", "FĀTIH", "al fatihah", "Al-Fatihah")) {
      assertThat(findSurasByName(query, names)).containsExactly(1)
    }
    assertThat(findSurasByName("ali imran", names)).containsExactly(3)
    assertThat(findSurasByName("an nisa", names)).containsExactly(4)
  }

  @Test
  fun `matches Arabic without vowel marks and with normalized alifs`() {
    assertThat(findSurasByName("البقرة", names)).containsExactly(2)
    assertThat(findSurasByName("بَقَرَة", names)).containsExactly(2)
    assertThat(findSurasByName("البقره", names)).containsExactly(2)
    assertThat(findSurasByName("البقره", names, exactMatch = true)).containsExactly(2)
    assertThat(findSurasByName("البقرة", listOf(listOf("البقره")))).containsExactly(1)
    assertThat(findSurasByName("آل عمران", names)).containsExactly(3)
    assertThat(findSurasByName("الشورا", listOf(listOf("الشُّورَىٰ")))).containsExactly(1)
    assertThat(findSurasByName("مومنون", listOf(listOf("المُؤْمِنُونَ")))).containsExactly(1)
  }

  @Test
  fun `keeps Uyghur letters when normalizing RTL names`() {
    val uyghurNames = listOf(listOf("نىسا", "نۇھ", "ناس"))
    assertThat(findSurasByName("نۇھ", uyghurNames)).containsExactly(2)
  }

  @Test
  fun `short names are searchable`() {
    assertThat(findSurasByName("طه", listOf(listOf("طه")))).containsExactly(1)
    assertThat(findSurasByName("ق", listOf(listOf("قٓ")))).containsExactly(1)
  }

  @Test
  fun `empty and punctuation only queries do not match every sura`() {
    for (query in listOf("", "  ", "-'", "َ")) {
      assertThat(findSurasByName(query, names)).isEmpty()
      assertThat(findSurasByName(query, names, exactMatch = true)).isEmpty()
    }
    assertThat(findSurasByName("no match", names)).isEmpty()
  }

  @Test
  fun `matches are deduplicated and returned in Quran order across languages`() {
    val localizedNames = listOf("Фатиха", "Бакара", "Имран", "Ниса")
    assertThat(findSurasByName("БАКАРА", names + listOf(localizedNames))).containsExactly(2)
    assertThat(findSurasByName("a", names + names)).containsExactly(1, 2, 3, 4).inOrder()
  }

  @Test
  fun `exact matches distinguish complete normalized names from substrings`() {
    val overlappingNames = listOf(
      listOf("Al-Aḥqāf", "Qāf", "An-Naṣr", "An-Nās"),
      listOf("الأحقاف", "قٓ", "النصر", "الناس"),
    )

    for (query in listOf(" QĀF ", "ق")) {
      assertThat(findSurasByName(query, overlappingNames)).containsExactly(1, 2).inOrder()
      assertThat(findSurasByName(query, overlappingNames, exactMatch = true)).containsExactly(2)
    }
    assertThat(findSurasByName("an nas", overlappingNames)).containsExactly(3, 4).inOrder()
    assertThat(findSurasByName("an nas", overlappingNames, exactMatch = true)).containsExactly(4)
  }

  @Test
  fun `exact matching rejects partial names and deduplicates matching languages`() {
    assertThat(findSurasByName("fatih", names, exactMatch = true)).isEmpty()
    assertThat(findSurasByName("al fatihah", names + names, exactMatch = true)).containsExactly(1)
  }

  @Test
  fun `keeps Indic vowel signs so Bengali names stay distinct`() {
    val bengaliNames = listOf(listOf("আল-ফাতিহা", "আল-বাকারা", "আলে ইমরান"))
    assertThat(findSurasByName("ফাতিহা", bengaliNames)).containsExactly(1)
    // Indic punctuation such as the danda is still ignored.
    assertThat(findSurasByName("আল-ফাতিহা।", bengaliNames)).containsExactly(1)
    assertThat(findSurasByName("Al-Fatihah।", names)).containsExactly(1)
    assertThat(findSurasByName("বাকারা", bengaliNames, exactMatch = true)).isEmpty()
    assertThat(findSurasByName("আল-বাকারা", bengaliNames, exactMatch = true)).containsExactly(2)
  }
}
