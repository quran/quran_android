package com.quran.labs.androidquran.ui.helpers

import android.text.SpannableString
import android.text.SpannableStringBuilder
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class TranslationFootnoteHelperTest {

  @Test
  fun collapsesFootnotesToTheirNumberAndStylesExpandedOnesInPlace() {
    val text = "Say[[a]] He is[[b]] One"
    val expandedRanges = mutableListOf<IntRange>()

    val result = TranslationFootnoteHelper.footnoteCognizantText(
      listOf(14..18, 3..7),
      SpannableStringBuilder(text),
      expandedFootnotes = listOf(1),
      collapsedFootnoteSpannableStyler = { SpannableString("($it)") },
      expandedFootnoteSpannableStyler = { builder, start, end ->
        expandedRanges += start until end
        builder
      }
    )

    assertThat(result.toString()).isEqualTo("Say[[a]] He is(2) One")
    assertThat(expandedRanges).containsExactly(3..7)
  }
}
