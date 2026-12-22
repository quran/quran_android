package com.quran.mobile.feature.notes

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.AR_BASMALLAH
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.source.ArabicShareTextSource
import com.quran.mobile.feature.notes.sheet.PreviewQuranNaming
import com.quran.page.common.data.QuranNaming
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class NotesShareTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val data = EditorData().apply { installed = false }
  private val naming = object : QuranNaming by PreviewQuranNaming {
    override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = "Surah $sura"
  }
  private val crossing = NoteRange(SuraAyah(1, 7), SuraAyah(2, 1))
  private val single = NoteRange(SuraAyah(2, 3), SuraAyah(2, 3))
  private val note = data.note.copy(ranges = listOf(crossing, single))

  @Test fun `formatted notes share every range with the same ayah numbering and references as Share Ayah Text`() = runTest {
    val source = object : ArabicShareTextSource by data {
      override suspend fun hasArabicSearchDatabase() = true
      override suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah): List<QuranText> {
        assertThat(Looper.myLooper()).isNotEqualTo(Looper.getMainLooper())
        return when (NoteRange(start, end)) {
          crossing -> listOf(QuranText(1, 7, "الأخيرة"), QuranText(2, 1, "$AR_BASMALLAH الم"))
          single -> listOf(QuranText(2, 3, " الَّذِينَ يُؤْمِنُونَ "))
          else -> emptyList()
        }
      }
    }
    val first = note.copy(body = "**Review** _today_\n- **Read**\n* اسمع\n1. *أولاً*\n2. Repeat")
    val second = data.note.copy(body = "\n2 * 3\n\nمراجعة\n")
    val send = notesShareIntent(context, listOf(first, second), source, naming) { error("Unexpected file") }
    assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(
      "Review today\n• Read\n• اسمع\n1. أولاً\n2. Repeat\n\n" +
        "{ الأخيرة (7) الم (1) }\n[Surah 1: 7 - Surah 2: 1]\n\n" +
        "{ الَّذِينَ يُؤْمِنُونَ }\n[Surah 2: 3]\n\n\n\n" +
        "2 * 3\n\nمراجعة\n\nSurah 2, Ayahs 33–35"
    )
  }

  @Test fun `nested lists keep their indentation`() = runTest {
    val nested = note.copy(body = "1. Parent\n   1. **Child**\n   - مثال\n2. Next", ranges = emptyList())
    val send = notesShareIntent(context, listOf(nested), data, naming) { error("Unexpected file") }
    assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo("1. Parent\n   1. Child\n   ◦ مثال\n2. Next")
  }

  @Test fun `deeply nested quotes and lists keep the original text if the parser runs out of stack`() {
    for ((marker, parsed) in listOf("> " to "hello", "- " to "▪ hello")) {
      val body = marker.repeat(4800) + "hello"
      assertThat(plainNoteText(body)).isAnyOf(parsed, body)
    }
  }

  @Test fun `a carriage return in code does not shift list indentation`() {
    val body = "hello `a\rb`\n1. Other\n   - End"
    assertThat(plainNoteText(body)).isEqualTo("hello a\rb\n1. Other\n   ◦ End")
  }

  @Test fun `a range only partly in this mushaf is named instead of quoted in part`() = runTest {
    val source = object : ArabicShareTextSource by data {
      override suspend fun hasArabicSearchDatabase() = true
      override suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah) = listOf(QuranText(5, 120, "لِلَّهِ"))
    }
    val partial = note.copy(ranges = listOf(NoteRange(SuraAyah(5, 120), SuraAyah(5, 122))))
    val send = notesShareIntent(context, listOf(partial), source, naming) { error("Unexpected file") }
    assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo("First note\n\nSurah 5, Ayahs 120–122")
  }

  @Test fun `without a database the full range name replaces Arabic`() = runTest {
    val send = notesShareIntent(context, listOf(note), data, naming) { error("Unexpected file") }
    assertThat(send.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(
      "First note\n\nSurah 1, Ayah 7 – Surah 2, Ayah 1, Surah 2, Ayah 3"
    )
  }

  @Test fun `the inline limit includes references and separators in UTF-16 units`() = runTest {
    val range = "\n\nSurah 2, Ayah 3"
    val body = "ب".repeat(10_000 - range.length - 4)
    val notes = List(10) { note.copy(id = "$it", ranges = listOf(single), body = body) }
    val last = notes.last().copy(body = body + "🌙🌙")
    val exact = notes.dropLast(1) + last
    val text = exact.joinToString("\n\n\n\n") { it.body + range }
    assertThat(text.length).isEqualTo(100_000)
    val inline = notesShareIntent(context, exact, data, naming) { error("Unexpected file") }
    assertThat(inline.getStringExtra(Intent.EXTRA_TEXT)).isEqualTo(text)
    assertThat(inline.hasExtra(Intent.EXTRA_STREAM)).isFalse()

    val over = notes.dropLast(1) + last.copy(body = last.body + "ب")
    assertThat(fileShare(over).readText()).isEqualTo(over.joinToString("\n\n\n\n") { it.body + range })
  }

  @Test fun `hundreds of long notes stream to unique private files without overwriting an earlier share`() = runTest {
    val body = "مراجعة ".repeat(1_400)
    val notes = List(200) { note.copy(id = "$it", ranges = listOf(single), body = "$it $body!") }
    val first = fileShare(notes)
    val second = fileShare(notes.take(12))
    assertThat(first).isNotEqualTo(second)
    assertThat(first.readText()).isEqualTo(notes.joinToString("\n\n\n\n") { it.body + "\n\nSurah 2, Ayah 3" })
    first.parentFile!!.setLastModified(1L)
    notesShareIntent(context, listOf(note), data, naming) { error("Unexpected file") }
    assertThat(first.exists()).isFalse()
    assertThat(second.exists()).isTrue()
  }

  @Test fun `cancelling during a range read removes the partial file`() = runTest {
    val started = CompletableDeferred<Unit>()
    val source = object : ArabicShareTextSource by data {
      override suspend fun hasArabicSearchDatabase() = true
      override suspend fun getSharedVerses(start: SuraAyah, end: SuraAyah): List<QuranText> {
        started.complete(Unit)
        awaitCancellation()
      }
    }
    val long = note.copy(body = "a".repeat(10_000), ranges = emptyList())
    val job = launch {
      notesShareIntent(context, List(11) { long } + note, source, naming) { error("Unexpected file") }
    }
    started.await()
    val directory = File(context.cacheDir, "note-shares")
    assertThat(directory.listFiles()).hasLength(1)
    job.cancelAndJoin()
    assertThat(directory.listFiles()).isEmpty()
  }

  private suspend fun fileShare(notes: List<Note>): File {
    lateinit var output: File
    val uri = Uri.parse("content://test.fileprovider/notes/notes.txt")
    val send = notesShareIntent(context, notes, data, naming) {
      output = it
      uri
    }
    assertThat(output.parentFile?.parentFile).isEqualTo(File(context.cacheDir, "note-shares"))
    assertThat(output.name).isEqualTo("notes.txt")
    assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
    assertThat(send.type).isEqualTo("text/plain")
    assertThat(send.hasExtra(Intent.EXTRA_TEXT)).isFalse()
    assertThat(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java)).isEqualTo(uri)
    assertThat(send.clipData?.getItemAt(0)?.uri).isEqualTo(uri)
    assertThat(send.flags).isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val chooser = Intent.createChooser(send, "Share")
    assertThat(chooser.clipData?.getItemAt(0)?.uri).isEqualTo(uri)
    assertThat(chooser.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION).isNotEqualTo(0)
    return output
  }
}
