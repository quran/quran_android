package com.quran.mobile.feature.mutashabihat.ui

import android.graphics.Typeface
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.mutashabihat.data.MutashabihPhrase
import com.quran.mobile.feature.mutashabihat.data.MutashabihPlace
import com.quran.mobile.feature.mutashabihat.presenter.MutashabihatState
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class MutashabihatContentTest {
  @get:Rule val compose = createComposeRule()

  private val selected = SuraAyah(2, 10)
  private val clicks = mutableListOf<SuraAyah>()

  private fun show(state: MutashabihatState) {
    compose.setContent {
      QuranTheme {
        MutashabihatContent(
          state = state,
          uthmaniTypeface = Typeface.DEFAULT,
          ayahName = { "${it.sura}:${it.ayah}" },
          onAyahClick = { clicks += it }
        )
      }
    }
  }

  private fun phrase(id: Long, others: Int) = MutashabihPhrase(
    id = id,
    selected = MutashabihPlace(selected, listOf(1..2)),
    others = (1..others).map { MutashabihPlace(SuraAyah(3, it), listOf(2..3)) }
  )

  @Test fun `shows the phrase and opens a similar ayah`() {
    val verses = mapOf(selected to "alpha beta gamma", SuraAyah(3, 1) to "delta alpha beta")
    show(MutashabihatState.Loaded(selected, listOf(phrase(id = 1, others = 1)), verses))

    compose.onNodeWithText("Ayat similar to 2:10").assertExists()
    compose.onNodeWithText("alpha beta").assertExists()
    compose.onNodeWithText("In 1 other ayah").assertExists()
    compose.onNodeWithText("delta alpha beta").performClick()
    assertThat(clicks).containsExactly(SuraAyah(3, 1))
  }

  @Test fun `lists the ayat by name when the text is missing`() {
    show(MutashabihatState.Loaded(selected, listOf(phrase(id = 1, others = 2)), emptyMap()))
    compose.onNodeWithText("In 2 other ayat").assertExists()
    compose.onNodeWithText("3:2").performClick()
    assertThat(clicks).containsExactly(SuraAyah(3, 2))
  }

  @Test fun `long lists are collapsed until asked for`() {
    show(MutashabihatState.Loaded(selected, listOf(phrase(id = 1, others = COLLAPSED_AYAT + 1)), emptyMap()))
    val list = compose.onNode(hasScrollToNodeAction())

    list.performScrollToNode(hasText("Show all (6)"))
    compose.onNodeWithText("3:6").assertDoesNotExist()
    compose.onNodeWithText("Show all (6)").performClick()
    list.performScrollToNode(hasText("3:6"))
    compose.onNodeWithText("Show all (6)").assertDoesNotExist()
  }

  @Test fun `says when there are no similar ayat`() {
    show(MutashabihatState.Loaded(selected, emptyList(), emptyMap()))
    compose.onNodeWithText("No similar ayat found for 2:10.").assertExists()
  }
}
