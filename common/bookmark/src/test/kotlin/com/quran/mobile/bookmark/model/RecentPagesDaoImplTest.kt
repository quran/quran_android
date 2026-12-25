package com.quran.mobile.bookmark.model

import app.cash.turbine.test
import android.content.Context
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.data.model.bookmark.RecentPage
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.pages.data.warsh.WarshDataSource
import com.quran.labs.test.FakeSettings
import com.quran.mobile.bookmark.di.MobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.model.ReadingSession
import com.quran.shared.persistence.repository.readingsession.repository.ReadingSessionsRepositoryImpl
import com.quran.shared.persistence.util.toPlatform
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner
import kotlin.time.Instant

@RunWith(RobolectricTestRunner::class)
class RecentPagesDaoImplTest {

  private lateinit var repository: ReadingSessionsRepositoryImpl
  private lateinit var quranInfo: QuranInfo
  private lateinit var dao: RecentPagesDaoImpl
  private lateinit var settings: FakeSettings
  private lateinit var timestampProvider: FakeMobileSyncTimestampProvider

  @Before
  fun setup() {
    val context = RuntimeEnvironment.getApplication().applicationContext as Context
    context.deleteDatabase("user_data.db")
    val mobileSyncDatabase = MobileSyncDatabase(context)
    repository = ReadingSessionsRepositoryImpl(mobileSyncDatabase.database.synced)
    quranInfo = QuranInfo(MadaniDataSource())
    settings = FakeSettings()
    timestampProvider = FakeMobileSyncTimestampProvider()
    dao = RecentPagesDaoImpl(
      quranInfoProvider = { quranInfo },
      settings = settings,
      readingSessionsRepository = repository,
      timestampProvider = timestampProvider
    )
  }

  @Test
  fun `recent pages are empty when no reading sessions exist`() = runTest {
    assertThat(dao.recentPages()).isEmpty()
  }

  @Test
  fun `new collectors see committed local and synced visits immediately`() = runTest {
    val pages = dao.recentPagesFlow()
    assertThat(pages.first()).isEmpty()

    dao.saveRecentPage(null, 50, 50)
    assertThat(pages.first().map { it.page }).containsExactly(50)

    seedSession(200, timestampProvider.timestampSeconds + 1)
    seedSession(300, timestampProvider.timestampSeconds - 1)
    assertThat(pages.first().map { it.page }).containsExactly(200, 50, 300).inOrder()

    dao.removeRecentPages()
    assertThat(pages.first()).isEmpty()
  }

  @Test
  fun `save recent page stores first ayah on page as reading session`() = runTest {
    val id = dao.saveRecentPage(null, 50, 50)

    val recentPages = dao.recentPages()
    val sessions = repository.getReadingSessions()
    val pageBounds = quranInfo.getPageBounds(50)

    assertThat(recentPages.map { it.page }).containsExactly(50)
    assertThat(sessions).hasSize(1)
    assertThat(sessions.single().id).isEqualTo(id)
    assertThat(sessions.single().sura).isEqualTo(pageBounds[0])
    assertThat(sessions.single().ayah).isEqualTo(pageBounds[1])
    assertThat(recentPages.single().timestamp).isEqualTo(timestampProvider.now())
  }

  @Test
  fun `recent pages are newest first and limited to three`() = runTest {
    dao.saveRecentPage(null, 1, 1)
    dao.saveRecentPage(null, 2, 2)
    dao.saveRecentPage(null, 3, 3)
    dao.saveRecentPage(null, 4, 4)
    dao.saveRecentPage(null, 5, 5)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(5, 4, 3).inOrder()
  }

  @Test
  fun `revisiting an existing page makes it newest`() = runTest {
    val original = checkNotNull(dao.saveRecentPage(null, 1, 1))
    dao.saveRecentPage(null, 2, 2)
    dao.saveRecentPage(null, 3, 3)

    timestampProvider.timestampSeconds++
    val id = dao.saveRecentPage(null, 1, 1)

    val recentPages = dao.recentPages()

    assertThat(id).isEqualTo(original)
    assertThat(repository.getReadingSessions().first { it.sura == 1 && it.ayah == 1 }.id)
      .isEqualTo(original)
    assertThat(recentPages.map { it.page }).containsExactly(1, 3, 2).inOrder()
  }

  @Test
  fun `sessions on the same page are deduplicated`() = runTest {
    repository.addReadingSession(1, 1)
    repository.addReadingSession(1, 2)

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(1)
  }

  @Test
  fun `ten synced visits survive a new visit`() = runTest {
    val originalSessions = (1..10).map { page -> seedSession(page, timestamp = page.toLong()) }

    dao.saveRecentPage(null, 11, 11)

    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions).hasSize(11)
    originalSessions.forEach { original ->
      val stored = checkNotNull(sessions[original.id])
      assertThat(stored.sura).isEqualTo(original.sura)
      assertThat(stored.ayah).isEqualTo(original.ayah)
    }
    assertThat(dao.recentPages().map { it.page }).containsExactly(11, 10, 9).inOrder()
  }

  @Test
  fun `a continuous read moves its own visit across an unrelated visit`() = runTest {
    val id = checkNotNull(dao.saveRecentPage(null, 50, 50))
    val unrelated = seedSession(51)

    val savedId = dao.saveRecentPage(id, 50, 52)

    assertThat(savedId).isEqualTo(id)
    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions.keys).containsExactly(id, unrelated.id)
    val moved = sessions.getValue(id)
    val destination = quranInfo.getPageBounds(52)
    assertThat(moved.sura).isEqualTo(destination[0])
    assertThat(moved.ayah).isEqualTo(destination[1])
    assertThat(sessions[unrelated.id]).isEqualTo(unrelated)
    assertThat(dao.recentPages().map { it.page }).containsExactly(52, 51).inOrder()
  }

  @Test
  fun `starting a read continues the first verse visit on the start page`() = runTest {
    val bounds = quranInfo.getPageBounds(50)
    val firstVerse = seedSession(50)
    val laterVerse = repository.addReadingSession(bounds[0], bounds[1] + 1, Instant.fromEpochSeconds(2).toPlatform())

    val id = dao.saveRecentPage(null, 50, 52)

    assertThat(id).isEqualTo(firstVerse.id)
    val sessions = repository.getReadingSessions().associateBy { it.id }
    val moved = sessions.getValue(firstVerse.id)
    val destination = quranInfo.getPageBounds(52)
    assertThat(moved.sura).isEqualTo(destination[0])
    assertThat(moved.ayah).isEqualTo(destination[1])
    assertThat(sessions[laterVerse.id]).isEqualTo(laterVerse)
  }

  @Test
  fun `saving on the same page preserves a newer visit at a later verse`() = runTest {
    val firstVerse = seedSession(1)
    val laterVerse = repository.addReadingSession(1, 2, Instant.fromEpochSeconds(2).toPlatform())

    val id = dao.saveRecentPage(null, 1, 1)

    assertThat(id).isEqualTo(firstVerse.id)
    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions.keys).containsExactly(firstVerse.id, laterVerse.id)
    val saved = sessions.getValue(firstVerse.id)
    assertThat(saved.sura).isEqualTo(1)
    assertThat(saved.ayah).isEqualTo(1)
    assertThat(sessions[laterVerse.id]).isEqualTo(laterVerse)
  }

  @Test
  fun `supplied id wins over the start page visit`() = runTest {
    val start = seedSession(50)
    val continuing = seedSession(51)

    val id = dao.saveRecentPage(continuing.id, 50, 52)

    assertThat(id).isEqualTo(continuing.id)
    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions[start.id]).isEqualTo(start)
    val moved = sessions.getValue(continuing.id)
    val destination = quranInfo.getPageBounds(52)
    assertThat(moved.sura).isEqualTo(destination[0])
    assertThat(moved.ayah).isEqualTo(destination[1])
  }

  @Test
  fun `starting a read without a first verse visit leaves a later verse alone`() = runTest {
    val laterVerse = repository.addReadingSession(1, 2, Instant.fromEpochSeconds(1).toPlatform())

    val id = dao.saveRecentPage(null, 1, 2)

    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions.keys).containsExactly(id, laterVerse.id)
    assertThat(sessions[laterVerse.id]).isEqualTo(laterVerse)
  }

  @Test
  fun `saving a new visit keeps a different verse on the destination page`() = runTest {
    val unrelated = repository.addReadingSession(1, 2, Instant.fromEpochSeconds(1).toPlatform())

    val id = dao.saveRecentPage(null, 2, 1)

    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions.keys).containsExactly(id, unrelated.id)
    assertThat(sessions[unrelated.id]).isEqualTo(unrelated)
    val saved = sessions.getValue(checkNotNull(id))
    assertThat(saved.sura).isEqualTo(1)
    assertThat(saved.ayah).isEqualTo(1)
    assertThat(dao.recentPages().map { it.page }).containsExactly(1)
  }

  @Test
  fun `first save at an occupied verse preserves the start visit`() = runTest {
    val start = seedSession(50)
    val destination = seedSession(52)

    val id = dao.saveRecentPage(null, 50, 52)

    assertThat(id).isEqualTo(destination.id)
    val sessions = repository.getReadingSessions().associateBy { it.id }
    assertThat(sessions.keys).containsExactly(start.id, destination.id)
    assertThat(sessions[start.id]).isEqualTo(start)
    assertThat(sessions.getValue(destination.id).lastUpdated).isEqualTo(timestampProvider.now())
  }

  @Test
  fun `saving onto an occupied verse returns the kept session id`() = runTest {
    val start = seedSession(50)
    val destination = seedSession(52)

    val id = dao.saveRecentPage(start.id, 50, 52)

    assertThat(id).isEqualTo(destination.id)
    assertThat(repository.getReadingSessions().map { it.id }).containsExactly(destination.id)
  }

  @Test
  fun `invalid destination leaves the session unchanged`() = runTest {
    val original = seedSession(50)

    assertThat(dao.saveRecentPage(original.id, 50, 0)).isEqualTo(original.id)
    assertThat(dao.saveRecentPage(null, 50, 0)).isNull()
    assertThat(repository.getReadingSessions()).containsExactly(original)
  }

  @Test
  fun `explicit page removal deletes all sessions on that page`() = runTest {
    repository.addReadingSession(1, 1)
    repository.addReadingSession(1, 2)
    val unrelated = seedSession(50)

    dao.removeRecentsForPage(1)

    assertThat(repository.getReadingSessions()).containsExactly(unrelated)
  }

  @Test
  fun `replace recent pages preserves provided newest first order`() = runTest {
    dao.replaceRecentPages(
      listOf(
        RecentPage(10, Instant.fromEpochSeconds(1)),
        RecentPage(20, Instant.fromEpochSeconds(1)),
        RecentPage(30, Instant.fromEpochSeconds(1)),
        RecentPage(40, Instant.fromEpochSeconds(1))
      )
    )

    val recentPages = dao.recentPages()

    assertThat(recentPages.map { it.page }).containsExactly(10, 20, 30).inOrder()
    assertThat(repository.getReadingSessions()).hasSize(4)
  }

  @Test
  fun `replace recent pages notifies once for multi step write`() = runTest {
    dao.saveRecentPage(null, 50, 50)
    dao.saveRecentPage(null, 60, 60)

    dao.replaceRecentPages(
      listOf(
        RecentPage(10, Instant.fromEpochSeconds(1)),
        RecentPage(20, Instant.fromEpochSeconds(1)),
        RecentPage(30, Instant.fromEpochSeconds(1))
      )
    )

  }

  @Test
  fun `removing no recent pages does not notify`() = runTest {
    dao.removeRecentPages()

  }

  @Test
  fun `invalid reading sessions are ignored`() = runTest {
    repository.addReadingSession(99, 999)

    assertThat(dao.recentPages()).isEmpty()
  }

  @Test
  fun `recent pages flow remaps reading sessions when page type changes`() = runTest {
    dao.saveRecentPage(null, 48, 48)

    dao.recentPagesFlow().test {
      assertThat(awaitItem().map { it.page }).containsExactly(48)

      quranInfo = QuranInfo(WarshDataSource())
      settings.setPageType("warsh")

      assertThat(awaitItem().map { it.page }).containsExactly(49)
      cancelAndIgnoreRemainingEvents()
    }
  }

  private suspend fun seedSession(page: Int, timestamp: Long = 1): ReadingSession {
    val bounds = quranInfo.getPageBounds(page)
    return repository.addReadingSession(bounds[0], bounds[1], Instant.fromEpochSeconds(timestamp).toPlatform())
  }
}
