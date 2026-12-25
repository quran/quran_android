package com.quran.labs.androidquran.view

import android.content.Context
import android.util.TypedValue
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class InlineTranslationViewTest {
  private val context: Context = ApplicationProvider.getApplicationContext()

  @Test
  fun setAyahsAppliesTheGivenAyahAndTranslationTextSizes() {
    val view = InlineTranslationView(context)

    view.setAyahs(listOf(localTranslation()), listOf(quranAyahInfo()), translationTextSize = 24, ayahTextSize = 18)
    assertTextSizes(view, ayahTextSize = 18, translationTextSize = 24)

    view.setAyahs(listOf(localTranslation()), listOf(quranAyahInfo()), translationTextSize = 30, ayahTextSize = 20)
    assertTextSizes(view, ayahTextSize = 20, translationTextSize = 30)
  }

  private fun assertTextSizes(view: InlineTranslationView, ayahTextSize: Int, translationTextSize: Int) {
    val rows = view.getChildAt(0) as LinearLayout
    val ayahHeader = rows.getChildAt(0) as TextView
    val translationText = rows.getChildAt(1) as TextView
    assertThat(ayahHeader.textSize).isWithin(0.01f).of(ayahTextSize.toPx())
    assertThat(translationText.textSize).isWithin(0.01f).of(translationTextSize.toPx())
  }

  private fun localTranslation() = LocalTranslation(
    filename = "quran.en.test.db",
    translator = "Test Translator",
    languageCode = "en"
  )

  private fun quranAyahInfo() = QuranAyahInfo(
    1,
    1,
    "Arabic text",
    listOf(AyahTranslation(localTranslation(), "Translation text")),
    1
  )

  private fun Int.toPx(): Float {
    return TypedValue.applyDimension(
      TypedValue.COMPLEX_UNIT_SP,
      toFloat(),
      context.resources.displayMetrics
    )
  }
}
