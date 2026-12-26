package com.quran.labs.androidquran.ui.readingbookmark

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkChange
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkTip
import com.quran.page.common.data.QuranNaming
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class ReadingBookmarkToastTextTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val slot = ReadingBookmarkType.ORANGE
  private val onAyah = AyahReadingBookmark(slot, 4, 1, Instant.DISTANT_PAST)
  private val onPage = PageReadingBookmark(slot, 77, Instant.DISTANT_PAST)
  private val ayah = ReadingBookmarkTarget.Ayah(SuraAyah(4, 7))
  private val page = ReadingBookmarkTarget.Page(78)

  @Test
  fun `the only bookmark's messages are one line without its color`() {
    assertThat(placed(page, previous = onAyah, isOnlyOne = true)).isEqualTo(oneLine("Moved from Surah 4, Ayah\u00A01"))
    assertThat(placed(ayah, previous = onPage, isOnlyOne = true)).isEqualTo(oneLine("Moved from Surah (Page\u00A077)"))
    assertThat(placed(ayah, previous = null, isOnlyOne = true))
      .isEqualTo(oneLine("Reading bookmark saved at Surah 4, Ayah\u00A07"))
    assertThat(cleared(onAyah, isOnlyOne = true))
      .isEqualTo(oneLine("Reading bookmark removed from Surah 4, Ayah\u00A01"))
  }

  @Test
  fun `with several bookmarks the message names the one that changed`() {
    assertThat(placed(page, previous = onAyah)).isEqualTo(
      ReadingBookmarkToastText(
        title = "Moved bookmark “Orange” to Surah (Page\u00A078)",
        subtitle = "Moved from Surah 4, Ayah\u00A01",
        body = null
      )
    )
    assertThat(placed(ayah, previous = null)).isEqualTo(oneLine("Placed bookmark “Orange” at Surah 4, Ayah\u00A07"))
    assertThat(cleared(onPage)).isEqualTo(
      ReadingBookmarkToastText("Cleared bookmark “Orange”", "Was at Surah (Page\u00A077)", body = null)
    )
  }

  @Test
  fun `the first move keeps its message and adds the tip`() {
    val only = placed(ayah, previous = onAyah, tip = ReadingBookmarkTip.FirstMove, isOnlyOne = true)
    assertThat(only.title).isEqualTo("Moved from Surah 4, Ayah\u00A01")
    assertThat(only.subtitle).isNull()
    assertThat(only.body).startsWith("Like a real bookmark")

    val several = placed(ayah, previous = onAyah, tip = ReadingBookmarkTip.FirstMove)
    assertThat(several.title).isEqualTo("Moved bookmark “Orange” to Surah 4, Ayah\u00A07")
    assertThat(several.body).isEqualTo(only.body)
  }

  @Test
  fun `the first placement explains the bookmark instead`() {
    for (isOnlyOne in listOf(true, false)) {
      assertThat(placed(ayah, previous = null, tip = ReadingBookmarkTip.FirstPlacement, isOnlyOne = isOnlyOne)).isEqualTo(
        ReadingBookmarkToastText(
          title = "Move this bookmark as you read",
          subtitle = null,
          body = "It works like a real bookmark: set it somewhere else, and it moves there."
        )
      )
    }
  }

  private fun placed(
    target: ReadingBookmarkTarget,
    previous: ReadingBookmark?,
    tip: ReadingBookmarkTip? = null,
    isOnlyOne: Boolean = false
  ) = text(ReadingBookmarkChange.Placed(slot, name = null, target, previous), tip, isOnlyOne)

  private fun cleared(previous: ReadingBookmark, isOnlyOne: Boolean = false) =
    text(ReadingBookmarkChange.Cleared(slot, name = null, previous), tip = null, isOnlyOne)

  private fun text(change: ReadingBookmarkChange, tip: ReadingBookmarkTip?, isOnlyOne: Boolean) =
    readingBookmarkToastText(context, change, tip, isOnlyOne, naming)

  private fun oneLine(title: String) = ReadingBookmarkToastText(title, subtitle = null, body = null)

  private val naming = object : QuranNaming {
    override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = "Surah $sura"
    override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = "$sura. Surah"
    override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = "Surah $sura, Ayah $ayah"
    override fun getSuraPageString(context: Context, page: Int) = "Surah (Page $page)"
    override fun getPageSubtitle(context: Context, ayah: SuraAyah) = ""
  }
}
