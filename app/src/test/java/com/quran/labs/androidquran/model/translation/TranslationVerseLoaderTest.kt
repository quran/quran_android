package com.quran.labs.androidquran.model.translation

import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.fakes.FakeTranslationModel
import com.quran.labs.androidquran.fakes.FakeTranslationsDBAdapter
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test

class TranslationVerseLoaderTest {
  private val model = FakeTranslationModel()
  private val installed = FakeTranslationsDBAdapter()
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val loader = TranslationVerseLoader(model, installed, TranslationUtil(quranInfo), quranInfo)
  private val range = VerseRange(1, 1, 1, 2, 2)
  private val first = LocalTranslation(id = 1, filename = "first.db", displayOrder = 0)
  private val second = LocalTranslation(id = 2, filename = "second.db", displayOrder = 1, minimumVersion = 5)

  @Test
  fun `loads selected translations and Arabic and parses supported metadata`() = runTest {
    installed.setTranslations(listOf(first, second))
    model.setArabicText(range, listOf(QuranText(1, 1, "Arabic"), QuranText(1, 2, "Arabic 2")))
    model.setTranslationText(range, second.filename, listOf(QuranText(1, 1, "See {ayah}")))

    val result = loader.load(range, setOf(second.filename, "absent.db"), includeArabic = true)

    assertThat(result.translations).containsExactly(second)
    val ayah = result.ayahInformation.first()
    assertThat(ayah.arabicText).isEqualTo("Arabic")
    assertThat(ayah.texts.single().localTranslationId).isEqualTo(2)
    assertThat(ayah.texts.single().ayat).containsExactly(4..9)
  }

  @Test
  fun `empty or obsolete selection falls back to all installed translations in display order`() = runTest {
    installed.setTranslations(listOf(second, first))
    model.setTranslationText(range, first.filename, listOf(QuranText(1, 2, "First")))
    model.setTranslationText(range, second.filename, listOf(QuranText(1, 1, "Second")))

    for (selection in listOf(emptySet(), setOf("removed.db"))) {
      val result = loader.load(range, selection, includeArabic = false)

      assertThat(result.translations).containsExactly(first, second).inOrder()
      val (ayah1, ayah2) = result.ayahInformation
      assertThat(ayah1.ayah).isEqualTo(1)
      assertThat(ayah2.ayah).isEqualTo(2)
      assertThat(ayah1.texts.map { it.text }).containsExactly("", "Second").inOrder()
      assertThat(ayah2.texts.map { it.text }).containsExactly("First", "").inOrder()
      assertThat(ayah1.arabicText).isNull()
    }
  }

  @Test
  fun `failed databases leave other translations readable and in the correct slots`() = runTest {
    installed.setTranslations(listOf(first, second))
    model.setArabicError(Exception("Arabic database failed"))
    model.setTranslationError(first.filename, Exception("Translation database failed"))
    model.setTranslationText(range, second.filename, listOf(QuranText(1, 1, "Readable")))

    val result = loader.load(range, emptySet(), includeArabic = true)

    val ayah = result.ayahInformation.first()
    assertThat(ayah.arabicText).isNull()
    assertThat(ayah.texts.map { it.localTranslationId }).containsExactly(1, 2).inOrder()
    assertThat(ayah.texts.map { it.text }).containsExactly("", "Readable").inOrder()
  }

  @Test
  fun `returns Arabic alone when there are no installed translations`() = runTest {
    model.setArabicText(range, listOf(QuranText(1, 1, "First"), QuranText(1, 2, "Second")))

    val result = loader.load(range, emptySet(), includeArabic = true)

    assertThat(result.ayahInformation.map { it.arabicText }).containsExactly("First", "Second").inOrder()
    assertThat(result.ayahInformation.first().texts).isEmpty()
  }

  @Test
  fun `no readable databases yields no ayahs`() = runTest {
    installed.addTranslation(first)
    model.setTranslationError(first.filename, Exception("Translation database failed"))

    assertThat(loader.load(range, emptySet(), includeArabic = false).ayahInformation).isEmpty()
  }

  @Test
  fun `cancelling the load cancels an in-flight translation read`() = runTest {
    installed.addTranslation(first)
    val started = CompletableDeferred<Unit>()
    val finished = CompletableDeferred<Unit>()
    val release = CompletableDeferred<Unit>()
    val waitingModel = object : TranslationModel by model {
      override suspend fun getTranslationFromDatabase(verses: VerseRange, db: String): List<QuranText> {
        started.complete(Unit)
        try {
          release.await()
          return emptyList()
        } finally {
          finished.complete(Unit)
        }
      }
    }
    val loader = TranslationVerseLoader(waitingModel, installed, TranslationUtil(quranInfo), quranInfo)

    val load = launch { loader.load(range, emptySet(), includeArabic = false) }
    try {
      started.await()
      load.cancelAndJoin()
      assertThat(finished.isCompleted).isTrue()
    } finally {
      release.complete(Unit)
    }
  }
}
