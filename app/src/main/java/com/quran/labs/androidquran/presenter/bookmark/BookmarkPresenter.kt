package com.quran.labs.androidquran.presenter.bookmark

import androidx.annotation.VisibleForTesting
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.NotesDao
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.dao.RecentPagesDao
import com.quran.data.model.SuraAyah
import com.quran.data.model.bookmark.Bookmark
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.RecentPage
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.collection.OldPageBookmarksCollection
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.common.ui.core.HighlightColors
import com.quran.labs.androidquran.dao.bookmark.AyahMark
import com.quran.labs.androidquran.dao.bookmark.BookmarkRawResult
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.BookmarkItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.HighlightColorItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.HighlightedAyahItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.HighlightsHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.NotesHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.ReadingBookmarkHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.ReadingBookmarkItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.RecentPageHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.TagHeader
import com.quran.labs.androidquran.model.translation.ArabicDatabaseUtils
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.QuranSettings
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.observers.DisposableSingleObserver
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.util.concurrent.TimeUnit

fun interface BookmarkView {
  fun onNewRawData(rawItems: BookmarkRawResult)
}

class BookmarkPresenter @Inject internal constructor(
  private val bookmarksDao: BookmarksDao,
  private val recentPagesDao: RecentPagesDao,
  private val readingBookmarksDao: ReadingBookmarksDao,
  private val highlightsDao: HighlightsDao,
  private val notesDao: NotesDao,
  private val quranSettings: QuranSettings,
  private val arabicDatabaseUtils: Provider<ArabicDatabaseUtils>,
) : Presenter<BookmarkView> {
  var isGroupedByTags: Boolean = quranSettings.bookmarksGroupedByTags
    private set
  var isShowingRecents: Boolean = quranSettings.showRecents
    private set
  var isDateShowing: Boolean = quranSettings.showDate
    private set

  private var collapsedCollections: Set<String> = quranSettings.collapsedCollections

  private var isHighlightsCollapsed: Boolean = quranSettings.isHighlightsCollapsed(true)
  // null until the notes have loaded
  private var noteCount: Int? = null

  private var cachedData: BookmarkRawResult? = null
  private var fragment: BookmarkView? = null

  private var pendingRemoval: DisposableSingleObserver<Unit>? = null
  private var itemsToRemove: MutableList<QuranRow>? = null
  private val presenterScope = MainScope()
  private var loadJob: Job? = null

  // Each source invalidates the list independently, including its first emission after rebind.
  // A failed observer must not stop the other sources from refreshing the list.
  private fun Flow<*>.observeChanges(source: String) {
    retry(1)
      .catch { Timber.e(it, "Error observing %s changes", source) }
      .onEach { requestData(false) }
      .launchIn(presenterScope)
  }

  private fun observeNotes() {
    flow { emitAll(notesDao.notesFlow()) }
      .retry(1)
      .catch { Timber.e("Error observing note changes") }
      .onEach { notes ->
        if (noteCount != notes.size) {
          noteCount = notes.size
          requestData(false)
        }
      }
      .launchIn(presenterScope)
  }

  fun getSortOrder(): Int = quranSettings.bookmarksSortOrder

  fun setSortOrder(sortOrder: Int) {
    quranSettings.bookmarksSortOrder = sortOrder
    requestData(false)
  }

  fun toggleGroupByTags() {
    isGroupedByTags = !isGroupedByTags
    quranSettings.bookmarksGroupedByTags = isGroupedByTags
    requestData(false)
  }

  fun toggleShowRecents() {
    isShowingRecents = !isShowingRecents
    quranSettings.showRecents = isShowingRecents
    requestData(false)
  }

  fun toggleShowDate() {
    isDateShowing = !isDateShowing
    quranSettings.showDate = isDateShowing
    requestData(false)
  }

  fun toggleCollectionCollapsed(collectionId: String) {
    collapsedCollections = if (collectionId in collapsedCollections) {
      collapsedCollections - collectionId
    } else {
      collapsedCollections + collectionId
    }
    quranSettings.collapsedCollections = collapsedCollections
    requestData(false)
  }

  fun toggleHighlightsCollapsed() {
    isHighlightsCollapsed = !isHighlightsCollapsed
    quranSettings.setHighlightsCollapsed(isHighlightsCollapsed)
    requestData(false)
  }

  fun shouldShowInlineTags(): Boolean = !isGroupedByTags

  /** The collection the old page bookmarks card opens, or null when there is no card to show. */
  fun oldPageBookmarksToExplain(data: BookmarkRawResult): Tag? {
    if (!quranSettings.shouldShowOldPageBookmarksCard()) return null
    val tag = data.tagMap.values
      .firstOrNull { !it.isSystem && OldPageBookmarksCollection.matches(it.name) } ?: return null
    val hasAyahs = data.rows.any { row ->
      when (row) {
        is TagHeader -> row.tag.id == tag.id && row.count > 0
        is BookmarkItem -> tag.id in row.bookmark.tags
        else -> false
      }
    }
    return tag.takeIf { hasAyahs }
  }

  fun dismissOldPageBookmarksCard() = quranSettings.dismissOldPageBookmarksCard()

  fun getContextualOperationsForItems(rows: List<QuranRow>): BooleanArray {
    val headers = rows.count { row -> row.isEditableCollectionHeader }
    val bookmarks = rows.count { row -> row.isBookmark }
    val deleteOnly = rows.count { row -> row.isPlacedReadingBookmark || row.isHighlightedAyah }
    return booleanArrayOf(
      // whether to show edit button
      headers == 1 && bookmarks == 0 && deleteOnly == 0,
      // whether to show delete button
      (headers + bookmarks + deleteOnly) > 0,
      // whether to show tag button
      headers == 0 && bookmarks > 0 && deleteOnly == 0
    )
  }

  fun requestData(canCache: Boolean) {
    val fragment = fragment ?: return
    val cachedData = cachedData
    if (canCache && cachedData != null) {
      Timber.d("sending cached bookmark data")
      fragment.onNewRawData(cachedData)
      return
    }

    Timber.d("requesting bookmark data from the database")
    getBookmarks(getSortOrder(), isGroupedByTags)
  }

  fun deleteAfterSomeTime(selectedRows: List<QuranRow>) {
    if (selectedRows.isEmpty()) {
      return
    }
    val fragment = fragment ?: return

    val mergedItems = selectedRows.toMutableList().apply {
      itemsToRemove?.let { addAll(it) }
    }

    predictQuranListAfterDeletion(mergedItems)?.let(fragment::onNewRawData)

    if (pendingRemoval != null) {
      cancelDeletion()
    }

    itemsToRemove = mergedItems
    pendingRemoval = Single.timer(
      DELAY_DELETION_DURATION_IN_MS.toLong(),
      TimeUnit.MILLISECONDS
    )
      .flatMap { removeItemsObservable() }
      .subscribeOn(Schedulers.io())
      .observeOn(AndroidSchedulers.mainThread())
      .subscribeWith(object : DisposableSingleObserver<Unit>() {
        override fun onSuccess(result: Unit) {
          pendingRemoval = null
          itemsToRemove = null
          requestData(false)
        }

        override fun onError(e: Throwable) {
          Timber.e(e, "Failed to remove bookmarks")
        }
      })
  }

  private fun predictQuranListAfterDeletion(remove: List<QuranRow>): BookmarkRawResult? {
    val currentData = cachedData ?: return null
    return previewAfterDeletion(currentData, remove)
  }

  @VisibleForTesting
  fun previewAfterDeletion(
    currentData: BookmarkRawResult,
    remove: List<QuranRow>
  ): BookmarkRawResult {
    val cachedRows = currentData.rows

    val bookmarkIdsToRemove = mutableSetOf<String>()
    val tagIdsToUntag = mutableSetOf<String>()
    val bookmarkTagContext = mutableMapOf<String, MutableSet<String>>()
    val readingBookmarkSlotsToClear = mutableSetOf<ReadingBookmarkType>()
    val highlightsToClear = mutableSetOf<SuraAyah>()

    for (row in remove) {
      val bookmarkId = row.bookmarkId
      val tagId = row.tagId
      when {
        row.isPlacedReadingBookmark -> readingBookmarkSlotsToClear.add(row.readingBookmarkType)

        row.isHighlightedAyah -> highlightsToClear.add(SuraAyah(row.sura, row.ayah))

        row.isBookmark && bookmarkId != null -> {
          if (isGroupedByTags && tagId != null) {
            val contextTags = bookmarkTagContext[bookmarkId] ?: mutableSetOf<String>().also {
              bookmarkTagContext[bookmarkId] = it
            }
            contextTags.add(tagId)
          } else {
            bookmarkIdsToRemove.add(bookmarkId)
          }
        }

        row.isBookmarkHeader && tagId != null -> tagIdsToUntag.add(tagId)
      }
    }

    val filteredRows = mutableListOf<BookmarkRowData>()
    val removedCountByCollection = mutableMapOf<String?, Int>()
    val removedCountByColor = mutableMapOf<HighlightColor, Int>()
    val remainingReadingBookmarks = cachedRows.count { rowData ->
      rowData is ReadingBookmarkItem && rowData.readingBookmark.slot !in readingBookmarkSlotsToClear
    }

    for (rowData in cachedRows) {
      when (rowData) {
        is ReadingBookmarkHeader -> {
          if (remainingReadingBookmarks > 0) {
            filteredRows += rowData.copy(count = remainingReadingBookmarks)
          }
        }

        is ReadingBookmarkItem -> {
          if (rowData.readingBookmark.slot !in readingBookmarkSlotsToClear) {
            filteredRows += rowData
          }
        }

        is HighlightedAyahItem -> {
          val highlight = rowData.highlight
          if (highlight.suraAyah in highlightsToClear) {
            removedCountByColor[highlight.color] = (removedCountByColor[highlight.color] ?: 0) + 1
          } else {
            filteredRows += rowData
          }
        }

        is BookmarkItem -> {
          val bookmarkId = rowData.bookmark.id
          val currentTagId = rowData.tagId
          var shouldKeep = true

          if (bookmarkIdsToRemove.contains(bookmarkId)) {
            shouldKeep = false
          } else if (bookmarkTagContext.containsKey(bookmarkId)) {
            val contextTagIds = bookmarkTagContext[bookmarkId]
            if (contextTagIds != null && currentTagId != null && contextTagIds.contains(currentTagId)) {
              shouldKeep = false
            } else if (currentTagId != null && tagIdsToUntag.contains(currentTagId)) {
              shouldKeep = false
            }
          } else if (currentTagId != null && tagIdsToUntag.contains(currentTagId)) {
            shouldKeep = false
          }

          if (shouldKeep) {
            filteredRows += rowData
          } else {
            removedCountByCollection[currentTagId] =
              (removedCountByCollection[currentTagId] ?: 0) + 1
          }
        }

        is TagHeader -> {
          val tagId = rowData.tag.id
          if (!tagIdsToUntag.contains(tagId)) {
            filteredRows += rowData
          }
        }

        else -> filteredRows += rowData
      }
    }

    val hasAyahRows = filteredRows.any { it is BookmarkItem || it is HighlightedAyahItem }
    val previewRows = filteredRows.mapNotNull { rowData ->
      when (rowData) {
        is TagHeader -> rowData.withCountDelta(-(removedCountByCollection[rowData.tag.id] ?: 0))

        BookmarkRowData.AyahBookmarksHeader -> rowData.takeIf { hasAyahRows }

        is HighlightColorItem -> {
          val removed = removedCountByColor[rowData.color] ?: 0
          rowData.copy(count = (rowData.count - removed).coerceAtLeast(0))
        }

        else -> rowData
      }
    }

    val filteredTagMap = currentData.tagMap.toMutableMap().apply {
      tagIdsToUntag.forEach { remove(it) }
    }

    return BookmarkRawResult(previewRows, filteredTagMap)
  }

  private fun removeItemsObservable(): Single<Unit> {
    val items = itemsToRemove?.toList()
      ?: return Single.error(IllegalStateException("No pending items to remove"))

    return Single.fromCallable {
      runBlocking { removeItems(items) }
    }
      .subscribeOn(Schedulers.io())
  }

  fun cancelDeletion() {
    pendingRemoval?.dispose()
    pendingRemoval = null
    itemsToRemove = null
  }

  @VisibleForTesting
  suspend fun removeItems(items: List<QuranRow>) {
    withContext(Dispatchers.IO) {
      val tagsToDelete = mutableListOf<Tag>()
      val bookmarksToDelete = mutableListOf<Bookmark>()
      val bookmarksToUntag = mutableListOf<Pair<Bookmark, String>>()
      val readingBookmarksToClear = mutableSetOf<ReadingBookmarkType>()
      val highlightsToClear = mutableSetOf<SuraAyah>()

      items.forEach { row ->
        val tagId = row.tagId
        when {
          row.isPlacedReadingBookmark -> readingBookmarksToClear += row.readingBookmarkType

          row.isHighlightedAyah -> highlightsToClear += SuraAyah(row.sura, row.ayah)

          row.isBookmarkHeader && tagId != null -> {
            tagsToDelete += Tag(tagId, row.text)
          }

          row.isBookmark && row.bookmark != null -> {
            if (tagId != null) {
              bookmarksToUntag += row.bookmark to tagId
            } else {
              bookmarksToDelete += row.bookmark
            }
          }
        }
      }

      bookmarksDao.removeTags(tagsToDelete)
      bookmarksToUntag.forEach { (bookmark, tagId) ->
        bookmarksDao.removeBookmarkFromTag(bookmark, tagId)
      }
      bookmarksDao.removeBookmarks(bookmarksToDelete)
      readingBookmarksToClear.forEach { slot -> readingBookmarksDao.clearReadingBookmark(slot) }
      highlightsToClear.forEach { suraAyah -> highlightsDao.clearHighlight(suraAyah) }
    }
  }

  private suspend fun hydrateHighlightText(rows: List<BookmarkRowData>): List<BookmarkRowData> {
    val highlightedAyat = rows.filterIsInstance<HighlightedAyahItem>()
    return if (highlightedAyat.isEmpty()) {
      rows
    } else {
      val ayahText = withContext(Dispatchers.IO) {
        try {
          arabicDatabaseUtils().getAyahTextForSuraAyahs(
            highlightedAyat.map { row -> row.highlight.suraAyah }
          )
        } catch (throwable: Throwable) {
          // fall back if the arabic database isn't available
          Timber.d(throwable, "Unable to hydrate highlight ayah text")
          emptyMap()
        }
      }

      rows.map { row ->
        if (row is HighlightedAyahItem) row.copy(ayahText = ayahText[row.highlight.suraAyah]) else row
      }
    }
  }

  private suspend fun hydrateAyahText(bookmarkData: BookmarkData): BookmarkData {
    return withContext(Dispatchers.IO) {
      try {
        bookmarkData.copy(
          bookmarks = arabicDatabaseUtils().hydrateAyahText(bookmarkData.bookmarks.toMutableList())
        )
      } catch (throwable: Throwable) {
        // fall back to showing sura and ayah names if the arabic database isn't available
        Timber.d(throwable, "Unable to hydrate bookmark ayah text")
        bookmarkData
      }
    }
  }

  @VisibleForTesting
  suspend fun getBookmarksList(sortOrder: Int, groupByTags: Boolean): BookmarkRawResult {
    return coroutineScope {
      val recentPages = async(Dispatchers.IO) { recentPagesDao.recentPages() }
      val readingBookmarks = async { readingBookmarksDao.readingBookmarks() }
      val highlights = async(Dispatchers.IO) { highlightsDao.highlights() }
      val bookmarks = bookmarksDao.bookmarksWithTags(sortOrder)
      val data = hydrateAyahText(bookmarks.copy(recentPages = recentPages.await()))
      val rows = hydrateHighlightText(
        getBookmarkRowData(
          data, sortOrder, groupByTags, readingBookmarks.await(), highlights.await()
        )
      )
      val tagMap = generateTagMap(data.tags)
      BookmarkRawResult(rows, tagMap)
    }
  }

  private fun getBookmarks(sortOrder: Int, groupByTags: Boolean) {
    // Coalesce concurrent invalidations and prevent older reads from replacing newer rows.
    loadJob?.cancel()
    loadJob = presenterScope.launch {
      try {
        val result = getBookmarksList(sortOrder, groupByTags)
        cachedData = result
        val fragment = fragment
        if (fragment != null) {
          val itemsPendingRemoval = itemsToRemove
          if (pendingRemoval != null && !itemsPendingRemoval.isNullOrEmpty()) {
            val preview = predictQuranListAfterDeletion(itemsPendingRemoval) ?: result
            fragment.onNewRawData(preview)
          } else {
            fragment.onNewRawData(result)
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (throwable: Throwable) {
        Timber.e(throwable, "Unable to load bookmarks")
      }
    }
  }

  private fun getBookmarkRowData(
    data: BookmarkData,
    sortOrder: Int,
    groupByTags: Boolean,
    readingBookmarks: List<ReadingBookmark>,
    highlights: List<Highlight>
  ): MutableList<BookmarkRowData> {
    val rows = mutableListOf<BookmarkRowData>()

    val placedReadingBookmarks = readingBookmarks
      .filterNot { readingBookmark -> readingBookmark is EmptyReadingBookmark }
      .sortedBy { readingBookmark -> readingBookmark.slot }
    if (placedReadingBookmarks.isNotEmpty()) {
      rows.add(ReadingBookmarkHeader(placedReadingBookmarks.size))
      placedReadingBookmarks.forEach { readingBookmark ->
        rows.add(ReadingBookmarkItem(readingBookmark))
      }
    }

    val recentPages = data.recentPages
    if (recentPages.isNotEmpty()) {
      val size = if (isShowingRecents) recentPages.size else 1
      rows.add(RecentPageHeader(size))
      for (i in 0 until size) {
        rows.add(BookmarkRowData.RecentPage(recentPages[i]))
      }
    }

    val bookmarkRows = if (groupByTags) {
      getRowDataSortedByTags(data.tags, data.bookmarks, sortOrder)
    } else {
      getSortedRowData(data.bookmarks, highlights, sortOrder)
    }

    return if (rows.isEmpty() && bookmarkRows.isEmpty() && highlights.isEmpty() && (noteCount ?: 0) == 0) {
      mutableListOf()
    } else {
      rows.add(NotesHeader(noteCount))
      rows.addAll(getHighlightRowData(highlights))
      rows.addAll(bookmarkRows)
      rows
    }
  }

  private fun getHighlightRowData(highlights: List<Highlight>): List<BookmarkRowData> {
    val isCollapsed = quranSettings.isHighlightsCollapsed(highlights.isEmpty())
    isHighlightsCollapsed = isCollapsed
    return buildList {
      add(HighlightsHeader(isCollapsed))
      if (!isCollapsed) {
        val countsByColor: Map<HighlightColor, Int> =
          highlights.groupingBy { highlight -> highlight.color }.eachCount()
        HighlightColors.sorted.forEach { spec ->
          add(HighlightColorItem(spec.highlightColor, countsByColor[spec.highlightColor] ?: 0))
        }
      }
    }
  }

  private fun getRowDataSortedByTags(
    tags: List<Tag>,
    bookmarks: List<Bookmark>,
    sortOrder: Int
  ): MutableList<BookmarkRowData> {
    val rows = mutableListOf<BookmarkRowData>()

    val (systemCollections, userCollections) = tags.partition { tag -> tag.isSystem }
    for (tag in systemCollections + userCollections) {
      val tagBookmarks = bookmarks.inCollection(tag.id, sortOrder)
      val isCollapsed = tag.id in collapsedCollections
      rows.add(TagHeader(tag, tagBookmarks.size, isCollapsed))
      if (!isCollapsed) {
        for (bookmark in tagBookmarks) {
          rows.add(BookmarkItem(bookmark, tag.id))
        }
      }
    }
    return rows
  }

  private fun getSortedRowData(
    bookmarks: List<Bookmark>,
    highlights: List<Highlight>,
    sortOrder: Int
  ): MutableList<BookmarkRowData> {
    val highlightsByAyah = highlights.associateBy { highlight -> highlight.suraAyah }
    val ayahBookmarks = bookmarks.filterNot { bookmark -> bookmark.isPageBookmark() }
    val bookmarkedAyat = ayahBookmarks.mapTo(mutableSetOf()) { bookmark -> bookmark.suraAyah() }
    val unbookmarkedHighlights = highlightsByAyah.values
      .filterNot { highlight -> highlight.suraAyah in bookmarkedAyat }

    return if (ayahBookmarks.isEmpty() && unbookmarkedHighlights.isEmpty()) {
      mutableListOf()
    } else {
      val entries = ayahBookmarks.map { bookmark ->
        AyahEntry(
          row = BookmarkItem(bookmark, null, highlightsByAyah.markFor(bookmark)),
          suraAyah = bookmark.suraAyah(),
          timestamp = bookmark.timestamp
        )
      } + unbookmarkedHighlights.map { highlight ->
        AyahEntry(
          row = HighlightedAyahItem(highlight),
          suraAyah = highlight.suraAyah,
          timestamp = highlight.timestamp.epochSeconds
        )
      }

      val sorted = if (sortOrder == BookmarkSortOrder.SORT_LOCATION) {
        entries.sortedBy { entry -> entry.suraAyah }
      } else {
        entries.sortedByDescending { entry -> entry.timestamp }
      }

      val rows = mutableListOf<BookmarkRowData>(BookmarkRowData.AyahBookmarksHeader)
      sorted.mapTo(rows) { entry -> entry.row }
      rows
    }
  }

  private fun Bookmark.suraAyah(): SuraAyah = SuraAyah(sura!!, ayah!!)

  private fun Map<SuraAyah, Highlight>.markFor(bookmark: Bookmark): AyahMark {
    val highlight = this[bookmark.suraAyah()]
    return if (highlight == null) AyahMark.Unhighlighted else AyahMark.Highlighted(highlight.color)
  }

  private class AyahEntry(
    val row: BookmarkRowData,
    val suraAyah: SuraAyah,
    val timestamp: Long
  )

  private fun generateTagMap(tags: List<Tag>): Map<String, Tag> {
    return tags.associateByTo(mutableMapOf()) { it.id }
  }

  override fun bind(fragment: BookmarkView) {
    if (this.fragment === fragment) return
    this.fragment?.let(::unbind)
    this.fragment = fragment
    bookmarksDao.changes.observeChanges("bookmark")
    recentPagesDao.recentPagesFlow().observeChanges("recent page")
    readingBookmarksDao.readingBookmarksFlow().observeChanges("reading bookmark")
    highlightsDao.highlightsFlow().observeChanges("highlight")
    observeNotes()
    requestData(false)
  }

  override fun unbind(fragment: BookmarkView) {
    if (fragment == this.fragment) {
      this.fragment = null
      presenterScope.coroutineContext.cancelChildren()
      loadJob = null
      cachedData = null
    }
  }

  companion object {
    @BaseTransientBottomBar.Duration
    const val DELAY_DELETION_DURATION_IN_MS: Int = 4 * 1000 // 4 seconds
  }

}
