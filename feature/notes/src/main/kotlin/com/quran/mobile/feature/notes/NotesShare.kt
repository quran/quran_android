package com.quran.mobile.feature.notes

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.source.ArabicShareTextSource
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.formatArabicVerses
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedWriter
import java.io.File
import java.util.UUID
import kotlin.time.Duration.Companion.days

// The chooser can parcel the UTF-16 text twice, in the extra and in ClipData.
private const val MAX_INLINE_CHARS = 100_000

internal suspend fun notesShareIntent(
  context: Context,
  notes: List<Note>,
  source: ArabicShareTextSource,
  naming: QuranNaming,
  fileUri: (File) -> Uri
): Intent = withContext(Dispatchers.IO) {
  val directory = File(context.cacheDir, "note-shares")
  val cutoff = System.currentTimeMillis() - 1.days.inWholeMilliseconds
  directory.listFiles()?.forEach { if (it.lastModified() < cutoff) it.deleteRecursively() }

  val buffer = StringBuilder()
  var file: File? = null
  var writer: BufferedWriter? = null

  fun write(text: String) {
    ensureActive()
    if (writer == null && buffer.length + text.length > MAX_INLINE_CHARS) {
      // the receiving app shows the file's name, so only its folder is unique
      val output = File(File(directory, UUID.randomUUID().toString()).apply { mkdirs() }, "notes.txt")
      file = output
      writer = output.bufferedWriter()
      writer.append(buffer)
    }
    (writer ?: buffer).append(text)
  }

  val send = Intent(Intent.ACTION_SEND).setType("text/plain")
  try {
    try {
      writeNotes(context, notes, source, naming, ::write)
    } finally {
      writer?.close()
    }
    ensureActive()
    val output = file
    if (output == null) {
      send.putExtra(Intent.EXTRA_TEXT, buffer.toString())
    } else {
      val uri = fileUri(output)
      send.putExtra(Intent.EXTRA_STREAM, uri)
      send.clipData = ClipData.newRawUri(null, uri)
      send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
  } catch (exception: Exception) {
    file?.parentFile?.deleteRecursively()
    throw exception
  }
}

private suspend fun writeNotes(
  context: Context,
  notes: List<Note>,
  source: ArabicShareTextSource,
  naming: QuranNaming,
  write: (String) -> Unit
) {
  val installed = readArabic { source.hasArabicSearchDatabase() } == true
  for ((index, note) in notes.withIndex()) {
    if (index > 0) write("\n\n\n\n")
    write(plainNoteText(note.body).trim('\n'))
    if (note.ranges.isEmpty()) continue
    if (!installed) {
      write("\n\n")
      write(naming.noteRangesName(context, note.ranges))
      continue
    }
    for (range in note.ranges) {
      write("\n\n")
      val verses = readArabic { source.getSharedVerses(range.start, range.end) }
      // Another mushaf's counting can hold only part of the range.
      val found = verses?.map { SuraAyah(it.sura, it.ayah) }.orEmpty()
      if (verses == null || found.firstOrNull() != range.start || found.last() != range.end) {
        write(naming.noteRangeName(context, range))
      } else {
        write(naming.formatArabicVerses(context, verses))
      }
    }
  }
}

private inline fun <T> readArabic(read: () -> T): T? = try {
  read()
} catch (exception: CancellationException) {
  throw exception
} catch (_: Exception) {
  null
}
