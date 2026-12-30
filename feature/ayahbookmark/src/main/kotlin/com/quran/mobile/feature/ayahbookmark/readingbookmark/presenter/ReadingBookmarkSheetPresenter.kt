package com.quran.mobile.feature.ayahbookmark.readingbookmark.presenter

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import com.quran.data.core.QuranInfo
import com.quran.data.core.ReadingBookmarkTracker
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.bookmark.AyahReadingBookmark
import com.quran.data.model.bookmark.EmptyReadingBookmark
import com.quran.data.model.bookmark.PageReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmark
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.data.model.bookmark.ReadingBookmarkType
import com.quran.data.model.bookmark.isAt
import com.quran.mobile.feature.ayahbookmark.R
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ReadingBookmarkAction
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetEvent
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSheetState
import com.quran.mobile.feature.ayahbookmark.readingbookmark.state.ReadingBookmarkSlotItem
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

@AssistedInject
class ReadingBookmarkSheetPresenter(
  @Assisted private val target: ReadingBookmarkTarget,
  @Assisted private val isNested: Boolean,
  @Assisted private val isAddingOnly: Boolean,
  @Assisted private val onAction: (ReadingBookmarkAction) -> Unit,
  private val readingBookmarkTracker: ReadingBookmarkTracker,
  private val quranNaming: QuranNaming,
  private val quranInfo: QuranInfo,
  private val appCoroutineScope: AppCoroutineScope
) {

  @AssistedFactory
  fun interface Factory {
    fun create(
      target: ReadingBookmarkTarget,
      isNested: Boolean,
      isAddingOnly: Boolean,
      onAction: (ReadingBookmarkAction) -> Unit
    ): ReadingBookmarkSheetPresenter
  }

  @Composable
  fun present(): ReadingBookmarkSheetState {
    val readingBookmarks = readingBookmarkTracker.bookmarks.collectAsState(null)
    val session = readingBookmarkTracker.session.collectAsState()

    val isEditing = remember { mutableStateOf(false) }
    val isNamingNew = remember { mutableStateOf(isAddingOnly) }
    val isDismissed = remember { mutableStateOf(false) }
    val draftNames = remember { mutableStateOf<Map<ReadingBookmarkType, String>>(emptyMap()) }

    val slots = remember(readingBookmarks.value, session.value, draftNames.value, target) {
      val bookmarks = readingBookmarks.value
      val suggested = bookmarks?.suggested(target, session.value)
      suggested?.let { bookmarks.inUseWith(it.slot, session.value) }.orEmpty().map { bookmark ->
        ReadingBookmarkSlotItem(
          slot = bookmark.slot,
          name = bookmark.name,
          draftName = draftNames.value[bookmark.slot] ?: bookmark.name.orEmpty(),
          bookmark = bookmark.takeIf { it !is EmptyReadingBookmark },
          isAtTarget = bookmark.isAt(target)
        )
      }.toImmutableList()
    }

    val newSlot = remember(readingBookmarks.value, slots) {
      readingBookmarks.value?.slotsToAdd?.firstOrNull { free -> slots.none { it.slot == free } }
    }

    val hasNothingToAdd = isAddingOnly && readingBookmarks.value != null && newSlot == null
    LaunchedEffect(hasNothingToAdd) {
      if (hasNothingToAdd) isDismissed.value = true
    }

    fun commitNames() {
      val drafts = draftNames.value
      draftNames.value = emptyMap()
      drafts.forEach { (slot, draft) ->
        val name = draft.trim().ifBlank { null }
        if (name != readingBookmarks.value?.all?.firstOrNull { it.slot == slot }?.name) {
          appCoroutineScope.launch { readingBookmarkTracker.rename(slot, name) }
        }
      }
    }

    val eventSink: (ReadingBookmarkSheetEvent) -> Unit = { event ->
      when (event) {
        ReadingBookmarkSheetEvent.StartNew -> isNamingNew.value = true

        ReadingBookmarkSheetEvent.CancelNew -> {
          isNamingNew.value = false
          if (isAddingOnly) isDismissed.value = true
        }

        is ReadingBookmarkSheetEvent.AddNew -> {
          isNamingNew.value = false
          isDismissed.value = true
          onAction(ReadingBookmarkAction.Add(event.slot, event.name, target))
        }

        ReadingBookmarkSheetEvent.StartEditing -> isEditing.value = true

        ReadingBookmarkSheetEvent.StopEditing -> {
          commitNames()
          isEditing.value = false
        }

        is ReadingBookmarkSheetEvent.NameChanged -> {
          draftNames.value += event.slot to event.name
        }

        is ReadingBookmarkSheetEvent.PlaceSlot -> {
          isDismissed.value = true
          onAction(ReadingBookmarkAction.Place(event.slot, target))
        }

        is ReadingBookmarkSheetEvent.ClearSlot -> {
          isDismissed.value = true
          onAction(ReadingBookmarkAction.Clear(event.slot))
        }

        ReadingBookmarkSheetEvent.Dismiss -> {
          commitNames()
          isDismissed.value = true
        }
      }
    }

    return ReadingBookmarkSheetState(
      target = target,
      slots = slots,
      newSlot = newSlot,
      isNested = isNested,
      isEditing = isEditing.value,
      isNamingNew = isNamingNew.value,
      isDismissed = isDismissed.value,
      targetNameResolver = { context, bookmarkTarget ->
        when (bookmarkTarget) {
          is ReadingBookmarkTarget.Page -> quranNaming.getSuraPageString(context, bookmarkTarget.page)
          is ReadingBookmarkTarget.Ayah -> {
            val suraAyah = bookmarkTarget.suraAyah
            quranNaming.getSuraAyahString(context, suraAyah.sura, suraAyah.ayah)
          }
        }
      },
      locationNameResolver = { context, bookmark -> locationName(context, bookmark) },
      eventSink = eventSink
    )
  }

  private fun locationName(context: Context, bookmark: ReadingBookmark): String {
    return when (bookmark) {
      is PageReadingBookmark -> quranNaming.getSuraPageString(context, bookmark.page)
      is AyahReadingBookmark -> context.getString(
        R.string.readingbookmark_ayah_location,
        quranNaming.getSuraAyahString(context, bookmark.sura, bookmark.ayah),
        quranInfo.getPageFromSuraAyah(bookmark.sura, bookmark.ayah)
      )
      is EmptyReadingBookmark -> ""
    }
  }
}
