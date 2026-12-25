package com.quran.mobile.feature.sync

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.sync.SyncDiagnostics.Recording
import com.quran.mobile.feature.sync.presenter.SendLogsPresenter
import com.quran.mobile.feature.sync.state.SendLogsState
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en-land")
class SendLogsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun `large RTL text in a short window can be reviewed and only the description is restored`() {
    val presenter = SendLogsPresenter(
      diagnostics = null,
      appInfo = { "Build" },
      logs = { "log entry" },
      prepareShare = { error("Unexpected share") },
      onClose = {},
      io = Dispatchers.Main,
      onError = { error("Unexpected report error") }
    )
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      CompositionLocalProvider(
        LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f),
        LocalLayoutDirection provides LayoutDirection.Rtl
      ) {
        QuranTheme {
          Box(Modifier.height(180.dp)) { SendLogsScreen(presenter.present()) }
        }
      }
    }
    val field = compose.onNode(hasSetTextAction())
    val review = compose.onNodeWithText("Review logs")
    review.assertIsDisplayed().assertIsNotEnabled()
    field.performScrollTo().assertIsDisplayed().performTextInput("خطأ\nDetails")
    field.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    review.assertIsDisplayed().assertIsEnabled().performClick()
    compose.onNodeWithText("Share logs").assertIsDisplayed()
    compose.onNodeWithText("Build").assertIsDisplayed()

    restoration.emulateSavedInstanceStateRestore()
    field.assertTextEquals("خطأ\nDetails")
    review.assertIsDisplayed().assertIsEnabled()
    compose.onNodeWithText("Share logs").assertDoesNotExist()
  }

  @Test fun `the switch includes its warning and the recording checkbox stays above the scrolling preview`() {
    var recording by mutableStateOf(Recording.OFF)
    var reviewing by mutableStateOf(false)
    var included by mutableStateOf(true)
    compose.setContent {
      QuranTheme {
        SendLogsScreen(
          SendLogsState(
            description = "Problem",
            recording = recording,
            preview = if (reviewing) "log entry\n".repeat(100) else null,
            includeRecording = included,
            busy = false,
            onDescriptionChange = {},
            onRecordingChange = { recording = if (it) Recording.RECORDING else Recording.STOPPED },
            onDelete = {},
            onIncludeChange = { included = it },
            onReview = { reviewing = true },
            onShare = {},
            onBack = {}
          )
        )
      }
    }

    val switch = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
    switch.performScrollTo().assertIsOff().assertTextEquals(
      "Detailed sync logs", compose.activity.getString(R.string.quran_send_logs_warning)
    ).performClick()
    switch.assertIsOn()
    compose.onNodeWithText("Now make the problem happen again").performScrollTo().assertIsDisplayed()
    compose.onNodeWithText("Review logs").performClick()

    val checkbox = compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
    checkbox.assertIsOn().assertTextEquals(
      "Include detailed sync logs", compose.activity.getString(R.string.quran_send_logs_privacy)
    )
    compose.onNode(hasScrollToIndexAction()).performScrollToIndex(50)
    checkbox.assertIsDisplayed().performClick().assertIsOff()
  }
}
