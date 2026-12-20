package com.quran.mobile.feature.ayahbookmark.state

import android.content.Context
import androidx.compose.runtime.Immutable
import com.quran.data.model.SuraAyah
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf

@Immutable
data class AyahBookmarkState(
  val ayah: SuraAyah,
  val isLoaded: Boolean = false,
  val collections: ImmutableList<AyahBookmarkCollectionItem> = persistentListOf(),
  val collectionCreation: AyahBookmarkCollectionCreationState = AyahBookmarkCollectionCreationState.Inactive,
  val createdCollectionId: String? = null,
  val isDismissed: Boolean = false,
  val suraAyahNameResolver: (Context, SuraAyah) -> String,
  val eventSink: (AyahBookmarkEvent) -> Unit = {}
)

@Immutable
data class AyahBookmarkCollectionItem(
  val id: String,
  val name: String,
  val isDefault: Boolean = false,
  val countLabel: Int,
  val isChecked: Boolean
)

@Immutable
sealed interface AyahBookmarkCollectionCreationState {
  data object Inactive : AyahBookmarkCollectionCreationState

  data class Active(
    val name: String,
    val isSubmitting: Boolean = false,
    val nameError: AyahBookmarkCollectionNameError? = null
  ) : AyahBookmarkCollectionCreationState
}

/** Why a new collection's name was refused. */
@Immutable
sealed interface AyahBookmarkCollectionNameError {
  data class Duplicate(val existingName: String) : AyahBookmarkCollectionNameError
  data class Reserved(val name: String) : AyahBookmarkCollectionNameError
  data object Empty : AyahBookmarkCollectionNameError
  data object TooLong : AyahBookmarkCollectionNameError

  /** Refused for a reason without its own message. */
  data object Unavailable : AyahBookmarkCollectionNameError
}

sealed interface AyahBookmarkEvent {
  data class ToggleCollection(val id: String) : AyahBookmarkEvent
  data object StartCreatingCollection : AyahBookmarkEvent
  data object CancelCreatingCollection : AyahBookmarkEvent
  data class CollectionNameChanged(val name: String) : AyahBookmarkEvent
  data class CreateCollection(val name: String) : AyahBookmarkEvent
  data object Done : AyahBookmarkEvent
  data object SheetClosed : AyahBookmarkEvent
}
