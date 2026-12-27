package com.quran.labs.androidquran.presenter.bookmark

import androidx.annotation.VisibleForTesting
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.dao.BookmarksDao
import com.quran.data.dao.HighlightsDao
import com.quran.data.dao.RecentPagesDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.BookmarkData
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.common.ui.core.HighlightColors
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.CollectionItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.CollectionsHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.HighlightColorItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.HighlightsHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.ReadingBookmarkHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.ReadingBookmarkItem
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.RecentPageHeader
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData.SavedAyahs
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.QuranSettings
import dev.zacsweers.metro.Inject
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Single
import io.reactivex.rxjava3.observers.DisposableSingleObserver
import io.reactivex.rxjava3.schedulers.Schedulers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.retry
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.Collator
import java.util.concurrent.TimeUnit

fun interface BookmarkView {
  fun onNewRawData(rows: List<BookmarkRowData>)
}

class BookmarkPresenter @Inject internal constructor(
  private val bookmarksDao: BookmarksDao,
  private val recentPagesDao: RecentPagesDao,
  private val readingBookmarkTracker: ReadingBookmarkTracker,
  private val highlightsDao: HighlightsDao,
  private val quranSettings: QuranSettings,
  private val appCoroutineScope: AppCoroutineScope
) : Presenter<BookmarkView> {
  var isShowingRecents: Boolean = quranSettings.showRecents
    private set

  private var isHighlightsCollapsed: Boolean = quranSettings.isHighlightsCollapsed(true)

  private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
  private val order = compareByDescending<Tag> { it.isDefault }
    .thenByDescending { it.isOldPageBookmarks() }
    .thenBy(collator) { it.name }
    .thenBy { it.id }

  private var cachedData: Snapshot? = null
  private var removedReadingBookmarks: Deferred<List<ReadingBookmark>>? = null
  private var fragment: BookmarkView? = null

  private var pendingRemoval: DisposableSingleObserver<Unit>? = null
  private var itemsToRemove: List<QuranRow> = emptyList()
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

  fun toggleShowRecents() {
    isShowingRecents = !isShowingRecents
    quranSettings.showRecents = isShowingRecents
    requestData(false)
  }

  fun toggleHighlightsCollapsed() {
    isHighlightsCollapsed = !isHighlightsCollapsed
    quranSettings.setHighlightsCollapsed(isHighlightsCollapsed)
    requestData(false)
  }

  fun oldPageBookmarksToExplain(rows: List<BookmarkRowData>): Tag? {
    if (!quranSettings.shouldShowOldPageBookmarksCard()) return null
    return rows.filterIsInstance<CollectionItem>()
      .firstOrNull { it.tag.isOldPageBookmarks() && it.count > 0 }?.tag
  }

  fun dismissOldPageBookmarksCard() = quranSettings.dismissOldPageBookmarksCard()

  fun requestData(canCache: Boolean) {
    val fragment = fragment ?: return
    val cachedData = cachedData
    if (canCache && cachedData != null) {
      Timber.d("sending cached bookmark data")
      fragment.onNewRawData(rows(cachedData, itemsToRemove))
      return
    }

    Timber.d("requesting bookmark data from the database")
    getBookmarks()
  }

  /** Reading bookmarks go right away, since a delay could undo a newer change. Collections wait for the Undo. */
  fun delete(selectedRows: List<QuranRow>) {
    val slots = selectedRows.mapNotNullTo(mutableSetOf()) { it.readingBookmarkType }
    removedReadingBookmarks =
      if (slots.isEmpty()) null else appCoroutineScope.async { readingBookmarkTracker.delete(slots) }
    deleteAfterSomeTime(selectedRows.filter { it.isEditableCollection })
  }

  fun undoDeletion() {
    cancelDeletion()
    val removed = removedReadingBookmarks
    removedReadingBookmarks = null
    if (removed != null) appCoroutineScope.launch { readingBookmarkTracker.restore(removed.await()) }
  }

  @VisibleForTesting
  fun deleteAfterSomeTime(selectedRows: List<QuranRow>) {
    if (selectedRows.isEmpty()) {
      return
    }
    val fragment = fragment ?: return

    pendingRemoval?.dispose()
    val mergedItems = itemsToRemove + selectedRows
    itemsToRemove = mergedItems
    cachedData?.let { fragment.onNewRawData(rows(it, mergedItems)) }

    pendingRemoval = Single.timer(
      DELAY_DELETION_DURATION_IN_MS.toLong(),
      TimeUnit.MILLISECONDS
    )
      .observeOn(Schedulers.io())
      .map { runBlocking { removeItems(mergedItems) } }
      .observeOn(AndroidSchedulers.mainThread())
      .subscribeWith(object : DisposableSingleObserver<Unit>() {
        override fun onSuccess(result: Unit) {
          pendingRemoval = null
          itemsToRemove = emptyList()
          requestData(false)
        }

        override fun onError(e: Throwable) {
          Timber.e(e, "Failed to remove bookmarks")
          pendingRemoval = null
          itemsToRemove = emptyList()
          requestData(false)
        }
      })
  }

  fun cancelDeletion() {
    pendingRemoval?.dispose()
    pendingRemoval = null
    itemsToRemove = emptyList()
  }

  /** Whether [row] is the only reading bookmark. */
  fun isLastReadingBookmark(row: QuranRow): Boolean =
    row.isReadingBookmark && readingBookmarks?.enabled.orEmpty().all { it.slot == row.readingBookmarkType }

  /** Whether [row] is the empty reading bookmark that's there from the start. */
  fun isUnusedReadingBookmark(row: QuranRow): Boolean =
    row.isReadingBookmark && row.readingBookmarkType in readingBookmarks?.slotsToAdd.orEmpty()

  /** The color for a new bookmark, other than one that was just [refused]. */
  fun nextReadingBookmark(refused: ReadingBookmarkType? = null): ReadingBookmarkType? =
    readingBookmarks?.slotsToAdd?.firstOrNull { it != refused }

  fun readingBookmark(slot: ReadingBookmarkType): ReadingBookmark? =
    readingBookmarks?.all?.firstOrNull { it.slot == slot }

  /** False when it's refused, such as when another device just took [slot]. */
  suspend fun addReadingBookmark(slot: ReadingBookmarkType, name: String): Boolean =
    appCoroutineScope.async { readingBookmarkTracker.add(slot, name) }.await()

  fun renameReadingBookmark(slot: ReadingBookmarkType, name: String?) {
    appCoroutineScope.launch { readingBookmarkTracker.rename(slot, name) }
  }

  private val readingBookmarks: ReadingBookmarks?
    get() = cachedData?.readingBookmarks

  @VisibleForTesting
  suspend fun removeItems(items: List<QuranRow>) {
    withContext(Dispatchers.IO) {
      val tags = items.filter { it.isEditableCollection }.map { it.collection }
      if (tags.isNotEmpty()) bookmarksDao.removeTags(tags)
    }
  }

  internal class Snapshot(
    val data: BookmarkData,
    val readingBookmarks: ReadingBookmarks,
    val highlights: List<Highlight>
  )

  internal suspend fun loadBookmarks(): Snapshot = coroutineScope {
    val recentPages = async(Dispatchers.IO) { recentPagesDao.recentPages() }
    val readingBookmarks = async { readingBookmarkTracker.current() }
    val highlights = async(Dispatchers.IO) { highlightsDao.highlights() }
    val data = bookmarksDao.bookmarksWithTags().copy(recentPages = recentPages.await())
    Snapshot(data, readingBookmarks.await(), highlights.await())
  }

  private fun getBookmarks() {
    // Coalesce concurrent invalidations and prevent older reads from replacing newer rows.
    loadJob?.cancel()
    loadJob = presenterScope.launch {
      try {
        val result = loadBookmarks()
        cachedData = result
        fragment?.onNewRawData(rows(result, itemsToRemove))
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (throwable: Throwable) {
        Timber.e(throwable, "Unable to load bookmarks")
      }
    }
  }

  internal fun rows(snapshot: Snapshot, remove: List<QuranRow> = emptyList()): List<BookmarkRowData> {
    val removedTags = remove.filter { it.isEditableCollection }
      .mapTo(mutableSetOf()) { it.collection.id }
    val data = snapshot.data
    val tags = data.tags.filterNot { it.id in removedTags }
    val savedCount = data.bookmarks.savedAyahs(tags).size
    val rows = mutableListOf<BookmarkRowData>()
    val readingBookmarks = snapshot.readingBookmarks.enabled
    val slotsToAdd = snapshot.readingBookmarks.slotsToAdd
    val recentPages = data.recentPages
    if (recentPages.isNotEmpty()) {
      val size = if (isShowingRecents) recentPages.size else 1
      rows.add(RecentPageHeader(size))
      for (i in 0 until size) {
        rows.add(BookmarkRowData.RecentPage(recentPages[i]))
      }
    }

    val hasReadingBookmarks = slotsToAdd.size < ReadingBookmarkType.entries.size
    if (rows.isEmpty() && !hasReadingBookmarks && savedCount == 0 && snapshot.highlights.isEmpty() &&
        tags.all { it.isDefault }) {
      return emptyList()
    }

    val isOnlyOne = readingBookmarks.size == 1
    rows.addAll(0, readingBookmarks.map { ReadingBookmarkItem(it, isOnlyOne) })
    rows.add(0, ReadingBookmarkHeader(readingBookmarks.size, canAdd = slotsToAdd.isNotEmpty()))
    rows.addAll(getHighlightRowData(snapshot.highlights))
    rows.add(CollectionsHeader)
    rows.add(SavedAyahs(savedCount))
    val counts = data.bookmarks.asSequence()
      .filterNot { it.isPageBookmark() }
      .flatMap { it.tags }
      .groupingBy { it }
      .eachCount()
    tags.sortedWith(order).mapTo(rows) { tag -> CollectionItem(tag, counts[tag.id] ?: 0) }
    return rows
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

  override fun bind(fragment: BookmarkView) {
    if (this.fragment === fragment) return
    this.fragment?.let(::unbind)
    this.fragment = fragment
    bookmarksDao.changes.observeChanges("bookmark")
    recentPagesDao.recentPagesFlow().observeChanges("recent page")
    readingBookmarkTracker.bookmarks.observeChanges("reading bookmark")
    highlightsDao.highlightsFlow().observeChanges("highlight")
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
