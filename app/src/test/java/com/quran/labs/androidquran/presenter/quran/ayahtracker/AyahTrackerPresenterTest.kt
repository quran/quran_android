package com.quran.labs.androidquran.presenter.quran.ayahtracker

import android.app.Activity
import android.app.Application
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.dao.NotesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.highlight.HighlightType
import com.quran.data.model.note.Note
import com.quran.data.model.note.NoteRange
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.SelectionIndicator
import com.quran.data.model.selection.SelectionRectangle
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.audio.repository.AudioStatusRepository
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeHighlightsDao
import com.quran.labs.androidquran.fakes.FakeQuranFileUtils
import com.quran.labs.androidquran.fakes.FakeReadingBookmarksDao
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener.EventType
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.labs.androidquran.ui.translation.TranslationView
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.view.AyahNumberView
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.reading.common.ReadingEventPresenter
import com.quran.recitation.events.RecitationEventPresenter
import com.quran.recitation.presenter.RecitationHighlightsPresenter
import com.quran.recitation.presenter.RecitationPopupPresenter
import com.quran.recitation.presenter.RecitationPresenter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.time.Instant

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class AyahTrackerPresenterTest {
  private val quranInfo = QuranInfo(MadaniDataSource())
  private val readingEventPresenter = ReadingEventPresenter(quranInfo)
  private val page = FakePage()
  private val bookmarks = FakeBookmarksDao()
  private val readingBookmarks = FakeReadingBookmarksDao()
  private val notes = MutableStateFlow<List<Note>?>(null)
  private lateinit var activity: Activity
  private lateinit var presenter: AyahTrackerPresenter

  @Before
  fun setup() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    QuranSettings.setInstance(null)
    val context = ApplicationProvider.getApplicationContext<Application>()
    activity = Robolectric.buildActivity(Activity::class.java).get()
    presenter = AyahTrackerPresenter(
      quranInfo,
      FakeQuranFileUtils.create(context),
      QuranDisplayData(quranInfo),
      QuranSettings.getInstance(context),
      readingEventPresenter,
      bookmarks,
      FakeHighlightsDao(),
      readingBookmarks,
      object : NotesDao {
        override fun notesFlow() = notes.filterNotNull()
        override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) = error("Unexpected add")
        override suspend fun updateNote(id: String, body: String) = error("Unexpected update")
        override suspend fun deleteNote(id: String) = error("Unexpected delete")
      },
      AudioStatusRepository(),
      NoRecitation,
      RecitationEventPresenter(),
      NoRecitationPopup,
      NoRecitationHighlights
    )
    presenter.bind(page)
  }

  @After
  fun tearDown() {
    presenter.unbind(page)
    QuranSettings.setInstance(null)
    Dispatchers.resetMain()
  }

  @Test
  @Config(qualifiers = "mdpi")
  fun `both translation pages update the full ayah description as notes change`() {
    val timestamp = Instant.fromEpochSeconds(1)
    val first = translationView(1, 7)
    val second = translationView(2, 1)
    bookmarks.setBookmarks(listOf(Bookmark("bookmark", 1, 7, 1)))
    readingBookmarks.setReadingBookmark(AyahReadingBookmark(ReadingBookmarkType.TEAL, 1, 7, timestamp))
    presenter.unbind(page)
    page.items = arrayOf(
      AyahTranslationTrackerItem(1, quranInfo, first),
      AyahTranslationTrackerItem(2, quranInfo, second)
    )
    presenter.bind(page)
    assertThat(first.ayahDescription()).isEqualTo("1:7, Reading bookmark: Teal, Favorites")

    val range = NoteRange(SuraAyah(1, 7), SuraAyah(2, 1))
    val note = Note("a", "Text", listOf(range), timestamp)
    notes.value = listOf(note)
    assertThat(first.ayahDescription()).isEqualTo("1:7, Reading bookmark: Teal, Favorites, Note")
    assertThat(second.ayahDescription()).isEqualTo("2:1, Note")

    notes.value = listOf(note, note.copy(id = "b"))
    assertThat(first.ayahDescription()).isEqualTo("1:7, Reading bookmark: Teal, Favorites, 2 notes")

    notes.value = listOf(note.copy(body = "Edited", ranges = listOf(NoteRange(range.end, range.end))))
    assertThat(first.ayahDescription()).isEqualTo("1:7, Reading bookmark: Teal, Favorites")
    assertThat(second.ayahDescription()).isEqualTo("2:1, Note")

    notes.value = emptyList()
    assertThat(second.ayahDescription()).isEqualTo("2:1")
  }

  private fun translationView(sura: Int, ayah: Int): TranslationView {
    val verse = QuranAyahInfo(sura, ayah, null, emptyList(), quranInfo.getAyahId(sura, ayah))
    return TranslationView(activity).apply {
      setVerses(QuranDisplayData(quranInfo), emptyList(), listOf(verse))
    }
  }

  private fun TranslationView.ayahDescription(): CharSequence {
    measure(
      View.MeasureSpec.makeMeasureSpec(180, View.MeasureSpec.EXACTLY),
      View.MeasureSpec.makeMeasureSpec(320, View.MeasureSpec.EXACTLY)
    )
    layout(0, 0, 180, 320)
    return findViewById<AyahNumberView>(R.id.ayah_number).contentDescription
  }

  @Test
  fun `long press selects the ayah and shows the menu once the finger lifts`() {
    touch(EventType.LONG_PRESS, ayah = 3)
    assertThat(selection).isEqualTo(AyahSelection.Ayah(SuraAyah(1, 3)))

    touch(EventType.LONG_PRESS_END, ayah = 3)
    assertThat(selection).isEqualTo(AyahSelection.Ayah(SuraAyah(1, 3), position(3, 3)))
  }

  @Test
  fun `dragging selects from the pressed ayah in either direction`() {
    touch(EventType.LONG_PRESS, ayah = 3)
    touch(EventType.LONG_PRESS_DRAG, ayah = 5)
    assertThat(selection).isEqualTo(range(3, 5))

    touch(EventType.LONG_PRESS_DRAG, ayah = 2)
    assertThat(selection).isEqualTo(range(2, 3))

    touch(EventType.LONG_PRESS_END, ayah = 2)
    assertThat(selection).isEqualTo(range(2, 3, position(2, 3)))
  }

  @Test
  fun `dragging back removes the highlight from the dropped ayat`() {
    touch(EventType.LONG_PRESS, ayah = 3)
    touch(EventType.LONG_PRESS_DRAG, ayah = 5)
    assertThat(page.selected).containsExactly("1:3", "1:4", "1:5")

    touch(EventType.LONG_PRESS_DRAG, ayah = 4)
    assertThat(page.selected).containsExactly("1:3", "1:4")

    touch(EventType.LONG_PRESS_DRAG, ayah = 3)
    assertThat(page.selected).containsExactly("1:3")
  }

  @Test
  fun `a second long press extends the selection`() {
    touch(EventType.LONG_PRESS, ayah = 5)
    touch(EventType.LONG_PRESS_END, ayah = 5)
    touch(EventType.LONG_PRESS, ayah = 3)
    touch(EventType.LONG_PRESS_END, ayah = 3)

    assertThat(selection).isEqualTo(range(3, 5, position(3, 5)))
  }

  @Test
  fun `a tap clears the selection`() {
    touch(EventType.LONG_PRESS, ayah = 3)
    touch(EventType.LONG_PRESS_END, ayah = 3)
    touch(EventType.SINGLE_TAP, ayah = 4)

    assertThat(selection).isEqualTo(AyahSelection.None)
    assertThat(page.selected).isEmpty()
  }

  private val selection: AyahSelection
    get() = readingEventPresenter.currentAyahSelection()

  private fun touch(eventType: EventType, ayah: Int) {
    val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 0f, ayah.toFloat(), 0)
    presenter.handleTouchEvent(activity, event, eventType, page = 1, ayahCoordinatesError = false)
    event.recycle()
  }

  private fun range(
    start: Int,
    end: Int,
    position: SelectionIndicator = SelectionIndicator.None
  ) = AyahSelection.AyahRange(SuraAyah(1, start), SuraAyah(1, end), position)

  private class FakePage : AyahTrackerItem(1), AyahTrackerPresenter.AyahInteractionHandler {
    val selected = mutableSetOf<String>()
    var items = arrayOf<AyahTrackerItem>(this)

    override fun getAyahTrackerItems(): Array<AyahTrackerItem> = items

    override fun getAyahForPosition(page: Int, x: Float, y: Float) = SuraAyah(1, y.toInt())

    override fun getToolBarPosition(page: Int, sura: Int, ayah: Int): SelectionIndicator =
      position(ayah, ayah)

    override fun onHighlightAyah(
      page: Int,
      sura: Int,
      ayah: Int,
      word: Int,
      type: HighlightType,
      scrollToAyah: Boolean
    ): Boolean {
      if (type == HighlightTypes.SELECTION) selected.add("$sura:$ayah")
      return true
    }

    override fun onHighlightAyat(page: Int, ayahKeys: Set<String>, type: HighlightType) {
      if (type == HighlightTypes.SELECTION) selected.addAll(ayahKeys)
    }

    override fun onUnHighlightAyahType(type: HighlightType) {
      if (type == HighlightTypes.SELECTION) selected.clear()
    }
  }

  private object NoRecitation : RecitationPresenter {
    override fun bind(what: Activity) {}
    override fun unbind(what: Activity) {}
    override fun isRecitationEnabled() = false
    override fun isRecitationEnabledFlow() = MutableStateFlow(false)
    override fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray) {}
    override fun startOrStopRecitation(startAyah: () -> SuraAyah, showModeSelection: Boolean) {}
    override fun endSession() {}
  }

  private object NoRecitationPopup : RecitationPopupPresenter {
    override fun bind(what: RecitationPopupPresenter.PopupContainer) {}
    override fun unbind(what: RecitationPopupPresenter.PopupContainer) {}
  }

  private object NoRecitationHighlights : RecitationHighlightsPresenter {
    override fun bind(what: RecitationHighlightsPresenter.RecitationPage) {}
    override fun unbind(what: RecitationHighlightsPresenter.RecitationPage) {}
    override fun refresh() {}
  }

  private companion object {
    fun position(start: Int, end: Int) =
      SelectionIndicator.SelectedItemPosition(rectangle(start), rectangle(end))

    fun rectangle(ayah: Int) = SelectionRectangle(0f, ayah.toFloat(), 1f, ayah + 1f)
  }
}
