package com.quran.mobile.feature.translation.inline

import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.withKeyDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.common.truth.Truth.assertThat
import com.quran.mobile.feature.translation.verse.LocalTranslationTextStyle
import com.quran.mobile.feature.translation.verse.TranslationTextStyle
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26], qualifiers = "en")
class InlineAyahTranslationsTest {
  @get:Rule val compose = createComposeRule()

  @Test
  @Config(sdk = [33], qualifiers = "en-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun clippingArabicBodyToItsBoundsPreservesTashkeel() {
    val arabic = LocalTranslation(filename = "ar", languageCode = "ar")
    val text = AyahTranslation(arabic, "اللَّهُ لَا إِلَهَ إِلَّا هُوَ الْحَيُّ الْقَيُّومُ")
    val clip = mutableStateOf(false)
    compose.setContent {
      Box(Modifier.background(Color.White).padding(12.dp)) {
        val bounds = Modifier.width(260.dp)
        WithTranslationStyle(15) {
          InlineAyahTranslations(listOf(text), false, if (clip.value) bounds.clipToBounds() else bounds)
        }
      }
    }

    val fullInk = compose.onRoot().captureToImage().asAndroidBitmap()
    compose.runOnIdle { clip.value = true }
    val clipped = compose.onRoot().captureToImage().asAndroidBitmap()
    assertThat(clipped.sameAs(fullInk)).isTrue()
  }

  @Test
  fun singleTranslationShowsOnlyItsBody() {
    val translation = LocalTranslation(filename = "en", translator = "English")
    val text = AyahTranslation(translation, "First[[note]] verse", footnotes = listOf(5..12))
    compose.setContent { WithTranslationStyle(18) { InlineAyahTranslations(listOf(text), showTranslatorNames = false) } }

    compose.onNodeWithText("First verse").assertExists()
    compose.onNodeWithText("English").assertDoesNotExist()
  }

  @Test
  fun dragSelectionCopiesBothTranslationsAndTheHeadingBetweenThem() {
    val english = LocalTranslation(filename = "en", translator = "English")
    val arabic = LocalTranslation(filename = "ar", translatorForeign = "التفسير", languageCode = "ar")
    val texts = listOf(AyahTranslation(english, "First"), AyahTranslation(arabic, "نص"))
    compose.setContent { WithTranslationStyle(18) { InlineAyahTranslations(texts, showTranslatorNames = true) } }

    val heading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)
    compose.onNodeWithText("English").assert(heading)
    compose.onNodeWithText("التفسير").assert(heading)
    val englishBody = compose.onNodeWithText("First")
    val start = englishBody.fetchSemanticsNode().boundsInRoot.centerLeft + Offset(1f, 0f)
    val end = compose.onNodeWithText("نص").fetchSemanticsNode().boundsInRoot.centerLeft + Offset(1f, 0f)
    compose.onRoot().performTouchInput {
      down(start)
      moveTo(start, delayMillis = viewConfiguration.longPressTimeoutMillis + 100)
      moveTo(end)
      up()
    }
    englishBody.performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(Key.C) } }

    val clipboard = RuntimeEnvironment.getApplication().getSystemService(ClipboardManager::class.java)
    assertThat(clipboard.primaryClip?.getItemAt(0)?.text?.toString()).isEqualTo("First\nالتفسير\nنص")
  }

  @Composable
  private fun WithTranslationStyle(size: Int, content: @Composable () -> Unit) {
    val style = TranslationTextStyle.forAppTheme(textSize = size.sp, ayahTextSize = size.sp)
    CompositionLocalProvider(LocalTranslationTextStyle provides style, content = content)
  }
}
