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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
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
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.HighlightColor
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
import com.quran.mobile.feature.ayahbookmark.R as AyahBookmarkR
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ui.ReadingBookmarkNameDialog
import com.quran.mobile.feature.sync.QuranSyncManager
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.readingBookmarkLocation
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class BookmarksFragment : Fragment(), QuranTouchListener, BookmarkView {
  private var bookmarksSwipeRefresh: SwipeRefreshLayout? = null
  private var recyclerView: RecyclerView? = null
  private var bookmarksAdapter: QuranListAdapter? = null
  private var emptyStateAdapter: SingleViewAdapter? = null
  private var oldPageBookmarksAdapter: SingleViewAdapter? = null
  private var oldPageBookmarks: Tag? = null
  private var snackbar: Snackbar? = null
  private var nameDialog: NameDialog? by mutableStateOf(null)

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

  @Inject
  lateinit var quranNaming: QuranNaming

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

    nameDialog = savedInstanceState?.getString(STATE_NAMED_BOOKMARK)?.let {
      NameDialog(
        slot = ReadingBookmarkType.valueOf(it),
        isNew = savedInstanceState.getBoolean(STATE_IS_NEW_BOOKMARK),
        isNameRequired = savedInstanceState.getBoolean(STATE_IS_NAME_REQUIRED)
      )
    }
    view.findViewById<ComposeView>(R.id.reading_bookmark_dialog).apply {
      setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
      setContent { nameDialog?.let { ReadingBookmarkName(it) } }
    }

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

  @Composable
  private fun ReadingBookmarkName(dialog: NameDialog) {
    QuranTheme {
      ReadingBookmarkNameDialog(
        slot = dialog.slot,
        name = if (dialog.isNew) null else bookmarkPresenter.readingBookmark(dialog.slot)?.name,
        isNew = dialog.isNew,
        isNameRequired = dialog.isNameRequired,
        onConfirm = { name ->
          if (dialog.isNew) {
            // it may take the place of a removed one
            snackbar?.dismiss()
            addReadingBookmark(dialog.slot, name.orEmpty())
          } else {
            nameDialog = null
            bookmarkPresenter.renameReadingBookmark(dialog.slot, name)
          }
        },
        onDismiss = { nameDialog = null }
      )
    }
  }

  private fun addReadingBookmark(slot: ReadingBookmarkType, name: String) {
    viewLifecycleOwner.lifecycleScope.launch {
      if (bookmarkPresenter.addReadingBookmark(slot, name)) {
        nameDialog = null
      } else if (nameDialog != null) {
        // another device just took the color, so the dialog keeps the name and takes the next color
        nameDialog = NameDialog(bookmarkPresenter.nextReadingBookmark(refused = slot) ?: slot, isNew = true)
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    super.onSaveInstanceState(outState)
    nameDialog?.let {
      outState.putString(STATE_NAMED_BOOKMARK, it.slot.name)
      outState.putBoolean(STATE_IS_NEW_BOOKMARK, it.isNew)
      outState.putBoolean(STATE_IS_NAME_REQUIRED, it.isNameRequired)
    }
  }

  override fun onStart() {
    super.onStart()
    bookmarkPresenter.bind(this)
    bookmarksContextualModePresenter.bind(this)
  }

  override fun onStop() {
    bookmarkPresenter.unbind(this)
    bookmarksContextualModePresenter.unbind(this)
    bookmarksAdapter?.showRelativeTimes()
    super.onStop()
  }

  override fun onDestroyView() {
    bookmarksSwipeRefresh?.isRefreshing = false
    bookmarksSwipeRefresh = null
    recyclerView = null
    bookmarksAdapter = null
    emptyStateAdapter = null
    oldPageBookmarksAdapter = null
    snackbar = null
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
    bookmarksAdapter?.showRelativeTimes()
  }

  override fun onCreateOptionsMenu(menu: Menu, inflater: MenuInflater) {
    super.onCreateOptionsMenu(menu, inflater)
    menu.findItem(R.id.show_recents)?.apply {
      isVisible = true
      isChecked = bookmarkPresenter.isShowingRecents
    }
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    if (item.itemId != R.id.show_recents) return super.onOptionsItemSelected(item)
    bookmarkPresenter.toggleShowRecents()
    item.isChecked = bookmarkPresenter.isShowingRecents
    return true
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

  override fun onAddReadingBookmarkClick() {
    if (bookmarksContextualModePresenter.isInActionMode()) return
    val slot = bookmarkPresenter.nextReadingBookmark() ?: return
    nameDialog = NameDialog(slot, isNew = true)
  }

  override fun onHighlightColorClick(color: HighlightColor) {
    if (!bookmarksContextualModePresenter.isInActionMode()) {
      startActivity(BookmarkListActivity.highlightsIntent(requireContext(), color))
    }
  }

  override fun onClick(row: QuranRow, position: Int) {
    if (bookmarksContextualModePresenter.isInActionMode()) {
      toggleSelection(row, position)
      return
    }

    when {
      row.rowType == QuranRow.SAVED_AYAHS ->
        startActivity(BookmarkListActivity.savedAyahsIntent(requireContext()))

      row.rowType == QuranRow.COLLECTION ->
        startActivity(BookmarkListActivity.collectionIntent(requireContext(), row.collection.id, row.text))

      !row.isHeader && row.page != 0 -> (activity as? QuranActivity)?.jumpTo(row)
    }
  }

  override fun onLongClick(row: QuranRow, position: Int): Boolean = toggleSelection(row, position)

  private fun toggleSelection(row: QuranRow, position: Int): Boolean {
    if (!row.isEditableCollection && !row.isReadingBookmark) return false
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
    bookmarkPresenter.undoDeletion()
    bookmarkPresenter.requestData(true)
  }

  fun prepareContextualMenu(menu: Menu) {
    val selected = bookmarksAdapter?.getCheckedItems().orEmpty()
    val only = selected.singleOrNull()
    menu.findItem(R.id.cab_edit_tag).apply {
      isVisible = only != null
      setTitle(if (only?.isReadingBookmark == true) AyahBookmarkR.string.readingbookmark_rename else R.string.edit_tag)
    }
    val isNothingToDelete = only != null && bookmarkPresenter.isUnusedReadingBookmark(only)
    menu.findItem(R.id.cab_delete).isVisible = selected.isNotEmpty() && !isNothingToDelete
  }

  fun onContextualActionClicked(itemId: Int): Boolean {
    val currentActivity: Activity? = activity
    val bookmarksAdapter = bookmarksAdapter
    if (currentActivity is QuranActivity && bookmarksAdapter != null) {
      when (itemId) {
        R.id.cab_delete -> {
          val selected = bookmarksAdapter.getCheckedItems().filterNot(bookmarkPresenter::isUnusedReadingBookmark)
          val message = deletedMessage(selected)
          val res = resources
          bookmarkPresenter.delete(selected)
          val recyclerView = recyclerView
          if (recyclerView != null) {
            val snackbar = Snackbar.make(
              recyclerView,
              message,
              BookmarkPresenter.DELAY_DELETION_DURATION_IN_MS
            )
            snackbar.setTextMaxLines(4)
            snackbar.setAction(R.string.undo, mOnUndoClickListener)
            snackbar.setTextColor(res.getColor(R.color.default_text))
            snackbar.getView()
              .setBackgroundColor(res.getColor(R.color.snackbar_background_color))
            snackbar.show()
            this.snackbar = snackbar
          }
          return true
        }

        R.id.cab_edit_tag -> {
          val row = bookmarksAdapter.getCheckedItems().singleOrNull() ?: return false
          if (row.isReadingBookmark) {
            // naming the unused one is the same as adding one
            val isNew = bookmarkPresenter.isUnusedReadingBookmark(row)
            nameDialog = NameDialog(row.readingBookmarkType, isNew, isNameRequired = row.page == 0)
          } else {
            val tag = row.collection ?: return false
            currentActivity.editTag(tag.id, tag.name)
          }
          return true
        }
      }
    }
    return false
  }

  private fun deletedMessage(rows: List<QuranRow>): String {
    val row = rows.singleOrNull()?.takeIf { it.isReadingBookmark }
      ?: return resources.getQuantityString(R.plurals.bookmark_tag_deleted, rows.size, rows.size)
    val location = bookmarkPresenter.readingBookmark(row.readingBookmarkType)
      ?.takeIf { bookmarkPresenter.isLastReadingBookmark(row) }
      ?.let { quranNaming.readingBookmarkLocation(requireContext(), it) }
    return if (location != null) {
      getString(R.string.reading_bookmark_removed_from, location)
    } else {
      getString(R.string.reading_bookmark_removed, row.imageContentDescription)
    }
  }

  fun onCloseContextualActionMenu() {
    bookmarksAdapter?.uncheckAll()
  }

  private class NameDialog(
    val slot: ReadingBookmarkType,
    val isNew: Boolean,
    val isNameRequired: Boolean = isNew
  )

  companion object {
    private const val STATE_NAMED_BOOKMARK = "named_reading_bookmark"
    private const val STATE_IS_NEW_BOOKMARK = "is_new_reading_bookmark"
    private const val STATE_IS_NAME_REQUIRED = "is_reading_bookmark_name_required"

    fun newInstance(): BookmarksFragment {
      return BookmarksFragment()
    }
  }
}
