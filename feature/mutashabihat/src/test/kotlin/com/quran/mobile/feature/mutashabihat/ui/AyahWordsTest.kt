package com.quran.mobile.feature.mutashabihat.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AyahWordsTest {
  private val text = "one two three four"
  private val style = SpanStyle(color = Color.Red)

  private fun highlighted(vararg words: IntRange): List<String> {
    val result = highlightWords(text, words.toList(), style)
    assertThat(result.text).isEqualTo(text)
    return result.spanStyles.map { text.substring(it.start, it.end) }
  }

  @Test fun `highlights words in the middle and at both ends`() {
    assertThat(highlighted(2..3)).containsExactly("two three")
    assertThat(highlighted(1..1)).containsExactly("one")
    assertThat(highlighted(4..4)).containsExactly("four")
    assertThat(highlighted(1..4)).containsExactly(text)
  }

  @Test fun `highlights every range`() {
    assertThat(highlighted(1..1, 3..4)).containsExactly("one", "three four").inOrder()
  }

  @Test fun `ignores ranges outside the ayah`() {
    assertThat(highlighted(0..1)).isEmpty()
    assertThat(highlighted(4..5)).isEmpty()
    assertThat(highlighted(3..2)).isEmpty()
    assertThat(wordsIn(text, 4..5)).isNull()
  }

  @Test fun `returns the words of a phrase`() {
    assertThat(wordsIn(text, 2..3)).isEqualTo("two three")
  }
}
