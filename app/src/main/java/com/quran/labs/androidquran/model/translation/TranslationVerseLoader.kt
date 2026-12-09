package com.quran.labs.androidquran.model.translation

import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.SuraAyahIterator
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.database.TranslationsDBAdapter
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.TranslationModel
import com.quran.mobile.translation.verse.TranslationVerseResult
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Inject
class TranslationVerseLoader(
  private val translationModel: TranslationModel,
  private val translationsAdapter: TranslationsDBAdapter,
  private val translationUtil: TranslationUtil,
  private val quranInfo: QuranInfo
) {
  /**
   * Loads translations in display order, falling back to all installed translations if none of
   * [activeFilenames] are installed. Each ayah only lists the translations that have text for it.
   */
  suspend fun load(
    verseRange: VerseRange,
    activeFilenames: Collection<String>,
    includeArabic: Boolean
  ): TranslationVerseResult {
    return withContext(Dispatchers.IO) {
      val installed = translationsAdapter.getTranslations().first().sortedBy { it.displayOrder }
      val translations = installed.filter { it.filename in activeFilenames }.ifEmpty { installed }
      val translationReads = translations.map { translation ->
        async {
          translation to readTextsOrEmpty {
            val texts = translationModel.getTranslationFromDatabase(verseRange, translation.filename)
            ensureProperTranslations(verseRange, texts)
          }
        }
      }
      val arabic = if (includeArabic) {
        readTextsOrEmpty { translationModel.getArabicFromDatabase(verseRange) }
      } else {
        emptyList()
      }

      TranslationVerseResult(translations, combineAyahData(verseRange, arabic, translationReads.awaitAll()))
    }
  }

  private suspend fun readTextsOrEmpty(read: suspend () -> List<QuranText>): List<QuranText> {
    return try {
      read()
    } catch (exception: CancellationException) {
      throw exception
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun combineAyahData(
    verseRange: VerseRange,
    arabic: List<QuranText>,
    translationReads: List<Pair<LocalTranslation, List<QuranText>>>
  ): List<QuranAyahInfo> {
    val verses = if (arabic.isEmpty()) verseRange.versesInRange else arabic.size
    return (0 until verses).mapNotNull { index ->
      val arabicText = arabic.getOrNull(index)
      val element = translationReads.asReversed().firstNotNullOfOrNull { (_, texts) -> texts.getOrNull(index) }
        ?: arabicText
        ?: return@mapNotNull null
      val ayahTranslations = translationReads.mapNotNull { (translation, texts) ->
        texts.getOrNull(index)
          ?.let { toAyahTranslation(translation, it) }
          ?.takeIf { it.text.isNotEmpty() }
      }
      QuranAyahInfo(
        element.sura,
        element.ayah,
        arabicText?.text,
        ayahTranslations,
        quranInfo.getAyahId(element.sura, element.ayah)
      )
    }
  }

  private fun toAyahTranslation(translation: LocalTranslation, quranText: QuranText): AyahTranslation {
    return if (translation.minimumVersion >= TranslationUtil.MINIMUM_PROCESSING_VERSION) {
      translationUtil.parseTranslationText(quranText, translation)
    } else {
      AyahTranslation(translation, quranText.text)
    }
  }

  /**
   * Ensures that the list of translations is valid
   * In this case, valid means that the number of verses that we have translations for is either
   * the same as the verse range, or that it's 0 (i.e. due to an error querying the database). If
   * the list has a non-zero length that is less than what the verseRange says, it adds empty
   * entries for those.
   *
   * @param verseRange the range of verses we're trying to get
   * @param inputTexts the data we got back from the database
   * @return a list of QuranText with a length of either 0 or the verse range
   */
  private fun ensureProperTranslations(
    verseRange: VerseRange,
    inputTexts: List<QuranText>
  ): List<QuranText> {
    val expectedVerses = verseRange.versesInRange
    val textSize = inputTexts.size

    val texts = inputTexts.toMutableList()
    if (textSize == 0 || textSize == expectedVerses) {
      return texts
    }

    // missing some entries for some ayat - this is a workaround for bad data in some databases
    // ex. ibn katheer is missing 3 records, 1 in each of suras 5, 17, and 87.
    val start =
      SuraAyah(verseRange.startSura, verseRange.startAyah)
    val end =
      SuraAyah(verseRange.endingSura, verseRange.endingAyah)
    val iterator = SuraAyahIterator(quranInfo, start, end)

    var i = 0
    while (iterator.next()) {
      val item = if (texts.size > i) texts[i] else null
      if (item == null || item.sura != iterator.sura || item.ayah != iterator.ayah) {
        texts.add(i, QuranText(iterator.sura, iterator.ayah, ""))
      }
      i++
    }
    return texts
  }
}
