package com.quran.mobile.feature.ayahbookmark.presenter

import app.cash.molecule.RecompositionMode
import app.cash.molecule.moleculeFlow
import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.collection.CollectionNameException
import com.quran.labs.test.TestDispatcherRule
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState.Active
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionCreationState.Inactive
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkCollectionNameError
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent.CreateCollection
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkEvent.ToggleCollection
import com.quran.mobile.feature.ayahbookmark.state.AyahBookmarkState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "en")
class AyahBookmarkPresenterTest {
  @get:Rule val dispatcherRule = TestDispatcherRule()

  private val ayah = SuraAyah(2, 34)
  private val other = SuraAyah(2, 35)
  private val dao = FakeBookmarksDao()
  private val appScope = AppCoroutineScope()
  private var reminders = 0

  @After fun tearDown() {
    appScope.cancel()
  }

  @Test fun `waits for collections and keeps special collections ahead of locale sorted names`() = runTest {
    states().test {
      assertThat(awaitItem().isLoaded).isFalse()
      runCurrent()
      expectNoEvents()

      dao.publish(
        collection("Zebra"), collection("école"), collection("Duas"),
        collection("old", name = " old PAGE BOOKMARKS "), collection("apple"),
        collection("default", name = "Starred", isDefault = true)
      )
      val loaded = awaitItem()
      assertThat(loaded.isLoaded).isTrue()
      val order = listOf("default", "old", "apple", "Duas", "école", "Zebra")
      assertThat(loaded.collections.map { it.id }).containsExactlyElementsIn(order).inOrder()
      loaded.eventSink(ToggleCollection("Zebra"))
      runCurrent()
      assertThat(expectMostRecentItem().collections.map { it.id }).containsExactlyElementsIn(order).inOrder()
    }
  }

  @Test fun `each tap immediately adds or removes only this ayah in that collection`() = runTest {
    dao.publish(collection("Duas", other), collection("Hifz", ayah))
    states().test {
      val start = awaitLoaded()
      assertThat(start.collections.map { it.isChecked }).containsExactly(false, true).inOrder()
      start.eventSink(ToggleCollection("Duas"))
      runCurrent()
      val added = expectMostRecentItem()
      assertThat(added.collections.first().isChecked).isTrue()
      assertThat(added.collections.first().countLabel).isEqualTo(2)
      assertThat(dao.stored).containsExactly(collection("Duas", other, ayah), collection("Hifz", ayah))

      added.eventSink(ToggleCollection("Duas"))
      runCurrent()
      val removed = expectMostRecentItem()
      assertThat(removed.collections.first().isChecked).isFalse()
      assertThat(removed.collections.first().countLabel).isEqualTo(1)
      assertThat(dao.stored).containsExactly(collection("Duas", other), collection("Hifz", ayah))
      assertThat(removed.isDismissed).isFalse()
    }
  }

  @Test fun `pending checks survive delayed snapshots and then follow external edits`() = runTest {
    dao.publish(collection("Duas"), collection("Hifz"))
    dao.publishWrites = false
    states().test {
      awaitLoaded().eventSink(ToggleCollection("Duas"))
      runCurrent()
      val added = awaitItem()
      assertThat(added.collections.first().isChecked).isTrue()
      assertThat(added.collections.first().countLabel).isEqualTo(1)
      expectNoEvents()

      dao.publish(collection("Duas", other), collection("Hifz", ayah))
      val changed = awaitItem()
      assertThat(changed.collections.map { it.isChecked }).containsExactly(true, true)
      assertThat(changed.collections.first().countLabel).isEqualTo(2)

      dao.publish(collection("Duas", other, ayah), collection("Hifz", ayah))
      runCurrent()
      expectNoEvents()
      dao.publish(collection("Duas", other))
      assertThat(awaitItem().collections.single().isChecked).isFalse()
    }
  }

  @Test fun `rapid taps using the same state end on the last tap even when the first write stalls`() = runTest {
    val firstWrite = CompletableDeferred<Unit>()
    dao.beforeWrite = {
      dao.beforeWrite = {}
      firstWrite.await()
    }
    dao.publish(collection("Duas"))
    states().test {
      val tap = awaitLoaded().eventSink
      tap(ToggleCollection("Duas"))
      assertThat(awaitItem().collections.single().isChecked).isTrue()
      tap(ToggleCollection("Duas"))
      assertThat(awaitItem().collections.single().isChecked).isFalse()
      runCurrent()
      assertThat(dao.writes).containsExactly("start add")
      firstWrite.complete(Unit)
      runCurrent()
      assertThat(dao.writes).containsExactly("start add", "finish add", "start remove", "finish remove").inOrder()
      assertThat(dao.stored.single().bookmarks).isEmpty()
      expectNoEvents()
    }
  }

  @Test fun `late snapshots of an earlier tap never undo a newer tap`() = runTest {
    dao.publish(collection("Duas"))
    dao.publishWrites = false
    states().test {
      val send = awaitLoaded().eventSink
      send(ToggleCollection("Duas"))
      assertThat(awaitItem().collections.single().isChecked).isTrue()
      send(ToggleCollection("Duas"))
      assertThat(awaitItem().collections.single().isChecked).isFalse()
      runCurrent()

      dao.publish(collection("Duas", ayah))
      runCurrent()
      expectNoEvents()
      dao.publish(collection("Duas"))
      runCurrent()
      expectNoEvents()
      dao.publish(collection("Duas", ayah))
      assertThat(awaitItem().collections.single().isChecked).isTrue()
    }
  }

  @Test fun `a failed write rolls back to the latest snapshot`() = runTest {
    val write = CompletableDeferred<Unit>()
    dao.beforeWrite = { write.await() }
    dao.failWrites = true
    dao.publish(collection("Duas"))
    states().test {
      awaitLoaded().eventSink(ToggleCollection("Duas"))
      assertThat(awaitItem().collections.single().isChecked).isTrue()
      dao.publish(collection("Duas", other))
      assertThat(awaitItem().collections.single().countLabel).isEqualTo(2)
      write.complete(Unit)
      val reverted = awaitItem().collections.single()
      assertThat(reverted.isChecked).isFalse()
      assertThat(reverted.countLabel).isEqualTo(1)
    }
  }

  @Test fun `creating saves the ayah and requests one reminder only after closing`() = runTest {
    dao.publish(collection("Hifz", ayah))
    states().test {
      val send = awaitLoaded().eventSink
      send(AyahBookmarkEvent.StartCreatingCollection)
      send(CreateCollection("Qiyam"))
      runCurrent()
      val created = expectMostRecentItem()
      assertThat(created.collectionCreation).isEqualTo(Inactive)
      assertThat(created.createdCollectionId).isEqualTo("id-Qiyam")
      assertThat(created.collections.last().isChecked).isTrue()
      assertThat(dao.stored).contains(collection("id-Qiyam", ayah, name = "Qiyam"))
      send(AyahBookmarkEvent.StartCreatingCollection)
      send(CreateCollection("Family"))
      runCurrent()
      assertThat(reminders).isEqualTo(0)

      send(AyahBookmarkEvent.Done)
      runCurrent()
      assertThat(expectMostRecentItem().isDismissed).isTrue()
      assertThat(reminders).isEqualTo(0)
      send(AyahBookmarkEvent.SheetClosed)
      runCurrent()
      assertThat(reminders).isEqualTo(1)
    }
  }

  @Test fun `invalid names retain the input and editing clears the error`() = runTest {
    dao.publish()
    states().test {
      val send = awaitLoaded().eventSink
      send(AyahBookmarkEvent.StartCreatingCollection)
      val errors = listOf(
        CollectionNameException.Duplicate("Duas") to AyahBookmarkCollectionNameError.Duplicate("Duas"),
        CollectionNameException.Reserved(" Favorites ") to AyahBookmarkCollectionNameError.Reserved("Favorites"),
        CollectionNameException.TooShort(1) to AyahBookmarkCollectionNameError.Empty,
        CollectionNameException.TooLong(80) to AyahBookmarkCollectionNameError.TooLong,
        IllegalArgumentException() to AyahBookmarkCollectionNameError.Unavailable
      )
      for ((failure, expected) in errors) {
        dao.beforeCreate = { throw failure }
        send(CreateCollection("input"))
        runCurrent()
        assertThat(expectMostRecentItem().collectionCreation).isEqualTo(Active("input", nameError = expected))
        send(AyahBookmarkEvent.CollectionNameChanged("edit"))
        assertThat(awaitItem().collectionCreation).isEqualTo(Active("edit"))
      }
      send(AyahBookmarkEvent.SheetClosed)
      runCurrent()
      assertThat(dao.stored).isEmpty()
      assertThat(reminders).isEqualTo(0)
    }
  }

  @Test fun `a stalled save and queued tap finish after the presenter is gone`() = runTest {
    val write = CompletableDeferred<Unit>()
    dao.beforeWrite = { write.await() }
    dao.publish(collection("Duas"), collection("Hifz", ayah))
    states().test {
      val send = awaitLoaded().eventSink
      send(ToggleCollection("Duas"))
      send(ToggleCollection("Hifz"))
      runCurrent()
      cancelAndIgnoreRemainingEvents()
    }
    write.complete(Unit)
    runCurrent()
    assertThat(dao.stored).containsExactly(collection("Duas", ayah), collection("Hifz"))
  }

  @Test fun `closing during creation still saves the ayah and shows the reminder`() = runTest {
    val create = CompletableDeferred<Unit>()
    dao.beforeCreate = { create.await() }
    dao.publish()
    states().test {
      val send = awaitLoaded().eventSink
      send(AyahBookmarkEvent.StartCreatingCollection)
      send(CreateCollection("Qiyam"))
      runCurrent()
      send(AyahBookmarkEvent.Done)
      send(AyahBookmarkEvent.SheetClosed)
      cancelAndIgnoreRemainingEvents()
    }
    create.complete(Unit)
    runCurrent()
    assertThat(dao.stored).containsExactly(collection("id-Qiyam", ayah, name = "Qiyam"))
    assertThat(reminders).isEqualTo(1)
  }

  private fun states() = AyahBookmarkPresenter(
    ayah, { reminders++ }, dao, FakeQuranNaming, appScope
  ).let { presenter ->
    moleculeFlow(RecompositionMode.Immediate) { presenter.present() }.distinctUntilChanged()
  }

  private suspend fun ReceiveTurbine<AyahBookmarkState>.awaitLoaded(): AyahBookmarkState {
    val initial = awaitItem()
    return if (initial.isLoaded) initial else awaitItem()
  }
}
