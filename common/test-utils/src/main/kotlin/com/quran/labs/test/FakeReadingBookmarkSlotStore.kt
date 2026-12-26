package com.quran.labs.test

import com.quran.data.dao.ReadingBookmarkSlotStore
import com.quran.data.model.bookmark.ReadingBookmarkType

class FakeReadingBookmarkSlotStore(vararg inUse: ReadingBookmarkType) : ReadingBookmarkSlotStore {
  var slots: Map<ReadingBookmarkType, String?> = inUse.associateWith { null }

  override fun load() = slots

  override fun save(slots: Map<ReadingBookmarkType, String?>) {
    this.slots = slots
  }
}
