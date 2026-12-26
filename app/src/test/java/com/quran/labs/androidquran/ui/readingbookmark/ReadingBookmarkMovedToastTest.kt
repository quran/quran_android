package com.quran.labs.androidquran.ui.readingbookmark

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.BottomToastHost
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkChange
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkTip
import com.quran.page.common.data.QuranNaming
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Instant

@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ReadingBookmarkMovedToastTest {
  @get:Rule val compose = createEmptyComposeRule()

  private lateinit var activity: ComponentActivity
  private lateinit var toast: View
  private var scenario: ActivityScenario<ComponentActivity>? = null
  private val taps = mutableListOf<String>()

  @Before
  fun registerActivity() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java))
  }

  @After
  fun closeActivity() {
    scenario?.close()
  }

  @Test fun `German fits a small phone`() = checkFirstMove("de", height = 640, fontScale = 1f)
  @Test fun `German fits a small phone at 130%`() = checkFirstMove("de", height = 640, fontScale = 1.3f)
  @Test fun `German fits a small phone at 200%`() = checkFirstMove("de", height = 640, fontScale = 2f)
  @Test fun `German fits a short window`() = checkFirstMove("de", height = 400, fontScale = 1f)
  @Test fun `German fits a short window at 130%`() = checkFirstMove("de", height = 400, fontScale = 1.3f)
  @Test fun `German fits a short window at 200%`() = checkFirstMove("de", height = 400, fontScale = 2f)
  @Test fun `Ukrainian fits a small phone at 200%`() = checkFirstMove("uk", height = 640, fontScale = 2f)
  @Test fun `Arabic fits a short window at 200%`() = checkFirstMove("ar-ldrtl", height = 400, fontScale = 2f)

  @Test
  fun `the end of a long tip can be scrolled to`() {
    show("de", height = 400, fontScale = 2f, tip = ReadingBookmarkTip.FirstMove)

    repeat(4) { compose.onNode(hasScrollAction()).performTouchInput { swipeUp() } }

    val end = bounds(compose.onNodeWithText(string(R.string.reading_bookmark_first_move_tip))).bottom
    assertThat(end.value).isAtMost(bounds(undo()).top.value)
  }

  @Test
  fun `at the usual size Undo stays beside the title`() {
    show("en", height = 640, fontScale = 1f, tip = null)
    assertUndoIsBesideTitle()
    assertThat(heightInDp()).isWithin(1f).of(95f)
  }

  @Test
  fun `at the usual size Undo stays beside the title with the tip`() {
    show("en", height = 640, fontScale = 1f, tip = ReadingBookmarkTip.FirstMove)
    assertUndoIsBesideTitle()
  }

  @Test
  fun `Undo on its own line reaches the edge below a short title`() {
    val page = PageReadingBookmark(ReadingBookmarkType.TEAL, 588, Instant.DISTANT_PAST)
    show("de", height = 640, fontScale = 1.3f, tip = null, previous = page)

    val title = bounds(compose.onNodeWithText(SURA, substring = true))
    val undo = bounds(undo())
    assertThat(undo.top.value).isAtLeast(title.bottom.value)
    assertThat(undo.right.value).isWithin(1f).of(WIDTH - 14f - 15f)
  }

  private fun checkFirstMove(language: String, height: Int, fontScale: Float) {
    show(language, height, fontScale, ReadingBookmarkTip.FirstMove)

    assertWithMessage("title width").that(bounds(title()).width.value).isAtLeast(160f)
    assertWithMessage("message height").that(heightInDp()).isAtMost(height * 0.75f)
    for (button in listOf(undo(), dismiss())) {
      button.assertIsDisplayed()
      val bounds = bounds(button)
      assertWithMessage("button width").that(bounds.width.value).isAtLeast(24f)
      assertWithMessage("button height").that(bounds.height.value).isAtLeast(19f)
      assertThat(bounds.top.value).isAtLeast(0f)
      assertThat(bounds.bottom.value).isAtMost(heightInDp())
      assertThat(bounds.left.value).isAtLeast(0f)
      assertThat(bounds.right.value).isAtMost(WIDTH.toFloat())
      button.performClick()
    }
    assertThat(taps).containsExactly("undo", "dismiss").inOrder()
  }

  private fun assertUndoIsBesideTitle() {
    val title = bounds(title())
    val undo = bounds(undo())
    assertThat(undo.left.value).isAtLeast(title.right.value)
    assertThat((undo.top + undo.height / 2).value).isWithin(1f).of((title.top + title.height / 2).value)
  }

  private fun show(
    language: String,
    height: Int,
    fontScale: Float,
    tip: ReadingBookmarkTip?,
    previous: ReadingBookmark = AyahReadingBookmark(ReadingBookmarkType.TEAL, 83, 36, Instant.DISTANT_PAST)
  ) {
    RuntimeEnvironment.setQualifiers("$language-w${WIDTH}dp-h${height}dp-xhdpi")
    RuntimeEnvironment.setFontScale(fontScale)
    val change = ReadingBookmarkChange.Placed(
      slot = ReadingBookmarkType.TEAL,
      name = null,
      target = ReadingBookmarkTarget.Ayah(SuraAyah(4, 7)),
      previous = previous
    )
    scenario = ActivityScenario.launch(ComponentActivity::class.java).onActivity {
      activity = it
      it.setContentView(FrameLayout(it))
      toast = createReadingBookmarkToastView(
        it, change, tip, isOnlyOne = true, naming, onUndo = { taps += "undo" }, onDismiss = { taps += "dismiss" }
      )
      BottomToastHost(it).show(toast)
    }
    compose.waitForIdle()
  }

  private fun title() = compose.onNodeWithText(LOCATION.replace(' ', '\u00A0'), substring = true)
  private fun undo() = compose.onNodeWithText(string(R.string.undo))
  private fun dismiss() = compose.onNodeWithContentDescription(string(R.string.reading_bookmark_dismiss_education))

  private fun string(id: Int): String = activity.getString(id)
  private fun bounds(node: SemanticsNodeInteraction): DpRect = node.getUnclippedBoundsInRoot()
  private fun heightInDp(): Float = toast.height / activity.resources.displayMetrics.density

  private val naming = object : QuranNaming {
    override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = SURA
    override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = SURA
    override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = "Surah $SURA, $LOCATION"
    override fun getSuraPageString(context: Context, page: Int) = SURA
    override fun getPageSubtitle(context: Context, ayah: SuraAyah) = ""
  }

  private companion object {
    const val WIDTH = 360
    const val SURA = "Al-Muṭaffifīn"
    const val LOCATION = "Ayah 36"
  }
}
