package com.quran.labs.androidquran.ui.readingbookmark

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quran.data.model.bookmark.ReadingBookmarkTarget
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.common.ui.core.ReadingBookmarkSlots
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkChange
import com.quran.labs.androidquran.feature.reading.presenter.ReadingBookmarkTip
import com.quran.page.common.data.QuranNaming
import com.quran.page.common.data.readingBookmarkLocation

internal fun createReadingBookmarkToastView(
  context: Context,
  change: ReadingBookmarkChange,
  tip: ReadingBookmarkTip?,
  isOnlyOne: Boolean,
  quranNaming: QuranNaming,
  onUndo: () -> Unit,
  onDismiss: () -> Unit
): ComposeView {
  return ComposeView(context).apply {
    setContent {
      QuranTheme {
        ReadingBookmarkToastContent(
          change = change,
          tip = tip,
          isOnlyOne = isOnlyOne,
          quranNaming = quranNaming,
          onUndo = onUndo,
          onDismiss = onDismiss
        )
      }
    }
  }
}

@Composable
private fun ReadingBookmarkToastContent(
  change: ReadingBookmarkChange,
  tip: ReadingBookmarkTip?,
  isOnlyOne: Boolean,
  quranNaming: QuranNaming,
  onUndo: () -> Unit,
  onDismiss: () -> Unit
) {
  val text = readingBookmarkToastText(LocalContext.current, change, tip, isOnlyOne, quranNaming)
  ReadingBookmarkMovedToast(
    title = text.title,
    movedFromText = text.subtitle,
    body = text.body,
    onUndo = onUndo,
    onDismiss = onDismiss.takeIf { tip != null },
    modifier = Modifier.padding(14.dp)
  )
}

internal data class ReadingBookmarkToastText(
  val title: String,
  val subtitle: String?,
  val body: String?
)

internal fun readingBookmarkToastText(
  context: Context,
  change: ReadingBookmarkChange,
  tip: ReadingBookmarkTip?,
  isOnlyOne: Boolean,
  quranNaming: QuranNaming
): ReadingBookmarkToastText {
  val name = ReadingBookmarkSlots.displayName(context, change.slot, change.name)
  val previousLocation = change.previous
    ?.let { quranNaming.readingBookmarkLocation(context, it) }
    ?.keepNumberWithWord()

  val title = when (change) {
    is ReadingBookmarkChange.Placed -> {
      val location = quranNaming.targetLabel(context, change.target).keepNumberWithWord()
      when {
        tip == ReadingBookmarkTip.FirstPlacement ->
          context.getString(R.string.reading_bookmark_movable_education_title)
        isOnlyOne && previousLocation != null ->
          context.getString(R.string.reading_bookmark_moved_from, previousLocation)
        isOnlyOne -> context.getString(R.string.reading_bookmark_saved_at, location)
        previousLocation != null ->
          context.getString(R.string.reading_bookmark_moved_to_title, name, location)
        else -> context.getString(R.string.reading_bookmark_placed_title, name, location)
      }
    }
    is ReadingBookmarkChange.Cleared ->
      if (isOnlyOne && previousLocation != null) {
        context.getString(R.string.reading_bookmark_removed_from, previousLocation)
      } else {
        context.getString(R.string.reading_bookmark_cleared_title, name)
      }
  }

  val subtitle = when {
    isOnlyOne || previousLocation == null -> null
    change is ReadingBookmarkChange.Cleared ->
      context.getString(R.string.reading_bookmark_was_at, previousLocation)
    else -> context.getString(R.string.reading_bookmark_moved_from, previousLocation)
  }

  val body = when (tip) {
    ReadingBookmarkTip.FirstPlacement -> context.getString(R.string.reading_bookmark_movable_education_body)
    ReadingBookmarkTip.FirstMove -> context.getString(R.string.reading_bookmark_first_move_tip)
    null -> null
  }
  return ReadingBookmarkToastText(title, subtitle, body)
}

private fun QuranNaming.targetLabel(context: Context, target: ReadingBookmarkTarget): String {
  return when (target) {
    is ReadingBookmarkTarget.Page -> getSuraPageString(context, target.page)
    is ReadingBookmarkTarget.Ayah ->
      getSuraAyahString(context, target.suraAyah.sura, target.suraAyah.ayah)
  }
}

/** Stops "Ayah 7" from wrapping before the 7. */
private fun String.keepNumberWithWord(): String {
  val lastSpace = lastIndexOf(' ')
  return if (lastSpace < 0) this else replaceRange(lastSpace, lastSpace + 1, "\u00A0")
}
