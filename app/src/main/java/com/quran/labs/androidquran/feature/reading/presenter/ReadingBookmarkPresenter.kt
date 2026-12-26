package com.quran.labs.androidquran.feature.reading.presenter

import com.quran.data.core.ReadingBookmarkUpdater
import com.quran.data.dao.ReadingBookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.isAt
import com.quran.labs.androidquran.util.QuranSettings
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.seconds

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
class ReadingBookmarkPresenter @Inject constructor(
  private val readingBookmarksDao: ReadingBookmarksDao,
  private val quranSettings: QuranSettings,
  private val appCoroutineScope: AppCoroutineScope
) : ReadingBookmarkUpdater {
  private val scope = MainScope()
  private var currentJob: Job? = null
  private var readingBookmarks: List<ReadingBookmark> = emptyList()
  private var toastTimeoutJob: Job? = null
  private var screen: Screen? = null

  fun bind(screen: Screen) {
    currentJob?.cancel()
    this.screen = screen
    currentJob = readingBookmarksDao.readingBookmarksFlow()
      .onEach { readingBookmarks = it }
      .launchIn(scope)
  }

  fun unbind(screen: Screen) {
    if (this.screen === screen) {
      this.screen = null
      toastTimeoutJob?.cancel()
      toastTimeoutJob = null
      currentJob?.cancel()
      currentJob = null
    }
  }

  fun readingBookmarkFor(slot: ReadingBookmarkType): ReadingBookmark? =
    readingBookmarks.firstOrNull { it.slot == slot && it !is EmptyReadingBookmark }

  private fun nameFor(slot: ReadingBookmarkType): String? =
    readingBookmarks.firstOrNull { it.slot == slot }?.name

  override fun placeReadingBookmark(
    slot: ReadingBookmarkType,
    target: ReadingBookmarkTarget,
    isQuiet: Boolean
  ) {
    val previous = readingBookmarkFor(slot)
    if (previous?.isAt(target) != true) {
      appCoroutineScope.launch {
        when (target) {
          is ReadingBookmarkTarget.Page -> readingBookmarksDao.setPageReadingBookmark(
            slot,
            target.page
          )

          is ReadingBookmarkTarget.Ayah ->
            readingBookmarksDao.setAyahReadingBookmark(slot, target.suraAyah)
        }
      }

      if (isQuiet && previous == null) return

      // undo applies only to the page that was saved, not the one beside it
      val placedAt = if (target is ReadingBookmarkTarget.Page) target.copy(otherPage = null) else target
      showToast(
        change = ReadingBookmarkChange.Placed(slot, nameFor(slot), placedAt, previous),
        tip = when {
          previous != null -> ReadingBookmarkTip.FirstMove.takeIf { quranSettings.markReadingBookmarkMoveTipSeen() }
          else -> ReadingBookmarkTip.FirstPlacement.takeIf { quranSettings.markMovableBookmarkEducationSeen() }
        }
      )
    }
  }

  override fun clearReadingBookmark(slot: ReadingBookmarkType, isQuiet: Boolean) {
    val previous = readingBookmarkFor(slot)

    if (previous != null) {
      appCoroutineScope.launch { readingBookmarksDao.clearReadingBookmark(slot) }
      if (!isQuiet) showToast(ReadingBookmarkChange.Cleared(slot, nameFor(slot), previous), tip = null)
    }
  }

  private fun showToast(change: ReadingBookmarkChange, tip: ReadingBookmarkTip?) {
    toastTimeoutJob?.cancel()
    toastTimeoutJob = appCoroutineScope.launch {
      delay(if (tip != null) educationTimeout else changeTimeout)
      withContext(Dispatchers.Main) { dismissToast() }
    }

    screen?.showReadingBookmarkChangedToast(
      change = change,
      tip = tip,
      isOnlyOne = false,
      onUndo = { undo(change) },
      onDismiss = { dismissToast() }
    )
  }

  private fun undo(change: ReadingBookmarkChange) {
    dismissToast()
    appCoroutineScope.launch {
      val slot = change.slot
      val current = readingBookmarksDao.readingBookmarks()
        .firstOrNull { it.slot == slot && it !is EmptyReadingBookmark }

      val isStillOurs = when (change) {
        is ReadingBookmarkChange.Placed -> current?.isAt(change.target) == true
        is ReadingBookmarkChange.Cleared -> current == null
      }

      if (isStillOurs) {
        when (val previous = change.previous) {
          null -> readingBookmarksDao.clearReadingBookmark(slot)
          is PageReadingBookmark -> readingBookmarksDao.setPageReadingBookmark(slot, previous.page)
          is AyahReadingBookmark ->
            readingBookmarksDao.setAyahReadingBookmark(slot, previous.asSuraAyah())

          is EmptyReadingBookmark -> readingBookmarksDao.clearReadingBookmark(slot)
        }
      }
    }
  }

  private fun dismissToast() {
    toastTimeoutJob?.cancel()
    toastTimeoutJob = null
    screen?.dismissReadingBookmarkChangedToast()
  }

  interface Screen {
    fun showReadingBookmarkChangedToast(
      change: ReadingBookmarkChange,
      tip: ReadingBookmarkTip?,
      isOnlyOne: Boolean,
      onUndo: () -> Unit,
      onDismiss: () -> Unit
    )
    fun dismissReadingBookmarkChangedToast()
  }

  companion object {
    val educationTimeout = 9.seconds
    val changeTimeout = 5.seconds
  }
}

/** Shown once each, with the message for the change that earned it. */
enum class ReadingBookmarkTip { FirstPlacement, FirstMove }

sealed interface ReadingBookmarkChange {
  val slot: ReadingBookmarkType
  val name: String?
  val previous: ReadingBookmark?

  data class Placed(
    override val slot: ReadingBookmarkType,
    override val name: String?,
    val target: ReadingBookmarkTarget,
    override val previous: ReadingBookmark?
  ) : ReadingBookmarkChange

  data class Cleared(
    override val slot: ReadingBookmarkType,
    override val name: String?,
    override val previous: ReadingBookmark
  ) : ReadingBookmarkChange
}
