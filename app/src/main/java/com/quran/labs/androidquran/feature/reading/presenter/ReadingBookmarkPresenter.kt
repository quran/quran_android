package com.quran.labs.androidquran.feature.reading.presenter

import com.quran.data.core.ReadingBookmarkTracker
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
import com.quran.data.model.bookmark.ReadingBookmarks
import com.quran.data.model.bookmark.isAt
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.shared.persistence.model.ReadingBookmarkSession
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
  private val readingBookmarkTracker: ReadingBookmarkTracker,
  private val quranSettings: QuranSettings,
  private val appCoroutineScope: AppCoroutineScope
) : ReadingBookmarkUpdater {
  private val scope = MainScope()
  private var currentJob: Job? = null
  private var readingBookmarks: ReadingBookmarks? = null
  private var toastTimeoutJob: Job? = null
  private var shownChange: ReadingBookmarkChange? = null
  private var screen: Screen? = null

  fun bind(screen: Screen) {
    currentJob?.cancel()
    this.screen = screen
    currentJob = readingBookmarkTracker.bookmarks
      .onEach { readingBookmarks = it }
      .launchIn(scope)
  }

  fun unbind(screen: Screen) {
    if (this.screen === screen) {
      dismissToast()
      this.screen = null
      currentJob?.cancel()
      currentJob = null
    }
  }

  fun readingBookmarkFor(slot: ReadingBookmarkType): ReadingBookmark? =
    readingBookmarks?.all?.firstOrNull { it.slot == slot && it !is EmptyReadingBookmark }

  /** Takes the [session] from before a change, since the change updates it. */
  private fun isOnlyOne(slot: ReadingBookmarkType, session: ReadingBookmarkSession): Boolean =
    readingBookmarks?.inUseWith(slot, session)?.size == 1

  private fun nextTip(isMove: Boolean, isFromToolbar: Boolean): ReadingBookmarkTip? = when {
    isMove -> {
      // covers what the first placement would say
      quranSettings.markMovableBookmarkEducationSeen()
      ReadingBookmarkTip.FirstMove.takeIf { quranSettings.markReadingBookmarkMoveTipSeen() }
    }
    isFromToolbar -> null
    else -> ReadingBookmarkTip.FirstPlacement.takeIf { quranSettings.markMovableBookmarkEducationSeen() }
  }

  private fun nameFor(slot: ReadingBookmarkType): String? =
    readingBookmarks?.all?.firstOrNull { it.slot == slot }?.name

  override fun placeReadingBookmark(
    slot: ReadingBookmarkType,
    target: ReadingBookmarkTarget,
    isFromToolbar: Boolean
  ) {
    val previous = readingBookmarkFor(slot)
    if (previous?.isAt(target) != true) {
      val session = readingBookmarkTracker.session.value
      appCoroutineScope.launch { readingBookmarkTracker.place(slot, target) }

      if (isFromToolbar && isOnlyOne(slot, session) && previous == null) {
        // an Undo for another place wouldn't apply anymore
        val shownTarget = (shownChange as? ReadingBookmarkChange.Placed)?.target
        if (shownTarget != target.withoutOtherPage()) dismissToast()
        return
      }

      // undo applies only to the page that was saved, not the one beside it
      showToast(
        change = ReadingBookmarkChange.Placed(slot, nameFor(slot), target.withoutOtherPage(), previous),
        tip = nextTip(isMove = previous != null, isFromToolbar),
        session = session
      )
    }
  }

  override fun addReadingBookmark(slot: ReadingBookmarkType, name: String, target: ReadingBookmarkTarget) {
    val session = readingBookmarkTracker.session.value
    appCoroutineScope.launch {
      val added = slot.takeIf { readingBookmarkTracker.add(it, name, target) }
        // another device just took the color
        ?: readingBookmarkTracker.current().slotsToAdd.firstOrNull { readingBookmarkTracker.add(it, name, target) }
        ?: return@launch
      val change =
        ReadingBookmarkChange.Placed(added, name, target.withoutOtherPage(), previous = null, isNew = true)
      withContext(Dispatchers.Main) { showToast(change, tip = null, session) }
    }
  }

  override fun clearReadingBookmark(slot: ReadingBookmarkType, isFromToolbar: Boolean) {
    val previous = readingBookmarkFor(slot)

    if (previous != null) {
      val session = readingBookmarkTracker.session.value
      appCoroutineScope.launch { readingBookmarkTracker.clear(slot) }
      if (!isFromToolbar || !isOnlyOne(slot, session)) {
        showToast(ReadingBookmarkChange.Cleared(slot, nameFor(slot), previous), tip = null, session)
      }
    }
  }

  override fun showReadingBookmarks(target: ReadingBookmarkTarget) {
    screen?.showReadingBookmarkSheet(target)
  }

  private fun showToast(change: ReadingBookmarkChange, tip: ReadingBookmarkTip?, session: ReadingBookmarkSession) {
    toastTimeoutJob?.cancel()
    shownChange = change
    toastTimeoutJob = appCoroutineScope.launch {
      delay(if (tip != null) educationTimeout else changeTimeout)
      withContext(Dispatchers.Main) { dismissToast() }
    }

    screen?.showReadingBookmarkChangedToast(
      change = change,
      tip = tip,
      isOnlyOne = isOnlyOne(change.slot, session),
      onUndo = { undo(change, session) },
      onDismiss = { dismissToast() }
    )
  }

  private fun undo(change: ReadingBookmarkChange, session: ReadingBookmarkSession) {
    dismissToast()
    appCoroutineScope.launch {
      val slot = change.slot
      val current = readingBookmarksDao.readingBookmarks().all
        .firstOrNull { it.slot == slot && it !is EmptyReadingBookmark }

      val isStillOurs = when (change) {
        // tapping the toolbar button again clears it without a message of its own
        is ReadingBookmarkChange.Placed -> current == null || current.isAt(change.target)
        is ReadingBookmarkChange.Cleared -> current == null
      }

      if (isStillOurs) {
        readingBookmarkTracker.undo(session)
        when (val previous = change.previous) {
          null -> if (change is ReadingBookmarkChange.Placed && change.isNew) {
            readingBookmarksDao.deleteReadingBookmark(slot)
          } else {
            readingBookmarksDao.clearReadingBookmark(slot)
          }

          is PageReadingBookmark -> readingBookmarksDao.setPageReadingBookmark(slot, previous.page)
          is AyahReadingBookmark ->
            readingBookmarksDao.setAyahReadingBookmark(slot, previous.asSuraAyah())

          is EmptyReadingBookmark -> readingBookmarksDao.clearReadingBookmark(slot)
        }
      }
    }
  }

  private fun ReadingBookmarkTarget.withoutOtherPage() =
    if (this is ReadingBookmarkTarget.Page) copy(otherPage = null) else this

  private fun dismissToast() {
    toastTimeoutJob?.cancel()
    toastTimeoutJob = null
    shownChange = null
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
    fun showReadingBookmarkSheet(target: ReadingBookmarkTarget)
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
    override val previous: ReadingBookmark?,
    val isNew: Boolean = false
  ) : ReadingBookmarkChange

  data class Cleared(
    override val slot: ReadingBookmarkType,
    override val name: String?,
    override val previous: ReadingBookmark
  ) : ReadingBookmarkChange
}
