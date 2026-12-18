package com.quran.labs.androidquran.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakeRecentPagesDao
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.feature.reading.presenter.RecentPagePresenter
import com.quran.labs.test.FakeSettings
import com.quran.mobile.feature.notes.NoteEditorActivity
import com.quran.mobile.feature.sync.ReadingSessionWrites
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33], qualifiers = "en")
@RunWith(RobolectricTestRunner::class)
class PagerNoteResultTest {
  @get:Rule val compose = createEmptyComposeRule()
  private val tracker = LatestPageTracker(
    FakeRecentPagesDao(), FakeSettings(), ReadingSessionWrites(MutableStateFlow(0))
  )

  @Test fun `only a successful Add note result confirms the save after reader recreation`() {
    val intent = Intent(RuntimeEnvironment.getApplication(), PagerActivity::class.java).putExtra("page", 1)
    val state = Bundle()
    val saved = Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.create().get()
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      controller.start().resume().visible()
      reader.activityResultRegistry.dispatchResult(launchEditor(reader), Activity.RESULT_CANCELED, null)
      compose.onNodeWithText("Note saved").assertDoesNotExist()

      val request = launchEditor(reader)
      controller.saveInstanceState(state)
      request
    }
    Robolectric.buildActivity(PagerActivity::class.java, intent).use { controller ->
      val reader = controller.create(state).get()
      reader.recentPagePresenter = RecentPagePresenter(tracker, "madani")
      reader.activityResultRegistry.dispatchResult(saved, Activity.RESULT_OK, null)
      controller.start().resume().visible()
      val message = compose.onNodeWithText("Note saved").assertIsDisplayed()
      val audioBar = reader.findViewById<View>(R.id.audio_area)
      val location = IntArray(2)
      audioBar.getLocationInWindow(location)
      assertThat(message.fetchSemanticsNode().boundsInWindow.bottom).isAtMost(location[1].toFloat())
    }
  }

  private fun launchEditor(reader: PagerActivity): Int {
    reader.readingEventPresenter.onAyahSelection(
      AyahSelection.Ayah(SuraAyah(1, 1), SelectionIndicator.SelectedPointPosition(80f, 100f))
    )
    compose.waitUntil { compose.onAllNodesWithText("Add note").fetchSemanticsNodes().isNotEmpty() }
    compose.onNodeWithText("Add note").performClick()
    val launch = shadowOf(reader).nextStartedActivityForResult
    assertThat(launch.intent.component?.className).isEqualTo(NoteEditorActivity::class.java.name)
    return launch.requestCode
  }
}
