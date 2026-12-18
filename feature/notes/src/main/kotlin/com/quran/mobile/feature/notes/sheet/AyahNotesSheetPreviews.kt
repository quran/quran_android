package com.quran.mobile.feature.notes.sheet

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.page.common.data.QuranNaming
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@Preview("Light", widthDp = 360, heightDp = 440)
@Preview("Dark", widthDp = 360, heightDp = 440, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("Arabic", widthDp = 360, heightDp = 440, locale = "ar")
@Preview("Large text", widthDp = 360, heightDp = 320, fontScale = 2f)
@Composable
private fun AyahNotesSheetPreview() {
  val now = Clock.System.now()
  val selection = NoteRange(SuraAyah(2, 33), SuraAyah(2, 34))
  val wider = NoteRange(selection.start, SuraAyah(2, 35))
  val state = AyahNotesState(
    selection = selection,
    notes = listOf(
      Note("1", "**Review** these ayahs before the next lesson.", listOf(selection), now - 15.minutes),
      Note("2", "أراجع هذه الآيات مع التفسير.", listOf(wider), now - 2.hours),
      Note("3", "- Read the translation\n- Listen to the recitation", listOf(selection), now - 1.days)
    ),
    isDismissed = false,
    eventSink = {}
  )
  QuranTheme {
    Surface {
      AyahNotesSheet(state, PreviewQuranNaming)
    }
  }
}

internal object PreviewQuranNaming : QuranNaming {
  override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean): String {
    return if (context.resources.configuration.locales[0].language == "ar") "سورة البقرة" else "Surah Al-Baqarah"
  }

  override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = error("Unused")
  override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = error("Unused")
  override fun getSuraPageString(context: Context, page: Int) = error("Unused")
  override fun getPageSubtitle(context: Context, ayah: SuraAyah) = "Page 6, Juz' 1"
}
