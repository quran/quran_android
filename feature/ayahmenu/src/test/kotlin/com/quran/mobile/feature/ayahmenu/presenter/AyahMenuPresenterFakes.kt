package com.quran.mobile.feature.ayahmenu.presenter

import android.app.Activity
import android.content.Context
import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.NotesDao
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.AyahBookmark
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.data.model.note.Note
import com.quran.data.source.QuranDataSource
import com.quran.page.common.data.QuranNaming
import com.quran.recitation.presenter.RecitationPresenter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.update
import kotlin.time.Instant

internal class FakeHighlightsDao : HighlightsDao {
  val highlights = MutableStateFlow<List<Highlight>>(emptyList())

  override fun highlightsFlow() = highlights

  override suspend fun setHighlight(ayah: SuraAyah, color: HighlightColor) {
    highlights.update { list ->
      list.filterNot { it.suraAyah == ayah } + Highlight(ayah, color, Instant.DISTANT_PAST)
    }
  }

  override suspend fun clearHighlight(ayah: SuraAyah) {
    highlights.update { list -> list.filterNot { it.suraAyah == ayah } }
  }
}

internal class FakeReadingBookmarksDao : ReadingBookmarksDao {
  val bookmarks = MutableStateFlow<List<ReadingBookmark>>(emptyList())

  override fun readingBookmarksFlow() = bookmarks
  override suspend fun readingBookmarks() = bookmarks.value
  override suspend fun setPageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun setAyahReadingBookmark(slot: ReadingBookmarkType, suraAyah: SuraAyah) = unused()
  override suspend fun clearReadingBookmark(slot: ReadingBookmarkType): ReadingBookmark {
    bookmarks.update { list -> list.filterNot { it.slot == slot } }
    return EmptyReadingBookmark(slot, Instant.DISTANT_PAST)
  }
  override suspend fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?) = unused()
  override suspend fun isPageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun togglePageReadingBookmark(slot: ReadingBookmarkType, page: Int) = unused()
  override suspend fun updateReadingBookmarks(
    ayah: SuraAyah,
    added: List<ReadingBookmark>,
    removed: List<ReadingBookmark>
  ) = unused()
}

internal class FakeBookmarksDao : BookmarksDao {
  val collections = MutableStateFlow<List<ReadingCollectionBookmarks>?>(emptyList())
  val writes = mutableListOf<Triple<SuraAyah, String, Boolean>>()
  var beforeWrite: suspend () -> Unit = {}
  override val changes = emptyFlow<Unit>()

  override fun collectionsWithBookmarksFlow() = collections.filterNotNull()
  override suspend fun bookmarksWithTags(sortOrder: Int) = unused()
  override fun bookmarksFlow(sortOrder: Int) = unused()
  override fun bookmarksForPage(page: Int) = unused()
  override suspend fun addCollection(name: String) = unused()
  override suspend fun tags() = unused()
  override fun tagsFlow() = unused()
  override suspend fun addTag(name: String) = unused()
  override suspend fun updateTag(tag: Tag) = unused()
  override suspend fun removeTags(tags: List<Tag>) = unused()
  override suspend fun getBookmarkTagIds(bookmarkId: String) = unused()
  override suspend fun updateBookmarkTags(
    bookmarkIds: Array<String>,
    tagIds: Set<String>,
    deleteNonTagged: Boolean
  ) = unused()
  override suspend fun removeBookmarkFromTag(bookmark: Bookmark, tagId: String) = unused()
  override suspend fun removeBookmarks(bookmarks: List<Bookmark>) = unused()
  override suspend fun deleteAyahBookmark(suraAyah: SuraAyah) = unused()
  override suspend fun isSuraAyahBookmarked(suraAyah: SuraAyah) = unused()
  override suspend fun setAyahBookmarkInCollection(
    suraAyah: SuraAyah,
    collectionId: String,
    isMember: Boolean
  ): Boolean {
    beforeWrite()
    writes += Triple(suraAyah, collectionId, isMember)
    val bookmark = AyahBookmark(suraAyah.sura, suraAyah.ayah, Instant.DISTANT_PAST, Instant.DISTANT_PAST)
    collections.update { list ->
      list?.map { collection ->
        if (collection.readingCollection.id != collectionId) return@map collection
        val others = collection.bookmarks - bookmark
        collection.copy(bookmarks = if (isMember) others + bookmark else others)
      }
    }
    return true
  }
  override suspend fun replaceAyahBookmarkCollections(suraAyah: SuraAyah, collectionIds: Set<String>) = unused()
}

internal class FakeNotesDao : NotesDao {
  val notes = MutableStateFlow<List<Note>?>(emptyList())

  override fun notesFlow() = notes.filterNotNull()
  override suspend fun addNote(body: String, start: SuraAyah, end: SuraAyah) = unused()
  override suspend fun updateNote(id: String, body: String) = unused()
  override suspend fun deleteNote(id: String) = unused()
}

internal class FakeReadingBookmarkUpdater : ReadingBookmarkUpdater {
  val placements = mutableListOf<Pair<ReadingBookmarkType, ReadingBookmarkTarget>>()
  val clears = mutableListOf<ReadingBookmarkType>()
  val fromToolbar = mutableListOf<Boolean>()

  override fun placeReadingBookmark(slot: ReadingBookmarkType, target: ReadingBookmarkTarget, isFromToolbar: Boolean) {
    placements += slot to target
    fromToolbar += isFromToolbar
  }

  override fun clearReadingBookmark(slot: ReadingBookmarkType, isFromToolbar: Boolean) {
    clears += slot
    fromToolbar += isFromToolbar
  }
}

internal object FakeQuranNaming : QuranNaming {
  override fun getSuraName(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraNameWithNumber(context: Context, sura: Int, wantPrefix: Boolean) = unused()
  override fun getSuraAyahString(context: Context, sura: Int, ayah: Int) = "Sura $sura, ayah $ayah"
  override fun getSuraPageString(context: Context, page: Int) = "Page $page"
  override fun getPageSubtitle(context: Context, ayah: SuraAyah) = unused()
}

internal class FakeRecitationPresenter : RecitationPresenter {
  val enabled = MutableStateFlow(false)

  override fun isRecitationEnabledFlow() = enabled
  override fun isRecitationEnabled() = unused()
  override fun bind(what: Activity) = unused()
  override fun unbind(what: Activity) = unused()
  override fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray) = unused()
  override fun startOrStopRecitation(startAyah: () -> SuraAyah, showModeSelection: Boolean) = unused()
  override fun endSession() = unused()
}

internal object FakeQuranDataSource : QuranDataSource {
  override val numberOfPages = 1
  override val pageForSuraArray = intArrayOf(1)
  override val suraForPageArray = intArrayOf(1)
  override val ayahForPageArray = intArrayOf(1)
  override val pageForJuzArray = intArrayOf(1)
  override val juzDisplayPageArrayOverride = emptyMap<Int, Int>()
  override val numberOfAyahsForSuraArray = intArrayOf(7, 286)
  override val isMakkiBySuraArray = booleanArrayOf(true)
  override val quarterStartByPage = intArrayOf(1)
  override val quartersArray = arrayOf(SuraAyah(1, 1))
  override val manzilPageArray = arrayOf(1)
  override val haveSidelines = false
  override val pagesToSkip = 0
}

private fun unused(): Nothing = error("Unexpected call")
