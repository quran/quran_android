package com.quran.labs.androidquran.ui.helpers

import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.RecyclerView

/** One full-width item for a ConcatAdapter, such as a header, that the list shows while [isShown]. */
class SingleViewAdapter(
  private val createView: (parent: ViewGroup) -> View,
  private val bindView: (View) -> Unit = {}
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

  var isShown = true
    set(value) {
      if (field == value) return
      field = value
      if (value) notifyItemInserted(0) else notifyItemRemoved(0)
    }

  override fun getItemCount(): Int = if (isShown) 1 else 0

  override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder =
    object : RecyclerView.ViewHolder(createView(parent)) {}

  override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) = bindView(holder.itemView)
}
