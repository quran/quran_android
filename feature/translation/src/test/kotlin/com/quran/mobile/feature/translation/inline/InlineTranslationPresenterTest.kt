package com.quran.mobile.feature.translation.inline

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.VerseRange
import com.quran.labs.test.FakeSettings
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.TranslationVerseResult
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class InlineTranslationPresenterTest {
  private val firstAyah = VerseRange(1, 1, 1, 1, 1)
  private val nextAyah = VerseRange(1, 2, 1, 2, 1)
  private val first = LocalTranslation(filename = "first.db")
  private val second = LocalTranslation(filename = "second.db")
  private val range = MutableStateFlow<VerseRange?>(firstAyah)
  private val catalog = MutableStateFlow(listOf(first, second))
  private val settings = FakeSettings().apply { setActiveTranslations(setOf(first.filename)) }

  private fun states(load: suspend (VerseRange, Set<String>) -> TranslationVerseResult) =
    InlineTranslationPresenter(range, catalog, settings, load).states()

  @Test
  fun changingRangeCancelsTheOldRead() = runTest {
    val started = CompletableDeferred<Unit>()
    val cancelled = CompletableDeferred<Unit>()
    states { requested, _ ->
      if (requested == firstAyah) {
        started.complete(Unit)
        try {
          awaitCancellation()
        } finally {
          cancelled.complete(Unit)
        }
      }
      result(requested, first)
    }.test {
      started.await()
      range.value = nextAyah
      awaitState { (it.body as? InlineTranslationBody.Verses)?.range == nextAyah }
      cancelled.await()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun changingTranslationsKeepsTheCurrentVersesUntilTheReloadFinishes() = runTest {
    val release = CompletableDeferred<Unit>()
    val original = result(firstAyah, first)
    val replacement = result(firstAyah, second)
    states { _, filenames ->
      if (second.filename in filenames) {
        release.await()
        replacement
      } else {
        original
      }
    }.test {
      val loaded = awaitState { it.verses() == original }
      loaded.onTranslationsSelected(setOf(second.filename))
      val pending = awaitState { it.activeFilenames == setOf(second.filename) }
      assertThat(pending.body).isSameInstanceAs(loaded.body)
      release.complete(Unit)
      awaitState { it.verses() == replacement }
      settings.setActiveTranslations(setOf(first.filename))
      awaitState { it.verses() == original }
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun installingAndRemovingTranslationsUpdatesAnOpenPanel() = runTest {
    catalog.value = emptyList()
    range.value = null
    states { requested, _ -> result(requested, first) }.test {
      awaitState { it.body == InlineTranslationBody.Empty }
      catalog.value = listOf(first)
      awaitState { it.translations == listOf(first) && it.body == InlineTranslationBody.Loading }
      range.value = firstAyah
      awaitState { it.verses() != null }
      catalog.value = emptyList()
      assertThat(awaitState { it.body == InlineTranslationBody.Empty }.translations).isEmpty()
      cancelAndIgnoreRemainingEvents()
    }
  }

  @Test
  fun changingTextSizesUpdatesTheVersesWithoutReloading() = runTest {
    var loads = 0
    states { requested, _ ->
      loads++
      result(requested, first)
    }.test {
      awaitState { it.body is InlineTranslationBody.Verses }
      settings.setTranslationTextSize(22)
      settings.setAyahTextSize(19)
      awaitState {
        val verses = it.body as? InlineTranslationBody.Verses
        verses?.translationTextSize == 22 && verses.ayahTextSize == 19
      }
      assertThat(loads).isEqualTo(1)
      cancelAndIgnoreRemainingEvents()
    }
  }

  private fun result(range: VerseRange, translation: LocalTranslation): TranslationVerseResult {
    val text = AyahTranslation(translation, translation.filename)
    val ayah = QuranAyahInfo(range.startSura, range.startAyah, null, listOf(text), range.startAyah)
    return TranslationVerseResult(listOf(translation), listOf(ayah))
  }

  private fun InlineTranslationState.verses() = (body as? InlineTranslationBody.Verses)?.result

  private suspend fun ReceiveTurbine<InlineTranslationState>.awaitState(
    predicate: (InlineTranslationState) -> Boolean
  ): InlineTranslationState {
    var state = awaitItem()
    while (!predicate(state)) state = awaitItem()
    return state
  }
}
