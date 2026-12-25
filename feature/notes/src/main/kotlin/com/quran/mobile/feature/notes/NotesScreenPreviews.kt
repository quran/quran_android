package com.quran.mobile.feature.notes

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.notes.presenter.NotesState
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

@Preview("Light", widthDp = 360, heightDp = 640)
@Preview("Dark", widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("Arabic", widthDp = 360, heightDp = 640, locale = "ar")
@Preview("Large text", widthDp = 640, heightDp = 360, fontScale = 2f)
@Composable
private fun NotesScreenPreview() {
  val now = Clock.System.now()
  val range = NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))
  val state = NotesState(
    notes = listOf(
      Note("1", "**Review** these ayahs before the next lesson.", listOf(range), now - 15.minutes),
      Note("2", "أراجع هذه الآيات مع التفسير.", listOf(range), now - 2.hours),
      Note("3", "- Read\n- Listen\n- Repeat\n- Review", listOf(range), now - 5.hours)
    ),
    arabicText = mapOf(
      listOf(range) to "قَالَ يَا آدَمُ أَنْبِئْهُمْ بِأَسْمَائِهِمْ ٣٣ وَإِذْ قُلْنَا لِلْمَلَائِكَةِ ٣٤ وَقُلْنَا يَا آدَمُ ٣٥"
    ),
    eventSink = {}
  )
  QuranTheme {
    NotesScreen(state, PreviewQuranNaming, PreviewUthmaniTypeface)
  }
}

@Preview("Empty", widthDp = 360, heightDp = 640)
@Composable
private fun EmptyNotesPreview() {
  QuranTheme {
    NotesScreen(NotesState(emptyList(), emptyMap()) {}, PreviewQuranNaming, PreviewUthmaniTypeface)
  }
}
