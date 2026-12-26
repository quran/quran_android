package com.quran.mobile.feature.ayahmenu

import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.LastJumpLocation
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkSelector
import com.quran.data.core.ReadingBookmarksInUse
import com.quran.data.core.SuggestedReadingBookmark
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.labs.test.FakeReadingBookmarkSlotStore
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.di.QuranReadingActivityComponentProvider
import com.quran.mobile.feature.ayahmenu.presenter.AyahMenuPresenter
import com.quran.mobile.feature.ayahmenu.presenter.FakeBookmarksDao
import com.quran.mobile.feature.ayahmenu.presenter.FakeHighlightsDao
import com.quran.mobile.feature.ayahmenu.presenter.FakeNotesDao
import com.quran.mobile.feature.ayahmenu.presenter.FakeQuranDataSource
import com.quran.mobile.feature.ayahmenu.presenter.FakeQuranNaming
import com.quran.mobile.feature.ayahmenu.presenter.FakeReadingBookmarkUpdater
import com.quran.mobile.feature.ayahmenu.presenter.FakeReadingBookmarksDao
import com.quran.mobile.feature.ayahmenu.presenter.FakeRecitationPresenter
import com.quran.reading.common.ReadingEventPresenter
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class AyahMenuWrapperTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val scope = AppCoroutineScope()
  private val quranInfo = QuranInfo(FakeQuranDataSource)
  private val reading = ReadingEventPresenter(quranInfo)
  private val provider = object : QuranReadingActivityComponentProvider, QuranReadingActivityComponent, AyahMenuComponent {
    override fun provideQuranReadingActivityComponent() = this
    override fun inject(view: AyahMenuWrapper) {
      val bookmarks = ReadingBookmarksInUse(FakeReadingBookmarksDao(), FakeReadingBookmarkSlotStore(), scope)
      view.presenterFactory = AyahMenuPresenter.Factory { sharing, onAction ->
        AyahMenuPresenter(
          sharing, onAction, reading, FakeHighlightsDao(), bookmarks, FakeBookmarksDao(), FakeNotesDao(),
          SuggestedReadingBookmark(LastJumpLocation(), bookmarks, ReadingBookmarkSelector(quranInfo), scope),
          FakeReadingBookmarkUpdater(), FakeRecitationPresenter(), FakeQuranNaming, quranInfo, scope
        )
      }
    }
  }

  @After fun tearDown() {
    scope.cancel()
  }

  @Test fun `an attached host shows positioned selections and drops focus targets when hidden`() {
    val ayah = SuraAyah(1, 1)
    val actions = mutableListOf<AyahMenuAction>()
    lateinit var host: AyahMenuWrapper
    compose.runOnUiThread {
      host = AyahMenuWrapper(compose.activity)
      compose.activity.setContentView(host)
      host.bind(provider, isSharingEnabled = false, actions::add)
    }
    compose.runOnIdle {
      assertThat(host.visibility).isEqualTo(View.INVISIBLE)
      reading.onAyahSelection(AyahSelection.Ayah(ayah, SelectionIndicator.SelectedPointPosition(80f, 100f)))
    }
    compose.onNodeWithText("Play").assertIsDisplayed().performClick()
    compose.onNodeWithText("Share").assertDoesNotExist()
    compose.runOnIdle {
      assertThat(actions).containsExactly(AyahMenuAction.Play(ayah, ayah))
      reading.onAyahSelection(AyahSelection.Ayah(ayah, SelectionIndicator.None))
    }
    compose.runOnIdle {
      assertThat(host.visibility).isEqualTo(View.INVISIBLE)
      assertThat(host.hasFocusable()).isFalse()
    }
  }
}
