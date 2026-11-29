package com.quran.labs.androidquran.model.translation

import com.quran.data.core.QuranInfo
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.SuraAyahIterator
import com.quran.data.model.VerseRange
import com.quran.labs.androidquran.common.QuranAyahInfo
import com.quran.labs.androidquran.common.TranslationMetadata
import com.quran.labs.androidquran.database.TranslationsDBAdapter
import com.quran.labs.androidquran.util.TranslationUtil
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.TranslationModel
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
  data class Result(
    val translations: List<LocalTranslation>,
    val ayahInformation: List<QuranAyahInfo>
  )

  /**
   * Loads translations in display order, falling back to all installed translations if none of
   * [activeFilenames] are installed. Each ayah's texts use the same order as the result's translations.
   */
  suspend fun load(verseRange: VerseRange, activeFilenames: Collection<String>, includeArabic: Boolean): Result {
    return withContext(Dispatchers.IO) {
      val installed = translationsAdapter.getTranslations().first().sortedBy { it.displayOrder }
      val translations = installed.filter { it.filename in activeFilenames }.ifEmpty { installed }
      val translationReads = translations.map { translation ->
        async {
          readTextsOrEmpty {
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

      val ayahs = combineAyahData(verseRange, arabic, translationReads.awaitAll(), translations)
      Result(translations, ayahs)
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
    texts: List<List<QuranText>>,
    translationInfo: List<LocalTranslation>
  ): List<QuranAyahInfo> {
    val arabicSize = arabic.size
    val translationCount = texts.size

    return when {
      translationCount > 0 -> {
        val result = ArrayList<QuranAyahInfo>()
        val verses = if (arabicSize == 0) verseRange.versesInRange else arabicSize
        for (i in 0 until verses) {
          val quranTexts = texts.map { if (it.size > i) it[i] else null }
          val arabicQuranText = if (arabicSize == 0) null else arabic[i]
          val element = quranTexts.findLast { it != null } ?: arabicQuranText

          if (element != null) {
            // replace with "" when a translation doesn't load to keep translations aligned
            val ayahTranslations = quranTexts.mapIndexed { index: Int, quranText: QuranText? ->
              val translation = translationInfo[index]
              val translationId = translation.id.toInt()
              val shouldProcess =
                  translation.minimumVersion >= TranslationUtil.MINIMUM_PROCESSING_VERSION
              val text = quranText ?: QuranText(element.sura, element.ayah, "")
              if (shouldProcess) {
                translationUtil.parseTranslationText(text, translationId)
              } else {
                TranslationMetadata(element.sura, element.ayah, text.text, translationId)
              }
            }

            result.add(
                QuranAyahInfo(element.sura, element.ayah, arabicQuranText?.text, ayahTranslations,
                    quranInfo.getAyahId(element.sura, element.ayah)))
          }
        }
        result
      }
      arabicSize > 0 -> arabic.map {
        QuranAyahInfo(it.sura, it.ayah, it.text, emptyList(),
            quranInfo.getAyahId(it.sura, it.ayah)) }
      else -> emptyList()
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
