package com.quran.mobile.feature.notes.presenter

import android.os.Parcel
import androidx.compose.foundation.text.input.delete
import androidx.compose.foundation.text.input.insert
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.retain.ManagedRetainedValuesStore
import androidx.compose.runtime.retain.withLocalRetainedValuesStore
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.runtime.withCompositionLocal
import androidx.compose.ui.text.TextRange
import app.cash.molecule.RecompositionMode
import app.cash.molecule.launchMolecule
import com.google.common.truth.Truth.assertThat
import com.quran.data.dao.NotesDao
import com.quran.data.model.QuranText
import com.quran.data.model.SuraAyah
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteBodyException
import com.quran.data.model.note.NoteRange
import com.quran.data.source.UthmaniAyahTextSource
import com.quran.mobile.feature.notes.state.NoteEditorDialog
import com.quran.mobile.feature.notes.state.NoteEditorError
import com.quran.mobile.feature.notes.state.NoteEditorEvent
import com.quran.mobile.feature.notes.state.NoteEditorResult
import com.quran.mobile.feature.notes.state.NoteEditorState
import com.quran.mobile.feature.notes.state.NoteEditorTarget
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.job
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class NoteEditorPresenterTest {
  private val range = NoteRange(SuraAyah(2, 285), SuraAyah(3, 2))
  private val saved = Note(
    "one", "Original", listOf(range, NoteRange(SuraAyah(1, 7), SuraAyah(1, 7))), Instant.fromEpochSeconds(123)
  )
  private val existing = NoteEditorTarget.Existing(saved.id)
  private val reading = existing.copy(startReading = true)
  private val new = NoteEditorTarget.New(range)
  private val dao = FakeNotesDao()
  private val arabic = FakeUthmaniSource()

  @Test fun `reading ignores other notes and Edit stops following even before the first keystroke`() = runTest {
    val other = saved.copy(id = "other")
    dao.notes.value = listOf(saved, other)
    val host = open(reading)
    val original = host.editor
    dao.notes.value = listOf(other.copy(body = "Changed"), saved.copy())
    runCurrent()
    assertThat(host.editor).isSameInstanceAs(original)

    val updated = saved.copy(body = "Latest version")
    dao.notes.value = listOf(updated)
    runCurrent()
    val latest = host.editor
    assertThat(latest.text.toString()).isEqualTo(updated.body)
    host.state.eventSink(NoteEditorEvent.Edit)
    dao.notes.value = emptyList()
    runCurrent()
    assertThat(dao.notes.subscriptionCount.value).isEqualTo(0)
    assertThat(host.state.error).isNull()
    assertThat(host.editor).isSameInstanceAs(latest)
    assertThat(host.state.canSave).isFalse()
  }

  @Test fun `a note removed elsewhere while reading dismisses the delete dialog and reports it missing`() = runTest {
    val host = open(reading)
    host.send(NoteEditorEvent.Delete)
    dao.notes.value = emptyList()
    runCurrent()
    assertThat(host.state.text).isNull()
    assertThat(host.state.dialog).isNull()
    assertThat(host.state.error).isEqualTo(NoteEditorError.NoteMissing)
    host.send(NoteEditorEvent.DismissError)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `a remote removal racing with Delete reports the missing note just once`() = runTest {
    val host = open(reading)
    host.send(NoteEditorEvent.Delete)
    dao.notes.value = emptyList()
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(dao.deletes).containsExactly(saved.id)
    assertThat(host.state.error).isEqualTo(NoteEditorError.NoteMissing)
    assertThat(host.state.text).isNull()
    host.send(NoteEditorEvent.DismissError)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `the reader's own deletion closes without reporting the note missing`() = runTest {
    val gate = CompletableDeferred<Unit>()
    dao.gate = gate
    val host = open(reading)
    host.send(NoteEditorEvent.Delete)
    assertThat(dao.notes.subscriptionCount.value).isEqualTo(1)
    // The removal can arrive before the screen redraws.
    dao.onDelete = { dao.notes.value = emptyList() }
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(host.state.isWriting).isTrue()
    assertThat(host.state.error).isNull()
    gate.complete(Unit)
    runCurrent()
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(host.state.error).isNull()
    assertThat(dao.deletes).containsExactly(saved.id)
  }

  @Test fun `process recreation reloads a reader but keeps the editor's unsaved draft`() = runTest {
    val savedReader = open(reading).destroy()
    dao.notes.value = null
    val reader = Host(this, reading, savedReader)
    assertThat(reader.state.isReading).isTrue()
    assertThat(reader.state.text).isNull()
    dao.notes.value = listOf(saved.copy(body = "Current version"))
    runCurrent()
    assertThat(reader.editor.text.toString()).isEqualTo("Current version")

    reader.send(NoteEditorEvent.Edit)
    reader.editor.edit { append(" local") }
    val savedEditor = reader.destroy()
    dao.notes.value = listOf(saved.copy(body = "Later version"))
    val editor = Host(this, reading, savedEditor)
    assertThat(editor.state.isReading).isFalse()
    assertThat(editor.editor.text.toString()).isEqualTo("Current version local")
    assertThat(editor.state.canSave).isTrue()
    assertThat(dao.loads).isEqualTo(2)
  }

  @Test fun `a new note starts empty and saves one inclusive range only on request`() = runTest {
    val host = open(new)
    assertThat(host.state.isNew).isTrue()
    assertThat(host.state.ranges).containsExactly(range)
    assertThat(host.state.updatedAt).isNull()
    assertThat(host.state.isEditable).isTrue()
    assertThat(host.state.minimumLengthHint).isNull()
    assertThat(host.state.canSave).isFalse()
    assertThat(host.state.showDelete).isFalse()
    host.send(NoteEditorEvent.Delete)
    assertThat(host.state.dialog).isNull()
    host.send(NoteEditorEvent.ConfirmDelete)
    host.send(NoteEditorEvent.Save)
    host.editor.edit { append(" 123🌙 ") }
    runCurrent()
    assertThat(host.state.minimumLengthHint).isEqualTo(6)
    assertThat(host.state.canSave).isFalse()
    host.send(NoteEditorEvent.Save)
    host.editor.edit { append("x") }
    runCurrent()
    assertThat(host.state.minimumLengthHint).isNull()
    assertThat(host.state.canSave).isTrue()
    assertThat(dao.writes).isEqualTo(0)
    host.send(NoteEditorEvent.Save)
    assertThat(dao.adds).containsExactly(" 123🌙 x" to range)
    assertThat(dao.writes).isEqualTo(1)
    assertThat(dao.loads).isEqualTo(0)
    assertThat(host.state.isDismissed).isTrue()
    assertThat(host.state.result).isEqualTo(NoteEditorResult.NewNoteSaved)
  }

  @Test fun `the editor numbers Uthmani ayat across suras in stored range order`() = runTest {
    dao.notes.value = null
    arabic.installed = true
    arabic.verses = listOf(
      QuranText(1, 7, "وَلَا الضَّالِّينَ"),
      QuranText(2, 285, "آمَنَ الرَّسُولُ"),
      QuranText(2, 286, "لَا يُكَلِّفُ اللَّهُ"),
      QuranText(3, 1, " الم "),
      QuranText(3, 2, "اللَّهُ لَا إِلَهَ إِلَّا هُوَ")
    )
    val host = open(existing)
    assertThat(host.state.text).isNull()
    assertThat(host.state.isEditable).isFalse()
    assertThat(host.state.error).isNull()
    dao.notes.value = listOf(saved.copy(id = "other", body = "Different"), saved)
    runCurrent()

    assertThat(host.state.isNew).isFalse()
    assertThat(host.state.ranges).isEqualTo(saved.ranges)
    assertThat(host.state.updatedAt).isEqualTo(saved.updatedAt)
    assertThat(host.editor.text.toString()).isEqualTo(saved.body)
    assertThat(host.state.arabicText).isEqualTo(
      "آمَنَ الرَّسُولُ ٢٨٥ لَا يُكَلِّفُ اللَّهُ ٢٨٦ الم ١ اللَّهُ لَا إِلَهَ إِلَّا هُوَ ٢ وَلَا الضَّالِّينَ ٧"
    )
    assertThat(arabic.requests).containsExactlyElementsIn(saved.ranges).inOrder()
    assertThat(host.state.showDelete).isTrue()
    assertThat(host.state.canSave).isFalse()

    host.editor.edit { append(" edit") }
    dao.notes.value = listOf(saved.copy(body = "Remote change"))
    runCurrent()
    assertThat(host.editor.text.toString()).isEqualTo("Original edit")
    assertThat(host.state.canSave).isTrue()
    host.send(NoteEditorEvent.Save)
    assertThat(dao.edits).containsExactly(saved.id to "Original edit")
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `a new note on one ayah omits the number`() = runTest {
    arabic.installed = true
    arabic.verses = listOf(QuranText(2, 1, " الم "))
    val ayah = SuraAyah(2, 1)
    val host = open(NoteEditorTarget.New(NoteRange(ayah, ayah)))
    assertThat(host.state.arabicText).isEqualTo("الم")
  }

  @Test fun `a long selection keeps only the start of the joined verses in state`() = runTest {
    arabic.installed = true
    val text = "ب".repeat(600)
    arabic.verses = listOf(QuranText(2, 33, text), QuranText(2, 34, text))
    val host = open(NoteEditorTarget.New(NoteRange(SuraAyah(2, 33), SuraAyah(2, 34))))
    assertThat(host.state.arabicText).isEqualTo("$text ٣٣ $text ٣٤".take(1_024))
  }

  @Test fun `a range with no verses omits the preview without blocking editing`() = runTest {
    arabic.installed = true
    val host = open(new)
    assertThat(arabic.requests).containsExactly(range)
    assertThat(host.state.arabicText).isNull()
    assertThat(host.state.isEditable).isTrue()
  }

  @Test fun `a missing Arabic database omits the preview without blocking editing`() = runTest {
    val host = open(existing)
    assertThat(arabic.requests).containsExactlyElementsIn(saved.ranges).inOrder()
    assertThat(host.state.arabicText).isNull()
    assertThat(host.state.isEditable).isTrue()
  }

  @Test fun `a short synced note can be deleted but cannot be saved unchanged`() = runTest {
    dao.notes.value = listOf(saved.copy(body = "short"))
    val host = open(existing)
    assertThat(host.state.minimumLengthHint).isNull()
    assertThat(host.state.showDelete).isTrue()
    assertThat(host.state.canSave).isFalse()
    host.send(NoteEditorEvent.Save)
    assertThat(dao.writes).isEqualTo(0)
    host.send(NoteEditorEvent.Delete)
    assertThat(host.state.dialog).isEqualTo(NoteEditorDialog.DeleteNote)
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(dao.deletes).containsExactly(saved.id)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `leading and trailing whitespace never overwrite a newer version or prompt on close`() = runTest {
    val host = open(existing)
    host.editor.edit { append(" \n") }
    host.editor.edit { insert(0, "  ") }
    dao.notes.value = listOf(saved.copy(body = "Remote change"))
    runCurrent()
    assertThat(host.state.canSave).isFalse()
    host.send(NoteEditorEvent.Save)
    host.send(NoteEditorEvent.Close)
    assertThat(dao.writes).isEqualTo(0)
    assertThat(host.state.dialog).isNull()
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `an unavailable preview does not prevent saving mixed language paragraphs`() = runTest {
    arabic.installed = true
    arabic.failure = IllegalStateException()
    val host = open(new)
    assertThat(host.state.arabicText).isNull()
    assertThat(host.state.error).isNull()
    val body = "الحمد لله\nEnglish text"
    host.editor.edit { append(body) }
    host.send(NoteEditorEvent.Save)
    assertThat(dao.adds).containsExactly(body to range)
  }

  @Test fun `opening Markdown and moving the cursor or closing never writes`() = runTest {
    val body = "  _Original_\n1. **First**\n   - second  "
    dao.notes.value = listOf(saved.copy(body = body))
    val host = open(existing)
    assertThat(host.editor.text.toString()).isEqualTo(body)
    assertThat(host.state.canSave).isFalse()
    assertThat(dao.writes).isEqualTo(0)
    host.editor.edit { selection = TextRange(4) }
    runCurrent()
    assertThat(host.state.canSave).isFalse()
    host.send(NoteEditorEvent.Save)
    host.send(NoteEditorEvent.Close)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(host.state.dialog).isNull()
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `closing an empty new note exits immediately`() = runTest {
    val host = open(new)
    host.send(NoteEditorEvent.Close)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(host.state.dialog).isNull()
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `back right after typing asks whether to keep or discard a short draft`() = runTest {
    val host = open(new)
    val sink = host.state.eventSink
    host.editor.edit { append("a") }
    sink(NoteEditorEvent.Close)
    runCurrent()
    assertThat(host.state.dialog).isEqualTo(NoteEditorDialog.DiscardChanges)
    assertThat(host.state.isDismissed).isFalse()
    host.send(NoteEditorEvent.DismissDialog)
    assertThat(host.state.dialog).isNull()
    assertThat(host.state.isEditable).isTrue()
    assertThat(host.editor.text.toString()).isEqualTo("a")
    host.send(NoteEditorEvent.Close)
    host.send(NoteEditorEvent.ConfirmDiscard)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `a restored draft keeps selection ranges and the original baseline without a second load`() = runTest {
    val host = open(existing)
    host.editor.edit { append(" local") }
    host.editor.edit { selection = TextRange(5, 2) }
    val restored = host.destroy()
    dao.notes.value = listOf(saved.copy(body = "Another version"))
    val reopened = Host(this, existing, restored)
    assertThat(dao.loads).isEqualTo(1)
    assertThat(reopened.state.text).isNotSameInstanceAs(host.state.text)
    assertThat(reopened.state.ranges).isEqualTo(saved.ranges)
    assertThat(reopened.state.updatedAt).isEqualTo(saved.updatedAt)
    assertThat(reopened.editor.text.toString()).isEqualTo("Original local")
    assertThat(reopened.editor.selection).isEqualTo(TextRange(5, 2))
    assertThat(reopened.state.canSave).isTrue()
    reopened.editor.setTextAndPlaceCursorAtEnd(saved.body)
    runCurrent()
    assertThat(reopened.state.canSave).isFalse()
    reopened.send(NoteEditorEvent.Close)
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `a full note on five thousand lines fits in saved state`() = runTest {
    dao.notes.value = listOf(saved.copy(body = "a\n".repeat(4_999) + "ab"))
    val host = open(existing)
    assertThat(host.editor.text.toString()).hasLength(10_000)
    val restored = host.recreate()
    assertThat(host.savedBytes).isLessThan(64 * 1024)
    assertThat(restored.editor.text.toString()).isEqualTo(host.editor.text.toString())
    assertThat(restored.state.canSave).isFalse()
  }

  @Test fun `ten thousand Arabic characters and a selection fit in saved state`() = runTest {
    val body = "قرآن".repeat(2_500)
    dao.notes.value = listOf(saved.copy(body = body))
    val host = open(existing)
    host.editor.edit { selection = TextRange(5_000, 10_000) }
    val restored = host.recreate()
    assertThat(host.savedBytes).isLessThan(64 * 1024)
    assertThat(restored.editor.text.toString()).isEqualTo(body)
    assertThat(restored.editor.selection).isEqualTo(TextRange(5_000, 10_000))
    assertThat(restored.state.canSave).isFalse()
  }

  @Test fun `a full length paste fits in saved state and remains editable after restore`() = runTest {
    val host = open(new)
    val paste = "a".repeat(NoteEditorState.MAX_INPUT_LENGTH)
    host.editor.edit { append(paste) }
    runCurrent()
    val restored = host.recreate()
    assertThat(host.savedBytes).isLessThan(64 * 1024)
    assertThat(restored.editor.text.toString()).isEqualTo(paste)
    assertThat(restored.state.isEditable).isTrue()
    restored.editor.edit { delete(10_000, length) }
    restored.send(NoteEditorEvent.Save)
    assertThat(dao.adds).containsExactly(paste.take(10_000) to range)
  }

  @Test fun `a full paste and the original note fit together in saved state`() = runTest {
    val random = Random(123)
    fun randomText(length: Int) = CharArray(length) { random.nextInt(0x3000, 0xd800).toChar() }.concatToString()
    dao.notes.value = listOf(saved.copy(body = randomText(10_000)))
    val host = open(existing)
    val paste = randomText(NoteEditorState.MAX_INPUT_LENGTH)
    host.editor.setTextAndPlaceCursorAtEnd(paste)
    runCurrent()
    val restored = host.recreate()
    assertThat(host.savedBytes).isLessThan(64 * 1024)
    assertThat(restored.editor.text.toString()).isEqualTo(paste)
    assertThat(restored.state.canSave).isTrue()
  }

  @Test fun `saving blocks edits and closing and survives rotation without another write`() = runTest {
    val gate = CompletableDeferred<Unit>()
    dao.gate = gate
    val host = open(new)
    val sink = host.state.eventSink
    host.editor.edit { append("Latest draft") }
    sink(NoteEditorEvent.Save)
    sink(NoteEditorEvent.Save)
    sink(NoteEditorEvent.Close)
    runCurrent()
    assertThat(host.state.result).isNull()
    assertThat(host.state.isWriting).isTrue()
    assertThat(host.state.isEditable).isFalse()
    assertThat(host.state.canSave).isFalse()
    assertThat(host.state.dialog).isNull()
    assertThat(host.state.isDismissed).isFalse()
    assertThat(dao.adds).containsExactly("Latest draft" to range)

    val reopened = host.recreate()
    assertThat(reopened.state.isWriting).isTrue()
    assertThat(reopened.state.isEditable).isFalse()
    reopened.send(NoteEditorEvent.Save)
    reopened.send(NoteEditorEvent.Close)
    assertThat(reopened.state.dialog).isNull()
    assertThat(reopened.state.isDismissed).isFalse()
    gate.complete(Unit)
    runCurrent()
    assertThat(reopened.state.isWriting).isFalse()
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.NewNoteSaved)
    reopened.send(NoteEditorEvent.Save)
    assertThat(dao.writes).isEqualTo(1)
  }

  @Test fun `a save completing between hosts dismisses the new host without saving again`() = runTest {
    val gate = CompletableDeferred<Unit>()
    dao.gate = gate
    val host = open(new)
    host.editor.edit { append("New note") }
    host.send(NoteEditorEvent.Save)
    val restored = host.destroy()
    gate.complete(Unit)
    runCurrent()

    val reopened = Host(this, new, restored, host.retained)
    assertThat(reopened.state.isDismissed).isTrue()
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.NewNoteSaved)
    assertThat(reopened.state.isWriting).isFalse()
    reopened.send(NoteEditorEvent.Save)
    assertThat(dao.adds).containsExactly("New note" to range)
  }

  @Test fun `a save failing between hosts preserves the draft and a retry writes the latest edit`() = runTest {
    val gate = CompletableDeferred<Unit>()
    dao.gate = gate
    dao.failure = IllegalStateException()
    val host = open(existing)
    host.editor.edit { append(" edit") }
    host.send(NoteEditorEvent.Save)
    val restored = host.destroy()
    gate.complete(Unit)
    runCurrent()

    val reopened = Host(this, existing, restored, host.retained)
    assertThat(reopened.state.isDismissed).isFalse()
    assertThat(reopened.state.isEditable).isTrue()
    assertThat(reopened.state.canSave).isTrue()
    assertThat(reopened.state.error).isEqualTo(NoteEditorError.SaveFailed)
    assertThat(reopened.editor.text.toString()).isEqualTo("Original edit")
    reopened.send(NoteEditorEvent.DismissError)
    assertThat(reopened.state.error).isNull()
    dao.failure = null
    reopened.editor.edit { append(" again") }
    reopened.send(NoteEditorEvent.Save)
    assertThat(dao.edits).containsExactly(saved.id to "Original edit", saved.id to "Original edit again").inOrder()
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `a refused length reports the limit and leaves the draft open`() = runTest {
    val host = open(new)
    val body = "a".repeat(9_999) + "🌙"
    host.editor.edit { append(body) }
    dao.failure = NoteBodyException.TooLong(10_000)
    host.send(NoteEditorEvent.Save)
    assertThat(host.state.error).isEqualTo(NoteEditorError.TooLong(10_000))
    assertThat(host.editor.text.toString()).isEqualTo(body)
    assertThat(host.state.isEditable).isTrue()
    assertThat(host.state.isDismissed).isFalse()
    host.editor.setTextAndPlaceCursorAtEnd("shorter")
    dao.failure = NoteBodyException.TooShort(8)
    host.send(NoteEditorEvent.Save)
    assertThat(host.state.error).isEqualTo(NoteEditorError.TooShort(8))
    assertThat(host.state.isDismissed).isFalse()
  }

  @Test fun `a note missing on first load cannot become a new note`() = runTest {
    dao.notes.value = emptyList()
    val host = open(existing)
    assertThat(host.state.error).isEqualTo(NoteEditorError.NoteMissing)
    assertThat(host.state.isEditable).isFalse()
    assertThat(host.state.canSave).isFalse()
    assertThat(host.state.showDelete).isFalse()
    val reopened = host.recreate()
    assertThat(reopened.state.error).isEqualTo(NoteEditorError.NoteMissing)
    assertThat(dao.loads).isEqualTo(1)
    reopened.send(NoteEditorEvent.Save)
    reopened.send(NoteEditorEvent.Close)
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `a failed load shows an error and allows leaving without a draft`() = runTest {
    dao.loadFailure = IllegalStateException()
    val host = open(existing)
    assertThat(host.state.error).isEqualTo(NoteEditorError.LoadFailed)
    assertThat(host.state.isEditable).isFalse()
    host.send(NoteEditorEvent.DismissError)
    assertThat(host.state.result).isEqualTo(NoteEditorResult.Closed)
    assertThat(dao.writes).isEqualTo(0)
  }

  @Test fun `a note deleted elsewhere keeps the local edits and never falls back to add`() = runTest {
    val host = open(existing)
    host.editor.edit { append(" local") }
    dao.notes.value = emptyList()
    runCurrent()
    host.send(NoteEditorEvent.Save)
    assertThat(dao.edits).containsExactly(saved.id to "Original local")
    assertThat(dao.adds).isEmpty()
    assertThat(host.state.error).isEqualTo(NoteEditorError.NoteMissing)
    assertThat(host.state.isDismissed).isFalse()
    assertThat(host.editor.text.toString()).isEqualTo("Original local")
    host.send(NoteEditorEvent.Close)
    assertThat(host.state.dialog).isEqualTo(NoteEditorDialog.DiscardChanges)
  }

  @Test fun `delete needs confirmation and a running delete blocks all writes through rotation`() = runTest {
    val gate = CompletableDeferred<Unit>()
    dao.gate = gate
    val host = open(existing)
    host.editor.setTextAndPlaceCursorAtEnd("abc")
    runCurrent()
    assertThat(host.state.showDelete).isFalse()
    assertThat(host.state.minimumLengthHint).isEqualTo(6)
    host.editor.edit { append("def") }
    host.send(NoteEditorEvent.ConfirmDelete)
    host.send(NoteEditorEvent.Delete)
    assertThat(host.state.dialog).isEqualTo(NoteEditorDialog.DeleteNote)
    host.send(NoteEditorEvent.DismissDialog)
    assertThat(host.state.dialog).isNull()
    assertThat(dao.writes).isEqualTo(0)
    host.send(NoteEditorEvent.Delete)
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(host.state.result).isNull()
    assertThat(host.state.isWriting).isTrue()
    assertThat(host.state.isDismissed).isFalse()
    assertThat(host.state.dialog).isNull()
    assertThat(host.state.isEditable).isFalse()

    val reopened = host.recreate()
    reopened.send(NoteEditorEvent.Save)
    reopened.send(NoteEditorEvent.ConfirmDelete)
    reopened.send(NoteEditorEvent.Close)
    assertThat(reopened.state.isDismissed).isFalse()
    gate.complete(Unit)
    runCurrent()
    assertThat(dao.deletes).containsExactly(saved.id)
    assertThat(dao.writes).isEqualTo(1)
    assertThat(reopened.state.result).isEqualTo(NoteEditorResult.Closed)
  }

  @Test fun `a failed delete or an already missing note cannot silently discard edits`() = runTest {
    val host = open(existing)
    host.editor.edit { append(" changed") }
    dao.failure = IllegalStateException()
    host.send(NoteEditorEvent.Delete)
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(host.state.error).isEqualTo(NoteEditorError.DeleteFailed)
    assertThat(host.state.isEditable).isTrue()
    dao.failure = null
    dao.notes.value = emptyList()
    host.send(NoteEditorEvent.Delete)
    host.send(NoteEditorEvent.ConfirmDelete)
    assertThat(host.state.error).isEqualTo(NoteEditorError.NoteMissing)
    assertThat(host.state.isDismissed).isFalse()
    assertThat(host.editor.text.toString()).isEqualTo("Original changed")
  }

  private fun TestScope.open(target: NoteEditorTarget) = Host(this, target)

  private inner class Host(
    private val test: TestScope,
    private val target: NoteEditorTarget,
    restored: Map<String, List<Any?>>? = null,
    val retained: ManagedRetainedValuesStore = ManagedRetainedValuesStore()
  ) {
    private val registry = SaveableStateRegistry(restored) { true }
    private val scope = CoroutineScope(
      test.backgroundScope.coroutineContext + Job(test.backgroundScope.coroutineContext.job)
    )
    private val states = scope.launchMolecule(RecompositionMode.Immediate) {
      withLocalRetainedValuesStore(retained) {
        withCompositionLocal(LocalSaveableStateRegistry provides registry) {
          val presenter = rememberNoteEditorPresenter(target, dao, arabic, test.backgroundScope)
          val moleculeScope = rememberCoroutineScope()
          remember { moleculeScope.launchMolecule(RecompositionMode.ContextClock) { presenter.present() } }
        }
      }
    }.value

    init {
      test.runCurrent()
    }

    val state get() = states.value
    val editor get() = checkNotNull(state.text)

    fun send(event: NoteEditorEvent) {
      state.eventSink(event)
      test.runCurrent()
    }

    fun recreate() = Host(test, target, destroy(), retained)

    var savedBytes = 0
      private set

    fun destroy(): Map<String, List<Any?>> {
      val parcel = Parcel.obtain()
      return try {
        parcel.writeMap(registry.performSave())
        savedBytes = parcel.dataSize()
        scope.cancel()
        test.runCurrent()
        parcel.setDataPosition(0)
        checkNotNull(parcel.readHashMap(javaClass.classLoader, String::class.java, List::class.java))
      } finally {
        parcel.recycle()
      }
    }
  }

  private inner class FakeNotesDao : NotesDao {
    val notes = MutableStateFlow<List<Note>?>(listOf(saved))
    val adds = mutableListOf<Pair<String, NoteRange>>()
    val edits = mutableListOf<Pair<String, String>>()
    val deletes = mutableListOf<String>()
    val writes get() = adds.size + edits.size + deletes.size
    var loads = 0
    var gate: CompletableDeferred<Unit>? = null
    var onDelete = {}
    var failure: Exception? = null
    var loadFailure: Exception? = null

    override fun notesFlow() = notes.filterNotNull().onStart {
      loads++
      loadFailure?.let { throw it }
    }

    override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) {
      adds += body to NoteRange(start, end)
      write()
    }

    override suspend fun updateNote(id: String, body: String) {
      edits += id to body
      write()
      require(notes.value.orEmpty().any { it.id == id })
    }

    override suspend fun deleteNote(id: String): Boolean {
      deletes += id
      val existed = notes.value.orEmpty().any { it.id == id }
      onDelete()
      write()
      return existed
    }

    private suspend fun write() {
      gate?.await()
      failure?.let { throw it }
    }
  }

  private class FakeUthmaniSource : UthmaniAyahTextSource {
    var installed = false
    var failure: Exception? = null
    var verses = emptyList<QuranText>()
    val requests = mutableListOf<NoteRange>()

    override suspend fun getUthmaniVerses(start: SuraAyah, end: SuraAyah): List<QuranText> {
      requests += NoteRange(start, end)
      if (!installed) return emptyList()
      failure?.let { throw it }
      return verses.filter { SuraAyah(it.sura, it.ayah) in start..end }
    }
  }
}
