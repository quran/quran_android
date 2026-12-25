package com.quran.mobile.feature.ayahbookmark.presenter

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.quran.data.dao.BookmarksDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.collection.CollectionNameException
import com.quran.data.model.collection.OldPageBookmarksCollection
import com.quran.data.model.collection.ReadingCollectionBookmarks
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState.Active
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState.Inactive
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionItem
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionNameError
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkState
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.Assisted
import dev.zacsweers.metro.AssistedFactory
import dev.zacsweers.metro.AssistedInject
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.Collator

@AssistedInject
class AyahBookmarkPresenter(
  @Assisted private val currentAyah: SuraAyah,
  @Assisted private val onCollectionCreated: () -> Unit,
  private val bookmarksDao: BookmarksDao,
  private val quranNaming: QuranNaming,
  private val appCoroutineScope: AppCoroutineScope
) {
  @AssistedFactory
  fun interface Factory {
    fun create(currentAyah: SuraAyah, onCollectionCreated: () -> Unit): AyahBookmarkPresenter
  }

  private val writes = Mutex()
  private val collator = Collator.getInstance().apply { strength = Collator.SECONDARY }
  private val order = compareByDescending<AyahBookmarkCollectionItem> { it.isDefault }
    .thenByDescending { OldPageBookmarksCollection.matches(it.name) }
    .thenBy(collator) { it.name }
    .thenBy { it.id }

  private var stored by mutableStateOf<List<AyahBookmarkCollectionItem>?>(null)
  private val pending = mutableStateMapOf<String, MembershipChange>()
  private var creation by mutableStateOf<AyahBookmarkCollectionCreationState>(Inactive)
  private var createdCollectionId by mutableStateOf<String?>(null)
  private var isDismissed by mutableStateOf(false)

  @Composable
  fun present(): AyahBookmarkState {
    LaunchedEffect(Unit) {
      bookmarksDao.collectionsWithBookmarksFlow().collect { collections ->
        val rows = collections.map { it.toRow() }.sortedWith(order)
        stored = rows
        for (row in rows) {
          val change = pending[row.id] ?: continue
          if (row.isChecked == change.checked) {
            change.observed = true
            if (change.saved) pending.remove(row.id)
          }
        }
      }
    }

    return AyahBookmarkState(
      ayah = currentAyah,
      isLoaded = stored != null,
      collections = stored.orEmpty().map { row ->
        val checked = pending[row.id]?.checked ?: row.isChecked
        if (checked == row.isChecked) row else row.copy(
          isChecked = checked,
          countLabel = row.countLabel + if (checked) 1 else -1
        )
      }.toImmutableList(),
      collectionCreation = creation,
      createdCollectionId = createdCollectionId,
      isDismissed = isDismissed,
      suraAyahNameResolver = { context, ayah -> quranNaming.getSuraAyahString(context, ayah.sura, ayah.ayah) },
      eventSink = ::handleEvent
    )
  }

  private fun ReadingCollectionBookmarks.toRow() = AyahBookmarkCollectionItem(
    id = readingCollection.id,
    name = readingCollection.name,
    isDefault = readingCollection.isDefault,
    countLabel = bookmarks.size,
    isChecked = bookmarks.any { it.sura == currentAyah.sura && it.ayah == currentAyah.ayah }
  )

  private fun handleEvent(event: AyahBookmarkEvent) {
    when (event) {
      is AyahBookmarkEvent.ToggleCollection -> {
        val id = event.id
        val checked = pending[id]?.checked ?: stored?.find { it.id == id }?.isChecked ?: return
        val change = MembershipChange(!checked)
        pending[id] = change
        enqueue { save(id, change) }
      }
      AyahBookmarkEvent.StartCreatingCollection -> creation = Active(name = "")
      AyahBookmarkEvent.CancelCreatingCollection -> creation = Inactive
      is AyahBookmarkEvent.CollectionNameChanged -> {
        val active = creation as? Active ?: return
        creation = active.copy(name = event.name, nameError = null)
      }
      is AyahBookmarkEvent.CreateCollection -> {
        if ((creation as? Active)?.isSubmitting == true) return
        creation = Active(event.name, isSubmitting = true)
        enqueue { createCollection(event.name) }
      }
      AyahBookmarkEvent.Done -> isDismissed = true
      AyahBookmarkEvent.SheetClosed -> enqueue {
        if (createdCollectionId != null) onCollectionCreated()
      }
    }
  }

  private fun enqueue(action: suspend () -> Unit) {
    appCoroutineScope.launch(Dispatchers.Main.immediate) {
      writes.withLock { action() }
    }
  }

  private suspend fun createCollection(name: String) {
    val collection = try {
      bookmarksDao.addCollection(name)
    } catch (exception: CancellationException) {
      throw exception
    } catch (exception: CollectionNameException) {
      creation = Active(name, nameError = exception.asNameError())
      return
    } catch (_: Exception) {
      creation = Active(name, nameError = AyahBookmarkCollectionNameError.Unavailable)
      return
    }
    val change = MembershipChange(checked = true)
    pending[collection.id] = change
    createdCollectionId = collection.id
    creation = Inactive
    save(collection.id, change)
  }

  private suspend fun save(id: String, change: MembershipChange) {
    // A previous snapshot can already match the last tap in a double tap.
    change.observed = false
    change.saved = try {
      bookmarksDao.setAyahBookmarkInCollection(currentAyah, id, change.checked)
    } catch (exception: CancellationException) {
      throw exception
    } catch (_: Exception) {
      false
    }
    if (pending[id] === change && (!change.saved || change.observed)) {
      pending.remove(id)
    }
  }

  private class MembershipChange(val checked: Boolean) {
    var saved = false
    var observed = false
  }

  private fun CollectionNameException.asNameError(): AyahBookmarkCollectionNameError {
    return when (this) {
      is CollectionNameException.Duplicate ->
        AyahBookmarkCollectionNameError.Duplicate(existingName)
      is CollectionNameException.Reserved -> AyahBookmarkCollectionNameError.Reserved(name.trim())
      is CollectionNameException.TooShort -> AyahBookmarkCollectionNameError.Empty
      is CollectionNameException.TooLong -> AyahBookmarkCollectionNameError.TooLong
    }
  }
}
