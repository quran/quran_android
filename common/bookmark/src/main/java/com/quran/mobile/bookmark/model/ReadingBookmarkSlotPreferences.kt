package com.quran.mobile.bookmark.model

import android.content.Context
import com.quran.data.dao.ReadingBookmarkSlotStore
import com.quran.data.di.AppScope
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReadingBookmarkSlotPreferences @Inject constructor(
  @ApplicationContext context: Context
) : ReadingBookmarkSlotStore {
  private val preferences = context.getSharedPreferences("reading_bookmarks_in_use", Context.MODE_PRIVATE)

  override fun load(): Map<ReadingBookmarkType, String?> {
    return ReadingBookmarkType.entries
      .filter { preferences.getBoolean(it.name, false) }
      .associateWith { preferences.getString(nameKey(it), null) }
  }

  override fun save(slots: Map<ReadingBookmarkType, String?>) {
    val editor = preferences.edit().clear()
    slots.forEach { (slot, name) ->
      editor.putBoolean(slot.name, true).putString(nameKey(slot), name)
    }
    editor.apply()
  }

  private fun nameKey(slot: ReadingBookmarkType) = "${slot.name}_name"
}
