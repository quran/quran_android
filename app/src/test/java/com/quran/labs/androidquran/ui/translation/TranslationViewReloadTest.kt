package com.quran.labs.androidquran.ui.translation

import android.app.Activity
import android.os.Looper
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.labs.androidquran.view.AyahNumberView
import com.quran.mobile.translation.model.LocalTranslation
import com.quran.mobile.translation.verse.AyahTranslation
import com.quran.mobile.translation.verse.QuranAyahInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class TranslationViewReloadTest {
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val first = LocalTranslation(filename = "first.db", translator = "First", languageCode = "en")
  private val second = LocalTranslation(filename = "second.db", translator = "Second", languageCode = "en")

  @Test
  fun `changing translations keeps the reader's place`() = withView { view, rows ->
    view.show(first, second)
    rows.scrollTo(ayah = 20, row = 0, top = 30)
    assertThat(rows.topOf("3:20")).isEqualTo(30)

    view.show(first)
    assertThat(rows.topOf("3:20")).isEqualTo(30)

    view.show(first, second)
    assertThat(rows.topOf("3:20")).isEqualTo(30)
  }

  @Test
  fun `a second reload before the first is laid out keeps the reader's place`() = withView { view, rows ->
    view.show(first, second)
    rows.scrollTo(ayah = 20, row = 0, top = 30)

    view.load(first)
    view.load(first)
    shadowOf(Looper.getMainLooper()).idle()
    assertThat(rows.topOf("3:20")).isEqualTo(30)
  }

  @Test
  fun `reloading doesn't go back to the ayah where audio is paused`() = withView { view, rows ->
    view.show(first, second)
    view.highlightAyah(SuraAyah(3, 2), quranInfo.getAyahId(3, 2), HighlightTypes.AUDIO)
    shadowOf(Looper.getMainLooper()).idle()
    rows.scrollTo(ayah = 20, row = 0, top = 30)

    view.show(first)
    assertThat(rows.topOf("3:20")).isEqualTo(30)
  }

  @Test
  fun `reloading in the middle of a long translation stays on that translation`() = withView { view, rows ->
    view.show(first, second, text = "Line\n".repeat(100))
    // the second translation's text, with nothing else on the screen
    rows.scrollTo(ayah = 20, row = 5, top = -20)
    val position = (rows.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()
    assertThat(position).isEqualTo(2 + 19 * 7 + 5)
    assertThat(rows.childCount).isEqualTo(1)

    view.show(first, second, text = "Line\n".repeat(100))
    assertThat((rows.layoutManager as LinearLayoutManager).findFirstVisibleItemPosition()).isEqualTo(position)
    assertThat(rows.getChildAt(0).top).isEqualTo(-20)
  }

  @Test
  fun `the page's top is reported after a jump that shows the same rows`() = withView { view, rows ->
    var top = 0
    view.setOnTopMovedListener { top = it }
    view.show(first, second, text = "Line\n".repeat(100))
    rows.scrollBy(0, 5)
    assertThat(top).isEqualTo(5)
    val shown = rows.childCount

    (rows.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(0, 0)
    shadowOf(Looper.getMainLooper()).idle()
    assertThat(rows.childCount).isEqualTo(shown)
    assertThat(top).isEqualTo(0)
  }

  private fun withView(test: (TranslationView, RecyclerView) -> Unit) {
    val controller = Robolectric.buildActivity(Activity::class.java).setup()
    val view = TranslationView(controller.get())
    controller.get().setContentView(view)
    test(view, (0 until view.childCount).map(view::getChildAt).filterIsInstance<RecyclerView>().single())
    controller.pause().stop().destroy()
  }

  private fun TranslationView.show(vararg translations: LocalTranslation, text: String = "Translation") {
    load(*translations, text = text)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun TranslationView.load(vararg translations: LocalTranslation, text: String = "Translation") {
    setVerses(
      QuranDisplayData(quranInfo),
      translations.toList(),
      (1..40).map { ayah ->
        QuranAyahInfo(3, ayah, "Arabic", translations.map { AyahTranslation(it, text) }, quranInfo.getAyahId(3, ayah))
      }
    )
  }

  // with two translations: the sura header and basmalah, then seven rows for each ayah
  private fun RecyclerView.scrollTo(ayah: Int, row: Int, top: Int) {
    (layoutManager as LinearLayoutManager).scrollToPositionWithOffset(2 + (ayah - 1) * 7 + row, top)
    shadowOf(Looper.getMainLooper()).idle()
  }

  private fun RecyclerView.topOf(ayah: String): Int? =
    (0 until childCount).map(::getChildAt).firstOrNull { it.ayahNumber() == ayah }?.top

  private fun View.ayahNumber(): String? =
    findViewById<AyahNumberView>(R.id.ayah_number)?.contentDescription?.toString()
}
