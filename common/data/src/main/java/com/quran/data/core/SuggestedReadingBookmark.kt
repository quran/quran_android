package com.quran.data.core

import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.JumpLocation
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkType
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn

@SingleIn(AppScope::class)
class SuggestedReadingBookmark @Inject constructor(
  private val lastJumpLocation: LastJumpLocation,
  readingBookmarks: ReadingBookmarksInUse,
  selector: ReadingBookmarkSelector,
  appCoroutineScope: AppCoroutineScope
) {
  val bookmarkType = combine(lastJumpLocation.jump, readingBookmarks.bookmarks, readingBookmarks.justAdded, ::Triple)
    .runningFold(null as Suggestion?) { previous, (jump, bookmarks, justAdded) ->
      val previousType = previous?.takeIf { it.isPlaced }?.type
      val type = justAdded ?: selector.select(jump?.location, bookmarks, jump?.bookmarkType, previousType)
      Suggestion(type, isPlaced = bookmarks.any { it.slot == type && it !is EmptyReadingBookmark })
    }
    .map { it?.type ?: ReadingBookmarkType.additionOrder.first() }
    .stateIn(appCoroutineScope, SharingStarted.Eagerly, ReadingBookmarkType.additionOrder.first())

  fun onJump(location: JumpLocation, bookmarkType: ReadingBookmarkType? = null) {
    lastJumpLocation.update(location, bookmarkType)
  }

  // an unplaced suggestion is only a fallback, so it doesn't carry over
  private class Suggestion(val type: ReadingBookmarkType, val isPlaced: Boolean)
}
