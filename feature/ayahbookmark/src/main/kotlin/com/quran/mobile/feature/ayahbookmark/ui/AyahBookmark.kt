package com.quran.mobile.feature.ayahbookmark.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.tooling.preview.Preview
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionItem
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkState
import kotlinx.collections.immutable.persistentListOf
import kotlinx.coroutines.launch

@Composable
internal fun AyahBookmark(state: AyahBookmarkState, onDismissed: () -> Unit) {
  if (!state.isLoaded) return

  val sheetState = rememberBottomSheetState(
    initialValue = SheetValue.Hidden,
    enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
  )
  LaunchedEffect(state.isDismissed) {
    if (state.isDismissed) {
      if (sheetState.isVisible) {
        // A gesture can cancel the animation independently of the closing effect.
        launch { sheetState.hide() }.join()
      }
      onDismissed()
      state.eventSink(AyahBookmarkEvent.SheetClosed)
    }
  }

  ModalBottomSheet(
    onDismissRequest = { state.eventSink(AyahBookmarkEvent.Done) },
    sheetState = sheetState,
    scrimColor = Color.Transparent,
    containerColor = MaterialTheme.colorScheme.surface,
    dragHandle = null
  ) {
    AyahBookmarkSheet(
      state = state,
      modifier = Modifier.heightIn(max = LocalWindowInfo.current.containerDpSize.height * 0.7f)
    )
  }
}

private val previewState = AyahBookmarkState(
  ayah = SuraAyah(2, 34),
  isLoaded = true,
  collections = persistentListOf(
    AyahBookmarkCollectionItem("favorites", "Favorites", isDefault = true, countLabel = 12, isChecked = false),
    AyahBookmarkCollectionItem("duas", "Duas", countLabel = 8, isChecked = false),
    AyahBookmarkCollectionItem("friday", "Friday reminders", countLabel = 3, isChecked = false),
    AyahBookmarkCollectionItem("hifz", "Hifz", countLabel = 34, isChecked = true)
  ),
  suraAyahNameResolver = { _, _ -> "Surah Al-Baqarah, Ayah 34" }
)

@Preview
@Preview(uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(locale = "ar")
@Composable
private fun AyahBookmarkPreview() {
  QuranTheme {
    Surface { AyahBookmarkSheet(previewState) }
  }
}

@Preview
@Composable
private fun CreatingCollectionPreview() {
  QuranTheme {
    Surface {
      AyahBookmarkSheet(
        previewState.copy(collectionCreation = AyahBookmarkCollectionCreationState.Active(name = "Qiyam"))
      )
    }
  }
}
