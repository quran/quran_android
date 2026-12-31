package com.quran.labs.androidquran.extra.feature.linebyline.ui

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.ComposeView
import com.google.common.truth.Truth.assertThat
import com.quran.data.source.PageContentType
import com.quran.labs.androidquran.extra.feature.linebyline.model.EmptyPageInfo
import com.quran.labs.androidquran.extra.feature.linebyline.model.LineModel
import kotlinx.collections.immutable.persistentListOf
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w800dp-h400dp")
class QuranPageScrollTest {
  // one test, since Compose keeps the main looper of the first one
  @Test fun `a jump only takes the ribbon along on a page that scrolls`() {
    val fixed = jump(isScrollable = false)
    assertThat(fixed.scrolls).containsExactly(0)

    val scrollable = jump(isScrollable = true)
    assertThat(scrollable.scrolls.last()).isEqualTo(200)
    assertThat(scrollable.lines.toSet()).hasSize(1)
  }

  private class Reports {
    val scrolls = mutableListOf<Int>()
    val lines = mutableListOf<Rect>()
  }

  private val line = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888).asImageBitmap()

  private fun jump(isScrollable: Boolean): Reports {
    val reports = Reports()
    val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
    val activity = controller.get()
    activity.setContentView(
      ComposeView(activity).apply {
        setContent {
          QuranPage(
            pageInfo = EmptyPageInfo.copy(
              page = 77,
              lineModels = persistentListOf(LineModel(0, line)),
              targetScrollPosition = 200
            ),
            pageContentType = PageContentType.Line(174f / 1080, 174, true),
            isScrollable = isScrollable,
            headerComposable = { Spacer(Modifier) },
            footerComposable = { Spacer(Modifier) },
            quranLineComposable = {},
            suraHeaderComposable = {},
            ayahMarkerInfoComposable = {},
            highlightComposable = { _, _ -> },
            readingBookmarkComposable = { _, _ -> },
            sidelinesComposable = {},
            onTextPositioned = { _, positioned, _ -> reports.lines += positioned },
            onScrolled = { reports.scrolls += it },
            onPagePositioned = { _, _, _, _ -> },
            onSelectionStart = { _, _ -> },
            onSelectionModified = { _, _ -> },
            onSelectionEnd = {}
          )
        }
      }
    )
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
    controller.pause().stop().destroy()
    return reports
  }
}
