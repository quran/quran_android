package com.quran.labs.androidquran.ui.helpers

import android.app.SearchManager
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.provider.BaseColumns
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.appcompat.widget.SearchView
import androidx.cursoradapter.widget.CursorAdapter
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.data.SearchHistory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Lists previous searches in this view's dropdown while its text is empty.
 *
 * Call this after [SearchView.setSearchableInfo], which installs the suggestions shown otherwise.
 */
fun SearchView.showSearchHistory(searchHistory: SearchHistory, scope: CoroutineScope) {
  val suggestions = suggestionsAdapter ?: return
  lateinit var adapter: SearchHistoryAdapter
  adapter = SearchHistoryAdapter(context, suggestions, searchHistory) { query ->
    scope.launch {
      searchHistory.remove(query)
      // otherwise, the history is no longer what's being shown
      if (this@showSearchHistory.query.isBlank()) adapter.filter.filter("")
    }
  }
  suggestionsAdapter = adapter

  setOnSuggestionListener(object : SearchView.OnSuggestionListener {
    // moving through the history with a keyboard shouldn't change the text, which would hide it
    override fun onSuggestionSelect(position: Int) = adapter.queryAt(position) != null

    override fun onSuggestionClick(position: Int): Boolean {
      val query = adapter.queryAt(position) ?: return false
      setQuery(query, true)
      // keeps suggestions for the new text from opening on top of the results
      clearFocus()
      return true
    }
  })

  // SearchView only does this for its own adapter
  addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
    override fun onViewAttachedToWindow(v: View) {}
    override fun onViewDetachedFromWindow(v: View) = adapter.changeCursor(null)
  })
}

/** Shows [searchHistory] for blank text, and leaves everything else to [suggestions]. */
internal class SearchHistoryAdapter(
  context: Context,
  private val suggestions: CursorAdapter,
  private val searchHistory: SearchHistory,
  private val onRemove: (String) -> Unit
) : CursorAdapter(context, null, 0) {
  private val inflater = LayoutInflater.from(context)

  /** The previous search at [position], or null if suggestions are being shown. */
  fun queryAt(position: Int): String? {
    val history = cursor as? HistoryCursor ?: return null
    return if (history.moveToPosition(position)) history.query else null
  }

  override fun runQueryOnBackgroundThread(constraint: CharSequence?): Cursor? {
    return if (constraint.isNullOrBlank()) {
      HistoryCursor(searchHistory.queries())
    } else {
      suggestions.runQueryOnBackgroundThread(constraint)
    }
  }

  override fun changeCursor(cursor: Cursor?) {
    super.changeCursor(cursor)
    suggestions.changeCursor(if (cursor is HistoryCursor) null else cursor)
  }

  override fun convertToString(cursor: Cursor?): CharSequence? {
    return if (cursor is HistoryCursor) cursor.query else suggestions.convertToString(cursor)
  }

  override fun getViewTypeCount() = 2

  override fun getItemViewType(position: Int) = if (cursor is HistoryCursor) 1 else 0

  override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
    return if (cursor is HistoryCursor) {
      super.getView(position, convertView, parent)
    } else {
      suggestions.getView(position, convertView, parent)
    }
  }

  override fun newView(context: Context, cursor: Cursor, parent: ViewGroup?): View =
    inflater.inflate(R.layout.search_history_row, parent, false)

  override fun bindView(view: View, context: Context, cursor: Cursor) {
    val query = (cursor as HistoryCursor).query
    view.findViewById<TextView>(R.id.search_history_query).text = query
    view.findViewById<View>(R.id.search_history_remove).apply {
      contentDescription = context.getString(R.string.remove_from_search_history, query)
      setOnClickListener { onRemove(query) }
    }
  }

  private class HistoryCursor(queries: List<String>) :
    MatrixCursor(arrayOf(BaseColumns._ID, SearchManager.SUGGEST_COLUMN_TEXT_1), queries.size) {

    val query: String get() = getString(1)

    init {
      queries.forEachIndexed { index, query -> addRow(arrayOf<Any>(index, query)) }
    }
  }
}
