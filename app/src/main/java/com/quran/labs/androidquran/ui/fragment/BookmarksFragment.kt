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
import com.quran.labs.androidquran.dao.bookmark.BookmarkRawResult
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
        bookmarksAdapter?.setShowDate(bookmarkPresenter.isDateShowing)
        item.isChecked = bookmarkPresenter.isDateShowing
        return true
      }
    }

    return super.onOptionsItemSelected(item)
  }

  override fun onNewRawData(rawItems: BookmarkRawResult) {
    val items = bookmarkUIConverter.convertToUIResult(requireContext(), rawItems)

    val bookmarksAdapter = bookmarksAdapter
    val bookmarkPresenter = bookmarkPresenter
    if (bookmarksAdapter != null) {
      if (bookmarksContextualModePresenter.isInActionMode()) {
        bookmarksContextualModePresenter.finishActionMode()
      }
      oldPageBookmarks = bookmarkPresenter.oldPageBookmarksToExplain(rawItems)
      oldPageBookmarksAdapter?.isShown = oldPageBookmarks != null
      bookmarksAdapter.setShowTags(bookmarkPresenter.shouldShowInlineTags())
      bookmarksAdapter.setShowDate(bookmarkPresenter.isDateShowing)
      bookmarksAdapter.setElements(
        items.rows.toTypedArray<QuranRow>(), items.tagMap
      )
      bookmarksAdapter.notifyDataSetChanged()

      emptyStateAdapter?.isShown = items.rows.isEmpty() && legacyBookmarksMigrator.failure.value == null
    }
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

  override fun onClick(row: QuranRow, position: Int) {
    val bookmarksAdapter = bookmarksAdapter
    val bookmarksContextualModePresenter = bookmarksContextualModePresenter
    if (bookmarksAdapter != null) {
      if (bookmarksContextualModePresenter.isInActionMode()) {
        val checked = isValidSelection(row) && !bookmarksAdapter.isItemChecked(position)
        bookmarksAdapter.setItemChecked(position, checked)
        bookmarksContextualModePresenter.invalidateActionMode(false)
      } else {
        bookmarksAdapter.setItemChecked(position, false)
        handleRowClicked(activity, row)
      }
    }
  }

  /**
   * The trailing chevron on a collection header, and a tap anywhere on a highlight color row,
   * open that collection or color as its own screen.
   */
  override fun onOpenClicked(row: QuranRow, position: Int) {
    if (bookmarksContextualModePresenter.isInActionMode()) {
      // while selecting, the chevron is part of the row rather than a way out of the screen
      onClick(row, position)
      return
    }

    val tagId = row.tagId ?: return
    startActivity(BookmarkListActivity.collectionIntent(requireContext(), tagId, row.text))
  }

  override fun onLongClick(row: QuranRow, position: Int): Boolean {
    if (isValidSelection(row)) {
      val bookmarksAdapter = bookmarksAdapter
      val bookmarksContextualModePresenter = bookmarksContextualModePresenter
      if (bookmarksAdapter != null) {
        bookmarksAdapter.setItemChecked(position, !bookmarksAdapter.isItemChecked(position))
        if (bookmarksContextualModePresenter.isInActionMode() && bookmarksAdapter.getCheckedItems()
            .isEmpty()
        ) {
          bookmarksContextualModePresenter.finishActionMode()
        } else {
          bookmarksContextualModePresenter.invalidateActionMode(true)
        }
        return true
      }
    }
    return false
  }

  private fun isValidSelection(selected: QuranRow): Boolean {
    return selected.isBookmark || selected.isEditableCollectionHeader ||
        selected.isPlacedReadingBookmark || selected.isHighlightedAyah
  }

  private val mOnUndoClickListener: View.OnClickListener = View.OnClickListener {
    bookmarkPresenter.cancelDeletion()
    bookmarkPresenter.requestData(true)
  }

  fun prepareContextualMenu(menu: Menu) {
    val bookmarksAdapter = bookmarksAdapter
    val bookmarkPresenter = bookmarkPresenter
    if (bookmarksAdapter != null) {
      val menuVisibility =
        bookmarkPresenter.getContextualOperationsForItems(bookmarksAdapter.getCheckedItems())
      menu.findItem(R.id.cab_edit_tag).isVisible = menuVisibility[0]
      menu.findItem(R.id.cab_delete).isVisible = menuVisibility[1]
      menu.findItem(R.id.cab_tag_bookmark).isVisible = menuVisibility[2]
    }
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

        R.id.cab_new_tag -> {
          currentActivity.addTag()
          return true
        }

        R.id.cab_edit_tag -> {
          handleTagEdit(currentActivity, bookmarksAdapter.getCheckedItems())
          return true
        }

        R.id.cab_tag_bookmark -> {
          handleTagBookmarks(currentActivity, bookmarksAdapter.getCheckedItems())
          return true
        }
      }
    }
    return false
  }

  fun onCloseContextualActionMenu() {
    bookmarksAdapter?.uncheckAll()
  }

  private fun handleRowClicked(activity: Activity?, row: QuranRow) {
    when {
      // tapping a collection header collapses or expands its group in place; the header's
      // trailing chevron is what opens the collection as a screen
      row.isBookmarkHeader && row.isCollapsible -> {
        bookmarkPresenter.toggleCollectionCollapsed(row.tagId ?: return)
      }

      row.isHighlightsHeader -> {
        bookmarkPresenter.toggleHighlightsCollapsed()
      }

      row.isHighlightColor -> {
        val color = row.highlightColor
        if (color != null) {
          startActivity(BookmarkListActivity.highlightsIntent(requireContext(), color))
        }
      }

      !row.isHeader && activity is QuranActivity -> {
        activity.jumpTo(row)
      }
    }
  }

  private fun handleTagEdit(activity: QuranActivity, selected: List<QuranRow>) {
    val tagId = selected.singleOrNull()?.tagId ?: return
    // Rename the stored tag; the row's text may be localized.
    val tag = bookmarksAdapter?.getTag(tagId) ?: return
    activity.editTag(tag.id, tag.name)
  }

  private fun handleTagBookmarks(activity: QuranActivity, selected: List<QuranRow>) {
    val ids = selected.mapNotNull { row -> row.bookmarkId }.toTypedArray()
    activity.tagBookmarks(ids)
  }

  companion object {
    fun newInstance(): BookmarksFragment {
      return BookmarksFragment()
    }
  }
}
