package com.quran.labs.androidquran.ui.fragment

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuInflater
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.DefaultItemAnimator
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.snackbar.Snackbar
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.data.dao.BookmarkSortOrder
import com.quran.data.model.bookmark.Tag
import com.quran.labs.androidquran.common.ui.core.CollectionNames
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.dao.bookmark.BookmarkRowData
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import com.quran.labs.androidquran.presenter.bookmark.BookmarkPresenter
import com.quran.labs.androidquran.presenter.bookmark.BookmarkView
import com.quran.labs.androidquran.presenter.bookmark.BookmarksContextualModePresenter
import com.quran.labs.androidquran.ui.BookmarkListActivity
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.ui.helpers.BookmarkUIConverter
import com.quran.labs.androidquran.ui.helpers.QuranListAdapter
import com.quran.labs.androidquran.ui.helpers.QuranListAdapter.QuranTouchListener
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.ui.helpers.SingleViewAdapter
import com.quran.mobile.feature.sync.QuranSyncManager
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class BookmarksFragment : Fragment(), QuranTouchListener, BookmarkView {
  private var bookmarksSwipeRefresh: SwipeRefreshLayout? = null
  private var recyclerView: RecyclerView? = null
  private var bookmarksAdapter: QuranListAdapter? = null
  private var emptyStateAdapter: SingleViewAdapter? = null
  private var optionsMenu: Menu? = null
  private var oldPageBookmarksAdapter: SingleViewAdapter? = null
  private var oldPageBookmarks: Tag? = null

  @Inject
  lateinit var bookmarkPresenter: BookmarkPresenter

  @Inject
  lateinit var bookmarksContextualModePresenter: BookmarksContextualModePresenter

  @Inject
  lateinit var bookmarkUIConverter: BookmarkUIConverter

  @Inject
  lateinit var legacyBookmarksMigrator: LegacyBookmarksMigrator

  @Inject
  lateinit var syncManager: QuranSyncManager

  override fun onAttach(context: Context) {
    super.onAttach(context)
    (context.applicationContext as QuranApplication).applicationComponent.inject(this)
    setHasOptionsMenu(true)
  }

  override fun onCreateView(
    inflater: LayoutInflater, container: ViewGroup?,
    savedInstanceState: Bundle?
  ): View? {
    val view = inflater.inflate(R.layout.quran_bookmarks_list, container, false)

    val context = requireContext()
    val bookmarksSwipeRefresh = view.findViewById<SwipeRefreshLayout>(R.id.bookmarks_swipe_refresh)
    this.bookmarksSwipeRefresh = bookmarksSwipeRefresh
    bookmarksSwipeRefresh.setOnRefreshListener { onRefreshBookmarks() }
    updatePullToRefresh(syncManager.canTriggerSync, syncManager.syncNowInProgress.value)

    val recyclerView = view.findViewById<RecyclerView>(R.id.recycler_view)
    recyclerView.setLayoutManager(LinearLayoutManager(context))
    recyclerView.setItemAnimator(DefaultItemAnimator())
    this.recyclerView = recyclerView

    val migrationNotice = SingleViewAdapter { parent ->
      ComposeView(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        setContent {
          QuranTheme {
            val failure by legacyBookmarksMigrator.failure.collectAsState()
            val retrying by legacyBookmarksMigrator.isRetrying.collectAsState()
            failure?.let {
              BookmarkMigrationNotice(
                failure = it,
                retrying = retrying,
                onRetry = { (activity as? QuranActivity)?.retryBookmarkMigration(it) },
                onDismiss = { legacyBookmarksMigrator.dismiss(it) }
              )
            }
          }
        }
      }
    }
    migrationNotice.isShown = legacyBookmarksMigrator.failure.value != null

    val oldPageBookmarksAdapter = SingleViewAdapter { parent ->
      ComposeView(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        setContent {
          QuranTheme {
            OldPageBookmarksCard(
              onOpen = ::openOldPageBookmarks,
              onDismiss = ::dismissOldPageBookmarksCard,
              modifier = Modifier.padding(12.dp)
            )
          }
        }
      }
    }
    oldPageBookmarksAdapter.isShown = false
    this.oldPageBookmarksAdapter = oldPageBookmarksAdapter

    val bookmarksAdapter =
      QuranListAdapter(context, recyclerView, emptyArray(), true)
    bookmarksAdapter.setQuranTouchListener(this)
    this.bookmarksAdapter = bookmarksAdapter

    val emptyStateAdapter = SingleViewAdapter { parent ->
      ComposeView(parent.context).apply {
        layoutParams = RecyclerView.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        setContent {
          QuranTheme {
            BookmarksEmptyState()
          }
        }
      }
    }
    emptyStateAdapter.isShown = false
    this.emptyStateAdapter = emptyStateAdapter
    recyclerView.setAdapter(ConcatAdapter(migrationNotice, oldPageBookmarksAdapter, bookmarksAdapter, emptyStateAdapter))

    ViewCompat.setOnApplyWindowInsetsListener(
      recyclerView
    ) { v: View, insets: WindowInsetsCompat ->
      val innerPadding = insets.getInsets(
        WindowInsetsCompat.Type.systemBars() or
            WindowInsetsCompat.Type.displayCutout()
      )
      // top, left, right are handled by QuranActivity
      v.setPadding(
        0,
        0,
        0,
        innerPadding.bottom
      )
      insets
    }
    viewLifecycleOwner.lifecycleScope.launch {
      viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
        launch {
          legacyBookmarksMigrator.failure.collect { failure ->
            if (migrationNotice.isShown != (failure != null)) {
              migrationNotice.isShown = failure != null
              emptyStateAdapter.isShown = failure == null && bookmarksAdapter.itemCount == 0
            }
          }
        }
        combine(
          syncManager.canTriggerSyncFlow,
          syncManager.syncNowInProgress,
          ::Pair
        ).collect { (canTriggerSync, isSyncing) ->
          updatePullToRefresh(canTriggerSync, isSyncing)
        }
      }
    }
    return view
  }

  override fun onStart() {
    super.onStart()
    bookmarkPresenter.bind(this)
    bookmarksContextualModePresenter.bind(this)
    // a collection or highlight page can change the sort order
    updateCheckedSortOrder()
  }

  override fun onStop() {
    bookmarkPresenter.unbind(this)
    bookmarksContextualModePresenter.unbind(this)
    super.onStop()
  }

  override fun onDestroyView() {
    bookmarksSwipeRefresh?.isRefreshing = false
    bookmarksSwipeRefresh = null
    recyclerView = null
    bookmarksAdapter = null
    emptyStateAdapter = null
    oldPageBookmarksAdapter = null
    super.onDestroyView()
  }

  private fun onRefreshBookmarks() {
    if (syncManager.canTriggerSync) {
      syncManager.syncNow()
    } else {
      bookmarksSwipeRefresh?.isRefreshing = false
    }
  }

  // also overrides the restored spinner state
  private fun updatePullToRefresh(canTriggerSync: Boolean, isSyncing: Boolean) {
    bookmarksSwipeRefresh?.isEnabled = canTriggerSync
    bookmarksSwipeRefresh?.isRefreshing = canTriggerSync && isSyncing
  }

  // The pager calls this when the selected tab changes.
  override fun setMenuVisibility(menuVisible: Boolean) {
    super.setMenuVisibility(menuVisible)
    if (!menuVisible && ::bookmarksContextualModePresenter.isInitialized) {
      bookmarksContextualModePresenter.finishActionMode()
    }
  }

  override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
    super.onCreateOptionsMenu(menu, inflater)
    val sortItem = menu.findItem(R.id.sort)
    if (sortItem != null) {
      sortItem.isVisible = true
      sortItem.isEnabled = true

      val bookmarkPresenter = bookmarkPresenter
      optionsMenu = menu
      updateCheckedSortOrder()

      val groupByTags = menu.findItem(R.id.group_by_tags)
      groupByTags.isVisible = true
      groupByTags.isEnabled = true
      groupByTags.isChecked = bookmarkPresenter.isGroupedByTags

      val showRecents = menu.findItem(R.id.show_recents)
      showRecents.isChecked = bookmarkPresenter.isShowingRecents

      val showDates = menu.findItem(R.id.show_date)
      showDates.isChecked = bookmarkPresenter.isDateShowing
    }
  }

  override fun onDestroyOptionsMenu() {
    optionsMenu = null
    super.onDestroyOptionsMenu()
  }

  private fun updateCheckedSortOrder() {
    val isSortedByDate = bookmarkPresenter.getSortOrder() == BookmarkSortOrder.SORT_DATE_ADDED
    optionsMenu?.findItem(if (isSortedByDate) R.id.sort_date else R.id.sort_location)?.isChecked = true
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    val itemId = item.itemId
    val bookmarkPresenter = bookmarkPresenter

    when (itemId) {
      R.id.sort_date -> {
        bookmarkPresenter.setSortOrder(BookmarkSortOrder.SORT_DATE_ADDED)
        item.isChecked = true
        return true
      }

      R.id.sort_location -> {
        bookmarkPresenter.setSortOrder(BookmarkSortOrder.SORT_LOCATION)
        item.isChecked = true
        return true
      }

      R.id.group_by_tags -> {
        bookmarkPresenter.toggleGroupByTags()
        item.isChecked = bookmarkPresenter.isGroupedByTags
        return true
      }

      R.id.show_recents -> {
        bookmarkPresenter.toggleShowRecents()
        item.isChecked = bookmarkPresenter.isShowingRecents
        return true
      }

      R.id.show_date -> {
        bookmarkPresenter.toggleShowDate()
        item.isChecked = bookmarkPresenter.isDateShowing
        return true
      }
    }

    return super.onOptionsItemSelected(item)
  }

  override fun onNewRawData(rows: List<BookmarkRowData>) {
    val adapter = bookmarksAdapter ?: return
    bookmarksContextualModePresenter.finishActionMode()
    oldPageBookmarks = bookmarkPresenter.oldPageBookmarksToExplain(rows)
    oldPageBookmarksAdapter?.isShown = oldPageBookmarks != null
    adapter.setElements(bookmarkUIConverter.convertToUIResult(requireContext(), rows).toTypedArray())
    emptyStateAdapter?.isShown = rows.isEmpty() && legacyBookmarksMigrator.failure.value == null
  }

  private fun openOldPageBookmarks() {
    val tag = oldPageBookmarks ?: return
    dismissOldPageBookmarksCard()
    val context = requireContext()
    val name = CollectionNames.displayName(context, tag)
    startActivity(BookmarkListActivity.collectionIntent(context, tag.id, name))
  }

  private fun dismissOldPageBookmarksCard() {
    bookmarkPresenter.dismissOldPageBookmarksCard()
    oldPageBookmarks = null
    oldPageBookmarksAdapter?.isShown = false
  }

  override fun onAddCollectionClick() {
    if (!bookmarksContextualModePresenter.isInActionMode()) {
      (activity as? QuranActivity)?.addTag()
    }
  }

  override fun onClick(row: QuranRow, position: Int) {
    if (bookmarksContextualModePresenter.isInActionMode()) {
      toggleSelection(row, position)
      return
    }

    when {
      row.isHighlightsHeader -> bookmarkPresenter.toggleHighlightsCollapsed()

      row.isHighlightColor ->
        startActivity(BookmarkListActivity.highlightsIntent(requireContext(), row.highlightColor))

      row.rowType == QuranRow.SAVED_AYAHS ->
        startActivity(BookmarkListActivity.savedAyahsIntent(requireContext()))

      row.rowType == QuranRow.COLLECTION ->
        startActivity(BookmarkListActivity.collectionIntent(requireContext(), row.collection.id, row.text))

      !row.isHeader -> (activity as? QuranActivity)?.jumpTo(row)
    }
  }

  override fun onLongClick(row: QuranRow, position: Int): Boolean = toggleSelection(row, position)

  private fun toggleSelection(row: QuranRow, position: Int): Boolean {
    if (!row.isEditableCollection && !row.isPlacedReadingBookmark) return false
    val adapter = bookmarksAdapter ?: return false
    adapter.setItemChecked(position, !adapter.isItemChecked(position))
    if (adapter.getCheckedItems().isEmpty()) {
      bookmarksContextualModePresenter.finishActionMode()
    } else {
      bookmarksContextualModePresenter.updateActionMode()
    }
    return true
  }

  private val mOnUndoClickListener: View.OnClickListener = View.OnClickListener {
    bookmarkPresenter.cancelDeletion()
    bookmarkPresenter.requestData(true)
  }

  fun prepareContextualMenu(menu: Menu) {
    val selected = bookmarksAdapter?.getCheckedItems().orEmpty()
    menu.findItem(R.id.cab_edit_tag).isVisible = selected.singleOrNull()?.isEditableCollection == true
    menu.findItem(R.id.cab_delete).isVisible = selected.isNotEmpty()
  }

  fun onContextualActionClicked(itemId: Int): Boolean {
    val currentActivity: Activity? = activity
    val bookmarksAdapter = bookmarksAdapter
    if (currentActivity is QuranActivity && bookmarksAdapter != null) {
      when (itemId) {
        R.id.cab_delete -> {
          val selected: List<QuranRow> = bookmarksAdapter.getCheckedItems()
          val size = selected.size
          val res = resources
          bookmarkPresenter.deleteAfterSomeTime(selected)
          val recyclerView = recyclerView
          if (recyclerView != null) {
            val snackbar = Snackbar.make(
              recyclerView,
              res.getQuantityString(R.plurals.bookmark_tag_deleted, size, size),
              BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS
            )
            snackbar.setAction(R.string.undo, mOnUndoClickListener)
            snackbar.setTextColor(res.getColor(R.color.default_text))
            snackbar.getView()
              .setBackgroundColor(res.getColor(R.color.snackbar_background_color))
            snackbar.show()
          }
          return true
        }

        R.id.cab_edit_tag -> {
          val tag = bookmarksAdapter.getCheckedItems().singleOrNull()?.collection ?: return false
          currentActivity.editTag(tag.id, tag.name)
          return true
        }
      }
    }
    return false
  }

  fun onCloseContextualActionMenu() {
    bookmarksAdapter?.uncheckAll()
  }

  companion object {
    fun newInstance(): BookmarksFragment {
      return BookmarksFragment()
    }
  }
}
