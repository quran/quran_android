package com.quran.labs.androidquran.ui.helpers

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.PorterDuff
import android.graphics.Rect
import android.util.SparseBooleanArray
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.util.set
import androidx.core.util.size
import androidx.core.util.valueIterator
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.core.widget.TextViewCompat
import androidx.recyclerview.widget.RecyclerView
import com.quran.data.model.bookmark.Tag
import com.quran.data.model.highlight.HighlightColor
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.CollectionNames
import com.quran.labs.androidquran.common.ui.core.HighlightColorSpec
import com.quran.labs.androidquran.common.ui.core.HighlightColors
import com.quran.labs.androidquran.common.ui.core.displayTime
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.ui.util.TypefaceManager
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.labs.androidquran.view.JuzView
import com.quran.labs.androidquran.view.NameListTextView
import com.quran.labs.androidquran.view.TagsViewGroup
import com.quran.labs.androidquran.view.TimeTextView
import com.quran.mobile.common.ui.core.R as CoreR
import com.quran.mobile.feature.ayahbookmark.R as AyahBookmarkR

class QuranListAdapter(
  private val context: Context,
  private val recyclerView: RecyclerView,
  private var elements: Array<QuranRow>,
  private val isEditable: Boolean
) : RecyclerView.Adapter<RecyclerView.ViewHolder>(),
  View.OnClickListener, View.OnLongClickListener {

  private val inflater = LayoutInflater.from(context)
  private val checkedState = SparseBooleanArray()
  private val touchedPoint = Rect()
  private val emptyColorAlpha =
    ResourcesCompat.getFloat(context.resources, R.dimen.empty_highlight_alpha)
  private var tagMap: Map<String, Tag> = emptyMap()

  private var touchListener: QuranTouchListener? = null

  /** A tap on any row's time changes this for all of them. */
  private var isShowingExactTimes = false

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
    return when (viewType) {
      VIEW_TYPE_HEADER ->
        NumberedHolder(inflater.inflate(R.layout.index_header_row, parent, false))

      VIEW_TYPE_SECTION_HEADER ->
        SectionHeaderHolder(inflater.inflate(R.layout.index_section_header_row, parent, false))

      VIEW_TYPE_COUNTED_ROW ->
        CountedRowHolder(
          inflater.inflate(R.layout.index_counted_row, parent, false)
        )

      VIEW_TYPE_HIGHLIGHTS ->
        HighlightsHolder(inflater.inflate(R.layout.index_highlights_row, parent, false) as ViewGroup)

      else -> ViewHolder(inflater.inflate(R.layout.index_sura_row, parent, false))
    }
  }

  override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
    when (getItemViewType(position)) {
      VIEW_TYPE_HEADER -> bindHeader(holder as NumberedHolder, position)
      VIEW_TYPE_SECTION_HEADER -> bindSectionHeader(holder as SectionHeaderHolder, position)
      VIEW_TYPE_COUNTED_ROW -> bindCountedRow(holder as CountedRowHolder, position)
      VIEW_TYPE_HIGHLIGHTS -> bindHighlights(holder as HighlightsHolder, position)
      else -> bindRow(holder as ViewHolder, position)
    }
  }

  override fun getItemCount(): Int = elements.size

  override fun getItemId(position: Int): Long = position.toLong()

  override fun getItemViewType(position: Int): Int {
    return when (elements[position].rowType) {
      QuranRow.HEADER -> VIEW_TYPE_HEADER
      QuranRow.READING_BOOKMARKS_HEADER, QuranRow.HIGHLIGHTS_HEADER, QuranRow.SAVED_AYAHS_HEADER,
      QuranRow.SECTION_HEADER ->
        VIEW_TYPE_SECTION_HEADER

      QuranRow.ALL_SAVED_AYAHS, QuranRow.COLLECTION -> VIEW_TYPE_COUNTED_ROW
      QuranRow.HIGHLIGHTS -> VIEW_TYPE_HIGHLIGHTS
      else -> VIEW_TYPE_ROW
    }
  }

  override fun onClick(v: View) {
    val position = adapterPosition(v)
    if (position != RecyclerView.NO_POSITION) {
      val isSelecting = checkedState.valueIterator().asSequence().any { it }
      if (takeTimePress(v) && !isSelecting) {
        showTimes(isExact = !isShowingExactTimes)
        return
      }

      val element = elements[position]
      if (touchListener == null) {
        (context as QuranActivity).jumpTo(element)
      } else {
        touchListener?.onClick(element, position)
      }
    }
  }

  override fun onLongClick(v: View): Boolean {
    touchListener?.let { listener ->
      val position = adapterPosition(v)
      if (position != RecyclerView.NO_POSITION) {
        val isHandled = listener.onLongClick(elements[position], position)
        // otherwise a click follows
        if (isHandled) takeTimePress(v)
        return isHandled
      }
    }
    return false
  }

  private fun takeTimePress(v: View): Boolean =
    (recyclerView.findContainingViewHolder(v) as? ViewHolder)?.takeTimePress() == true

  // the position in this adapter, which can sit behind a header in a ConcatAdapter
  private fun adapterPosition(v: View): Int =
    recyclerView.findContainingViewHolder(v)?.bindingAdapterPosition ?: RecyclerView.NO_POSITION

  fun setElements(elements: Array<QuranRow>, tagMap: Map<String, Tag> = emptyMap()) {
    this.elements = elements
    this.tagMap = tagMap
    notifyDataSetChanged()
  }

  /** Also brings times such as "5 minutes ago" up to date. */
  fun showRelativeTimes() = showTimes(isExact = false)

  private fun showTimes(isExact: Boolean) {
    isShowingExactTimes = isExact
    // a payload skips the fade between the two
    notifyItemRangeChanged(0, itemCount, Unit)
  }

  fun isItemChecked(position: Int): Boolean = checkedState[position]

  fun setItemChecked(position: Int, checked: Boolean) {
    checkedState[position] = checked
    notifyItemChanged(position)
  }

  fun uncheckAll() {
    checkedState.clear()
    notifyDataSetChanged()
  }

  fun getCheckedItems(): List<QuranRow> {
    val result = ArrayList<QuranRow>()
    val count = checkedState.size
    val elements = itemCount
    for (i in 0 until count) {
      val key = checkedState.keyAt(i)
      // TODO: figure out why sometimes elements > key
      if (checkedState[key] && elements > key) {
        result.add(getQuranRow(key))
      }
    }
    return result
  }

  fun setQuranTouchListener(listener: QuranTouchListener) {
    touchListener = listener
  }

  private fun getQuranRow(position: Int): QuranRow = elements[position]

  private fun bindRow(holder: ViewHolder, position: Int) {
    val item = elements[position]
    holder.title.typeface = if (item.isUthmaniText) {
      TypefaceManager.getUthmaniTypeface(context)
    } else {
      holder.defaultTitleTypeface
    }
    bindHeader(holder, position)

    with(holder) {
      (title as NameListTextView).nameList = item.text.takeIf { item.isSuraList }
      number.text = QuranUtils.getLocalizedNumber(item.sura)
      metadata.visibility = View.VISIBLE
      metadata.setText(item.metadata, item.time?.let { displayTime(context, it, isShowingExactTimes) })
      setTimesAction(item.time != null)
      tags.visibility = View.GONE
      image.contentDescription = item.imageContentDescription

      when {
        item.juzType != null -> {
          image.setImageDrawable(
            JuzView(context, item.juzType, item.juzOverlayText)
          )
          image.visibility = View.VISIBLE
          number.visibility = View.GONE
        }
        item.imageResource == null -> {
          number.visibility = View.VISIBLE
          image.visibility = View.GONE
        }
        else -> {
          image.setImageResource(item.imageResource)
          if (item.imageFilterColorResource == null) {
            image.colorFilter = null
          } else {
            image.setColorFilter(
              ContextCompat.getColor(context, item.imageFilterColorResource), PorterDuff.Mode.SRC_ATOP
            )
          }

          image.visibility = View.VISIBLE
          number.visibility = View.GONE

          val tagList = item.bookmark?.tags.orEmpty().mapNotNull { id ->
            tagMap[id]?.let { tag -> tag.copy(name = CollectionNames.displayName(context, tag)) }
          }
          if (tagList.isNotEmpty()) {
            tags.setTags(tagList)
            tags.visibility = View.VISIBLE
          }
        }
      }
    }
  }

  private fun bindHeader(holder: NumberedHolder, pos: Int) {
    val item = elements[pos]
    holder.title.text = item.text
    val trailingNumber = item.itemCount ?: item.page
    if (trailingNumber == 0) {
      holder.pageNumber.visibility = View.GONE
    } else {
      holder.pageNumber.visibility = View.VISIBLE
      holder.pageNumber.text = QuranUtils.getLocalizedNumber(trailingNumber)
    }
    holder.setChecked(isItemChecked(pos))
    holder.setEnabled(isEnabled(pos))
  }

  private fun bindSectionHeader(holder: SectionHeaderHolder, pos: Int) {
    val item = elements[pos]
    val isSavedAyahs = item.rowType == QuranRow.SAVED_AYAHS_HEADER
    holder.title.text = item.text
    holder.description.text = item.metadata
    holder.description.isVisible = item.metadata != null
    holder.add.isVisible = isSavedAyahs || item.rowType == QuranRow.READING_BOOKMARKS_HEADER
    holder.add.contentDescription = context.getString(
      if (isSavedAyahs) AyahBookmarkR.string.ayahbookmark_new_collection else AyahBookmarkR.string.readingbookmark_new
    )
    holder.add.setOnClickListener {
      if (isSavedAyahs) touchListener?.onAddCollectionClick() else touchListener?.onAddReadingBookmarkClick()
    }
  }

  private fun bindCountedRow(holder: CountedRowHolder, pos: Int) {
    val item = elements[pos]
    holder.title.text = item.text

    holder.pageNumber.visibility = View.VISIBLE
    holder.pageNumber.text = QuranUtils.getLocalizedNumber(item.itemCount ?: 0)

    holder.icon.setImageResource(item.imageResource)
    holder.icon.setColorFilter(
      ContextCompat.getColor(context, item.imageFilterColorResource), PorterDuff.Mode.SRC_ATOP
    )
    holder.itemView.foreground = if (item.rowType == QuranRow.ALL_SAVED_AYAHS) {
      ContextCompat.getDrawable(context, R.drawable.row_divider)
    } else {
      null
    }

    holder.setChecked(isItemChecked(pos))
    holder.setEnabled(isEnabled(pos))
  }

  private fun bindHighlights(holder: HighlightsHolder, pos: Int) {
    val counts = elements[pos].highlightCounts
    holder.swatches.forEach { (spec, swatch) ->
      val count = counts[spec.highlightColor] ?: 0
      val number = QuranUtils.getLocalizedNumber(count)
      swatch.text = number
      swatch.contentDescription = "${context.getString(spec.nameResourceId)}, $number"
      swatch.alpha = if (count == 0) emptyColorAlpha else 1f
    }
  }

  private fun isEnabled(position: Int): Boolean {
    val row = elements[position]
    return !isEditable || !row.isHeader
  }

  open inner class HeaderHolder(itemView: View) : RecyclerView.ViewHolder(itemView) {
    val title: TextView = itemView.findViewById(R.id.title)
  }

  private inner class SectionHeaderHolder(itemView: View) : HeaderHolder(itemView) {
    val description: TextView = itemView.findViewById(R.id.description)
    val add: View = itemView.findViewById(R.id.add)
  }

  private open inner class NumberedHolder(itemView: View) : HeaderHolder(itemView) {
    val pageNumber: TextView = itemView.findViewById(R.id.pageNumber)

    fun setEnabled(enabled: Boolean) {
      itemView.setOnClickListener(
        if (enabled) this@QuranListAdapter else null
      )
      itemView.setOnLongClickListener(
        if (isEditable && enabled) this@QuranListAdapter else null
      )
    }

    fun setChecked(checked: Boolean) {
      itemView.isActivated = checked
    }
  }

  private inner class ViewHolder(itemView: View) : NumberedHolder(itemView) {
    val defaultTitleTypeface = title.typeface
    val metadata: TimeTextView = itemView.findViewById(R.id.metadata)
    val number: TextView = itemView.findViewById(R.id.suraNumber)
    val image: ImageView = itemView.findViewById(R.id.rowIcon)
    val tags: TagsViewGroup = itemView.findViewById(R.id.tags)

    private var isTimePressed = false
    private var timesActionId = View.NO_ID

    init {
      @SuppressLint("ClickableViewAccessibility") // see setTimesAction
      itemView.setOnTouchListener { _, event ->
        when (event.actionMasked) {
          MotionEvent.ACTION_DOWN -> isTimePressed = isOnTime(event)
          MotionEvent.ACTION_CANCEL -> isTimePressed = false
        }
        false
      }
    }

    fun takeTimePress(): Boolean = isTimePressed.also { isTimePressed = false }

    private fun isOnTime(event: MotionEvent): Boolean {
      touchedPoint.set(event.x.toInt(), event.y.toInt(), 0, 0)
      (itemView as ViewGroup).offsetRectIntoDescendantCoords(metadata, touchedPoint)
      return metadata.isOnTime(touchedPoint.left.toFloat(), touchedPoint.top.toFloat())
    }

    fun setTimesAction(hasTime: Boolean) {
      ViewCompat.removeAccessibilityAction(itemView, timesActionId)
      if (hasTime) {
        val label = if (isShowingExactTimes) CoreR.string.show_relative_times else CoreR.string.show_exact_times
        timesActionId = ViewCompat.addAccessibilityAction(itemView, context.getString(label)) { _, _ ->
          showTimes(isExact = !isShowingExactTimes)
          true
        }
      }
    }
  }

  private inner class CountedRowHolder(itemView: View) : NumberedHolder(itemView) {
    val icon: ImageView = itemView.findViewById(R.id.rowIcon)
  }

  private inner class HighlightsHolder(row: ViewGroup) : RecyclerView.ViewHolder(row) {
    val swatches: List<Pair<HighlightColorSpec, TextView>> = HighlightColors.sorted.map { spec ->
      val swatch = inflater.inflate(R.layout.index_highlight_color, row, false) as TextView
      val color = ContextCompat.getColor(context, HighlightTypes.listColor(spec.highlightColor))
      TextViewCompat.setCompoundDrawableTintList(swatch, ColorStateList.valueOf(color))
      swatch.setOnClickListener { touchListener?.onHighlightColorClick(spec.highlightColor) }
      row.addView(swatch)
      spec to swatch
    }
  }

  interface QuranTouchListener {
    fun onClick(row: QuranRow, position: Int)
    fun onLongClick(row: QuranRow, position: Int): Boolean
    fun onAddCollectionClick() = Unit
    fun onAddReadingBookmarkClick() = Unit
    fun onHighlightColorClick(color: HighlightColor) = Unit
  }

  private companion object {
    private const val VIEW_TYPE_HEADER = 0
    private const val VIEW_TYPE_ROW = 1
    private const val VIEW_TYPE_COUNTED_ROW = 2
    private const val VIEW_TYPE_SECTION_HEADER = 3
    private const val VIEW_TYPE_HIGHLIGHTS = 4
  }
}
