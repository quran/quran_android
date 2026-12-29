package com.quran.labs.androidquran.view

import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.MeasureSpec.EXACTLY
import android.view.View.MeasureSpec.UNSPECIFIED
import android.view.View.MeasureSpec.makeMeasureSpec
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.TextView
import androidx.core.os.bundleOf
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType.TEAL
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.helpers.QuranListAdapter
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.ui.helpers.QuranRowFactory
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33], qualifiers = "mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(RobolectricTestRunner::class)
class NameListTextViewTest {
  private val context =
    ContextThemeWrapper(ApplicationProvider.getApplicationContext<TestApplication>(), R.style.QuranToolBar)
  private val factory = QuranInfo(MadaniDataSource()).let { QuranRowFactory(it, QuranDisplayData(it)) }
  private val list = RecyclerView(context).apply { layoutManager = LinearLayoutManager(context) }
  private val adapter = QuranListAdapter(context, list, arrayOf(sura(1, "")), false)
  private val holder = adapter.onCreateViewHolder(list, adapter.getItemViewType(0))
  private val title: TextView = holder.itemView.findViewById(R.id.title)
  private val pageNumber: TextView = holder.itemView.findViewById(R.id.pageNumber)

  @Test
  fun `suras that don't fit are cut after a whole name, and still spoken`() {
    for (row in listOf(page(599), factory.fromCurrentPage(context, 599, Instant.DISTANT_PAST))) {
      showAt(393, row)
      assertThat(title.text.toString()).isEqualTo("Surah Al-Bayyinah, Az-Zalzalah…")
      assertThat(title.lineCount).isEqualTo(1)
      assertThat(title.contentDescription.toString()).isEqualTo(PAGE_599)
    }

    // moving by word makes the view set its own text again
    val moved = title.performAccessibilityAction(
      AccessibilityNodeInfo.ACTION_NEXT_AT_MOVEMENT_GRANULARITY,
      bundleOf(
        AccessibilityNodeInfo.ACTION_ARGUMENT_MOVEMENT_GRANULARITY_INT to
            AccessibilityNodeInfo.MOVEMENT_GRANULARITY_WORD
      )
    )
    assertThat(moved).isTrue()
    assertThat(title.contentDescription?.toString()).isEqualTo(PAGE_599)

    // more room, as after a rotation
    layOut(800)
    assertThat(title.text.toString()).isEqualTo(PAGE_599)
    assertThat(title.contentDescription).isNull()
  }

  @Test
  fun `the first name stays when not even that fits`() {
    showAt(230, page(599))
    assertThat(title.text.toString()).isEqualTo("Surah Al-Bayyinah…")
  }

  @Test
  @Config(qualifiers = "ar-mdpi")
  fun `arabic has its own comma`() {
    val cut = (400 downTo 150 step 5).firstNotNullOf { width ->
      showAt(width, page(599))
      title.text.toString().takeIf { it.endsWith("…") }
    }
    assertThat(cut.removeSuffix("…").split("، ")).hasSize(2)
    assertThat(title.contentDescription.toString()).startsWith(cut.removeSuffix("…") + "، ")
  }

  @Test
  fun `suras that fit stay whole, also in a row that was cut before`() {
    showAt(393, page(599))
    showAt(393, page(293))
    assertThat(title.text.toString()).isEqualTo("Surah Al-Isrāʾ, Al-Kahf")
    assertThat(title.contentDescription).isNull()
  }

  @Test
  fun `other titles wrap, even with a comma in them`() {
    val translated = "Сура Ат-Тарик (Звезда, восходящая ночью)"
    val named = "Juz Amma, memorization with the kids"
    val unplaced = factory.fromReadingBookmark(context, EmptyReadingBookmark(TEAL, Instant.DISTANT_PAST, named))
    for ((row, text) in listOf(sura(86, translated) to translated, unplaced to named)) {
      showAt(320, page(599))
      showAt(320, row)
      assertThat(title.text.toString()).isEqualTo(text)
      assertThat(title.contentDescription).isNull()
      assertThat(title.lineCount).isEqualTo(2)
    }
  }

  @Test
  fun `a title that fills its space stays clear of the page number`() {
    showAt(200, sura(73, "Surah Al-Muzzammil"))
    val textColumn = title.parent as View
    assertThat(pageNumber.left - (textColumn.left + title.right)).isAtLeast(16)
  }

  private fun page(page: Int) =
    factory.fromReadingBookmark(context, PageReadingBookmark(TEAL, page, Instant.DISTANT_PAST))

  private fun sura(sura: Int, title: String) =
    QuranRow.Builder().withText(title).withSura(sura).withPage(591).build()

  private fun showAt(width: Int, row: QuranRow) {
    adapter.setElements(arrayOf(row))
    adapter.onBindViewHolder(holder, 0)
    layOut(width)
  }

  private fun layOut(width: Int) {
    val view = holder.itemView
    view.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(0, UNSPECIFIED))
    view.layout(0, 0, view.measuredWidth, view.measuredHeight)
  }

  private companion object {
    const val PAGE_599 = "Surah Al-Bayyinah, Az-Zalzalah, Al-ʿĀdiyāt"
  }
}
