package com.quran.mobile.feature.notes

import android.content.res.Configuration
import android.graphics.Typeface
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.NoteRange
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import com.quran.mobile.feature.notes.state.NoteEditorState
import com.quran.page.common.data.UthmaniTypefaceProvider
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours

@Preview("Light", widthDp = 360, heightDp = 640)
@Preview("Dark", widthDp = 360, heightDp = 640, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview("Arabic", widthDp = 360, heightDp = 640, locale = "ar")
@Preview("Large text", widthDp = 360, heightDp = 480, fontScale = 2f)
@Composable
private fun NoteEditorScreenPreview() = NotePreview(isReading = false)

@Preview("Reading", widthDp = 360, heightDp = 640)
@Composable
private fun ReadingNotePreview() = NotePreview(isReading = true)

@Composable
private fun NotePreview(isReading: Boolean) {
  val state = NoteEditorState(
    text = rememberTextFieldState("**Review** these ayahs before the next lesson.\nأراجع هذه الآيات مع التفسير."),
    ranges = listOf(NoteRange(SuraAyah(2, 33), SuraAyah(2, 35))),
    updatedAt = Clock.System.now() - 2.hours,
    arabicText = "قَالَ يَا آدَمُ أَنْبِئْهُمْ بِأَسْمَائِهِمْ",
    isNew = false,
    isReading = isReading,
    isWriting = false,
    result = null,
    canSave = !isReading,
    minimumLengthHint = null,
    dialog = null,
    error = null,
    eventSink = {}
  )
  QuranTheme {
    NoteEditorScreen(state, PreviewQuranNaming, PreviewUthmaniTypeface)
  }
}

internal val PreviewUthmaniTypeface = UthmaniTypefaceProvider { Typeface.DEFAULT }
