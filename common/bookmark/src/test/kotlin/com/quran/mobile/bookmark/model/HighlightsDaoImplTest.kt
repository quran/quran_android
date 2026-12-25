package com.quran.mobile.bookmark.model

import com.google.common.truth.Truth.assertThat
import com.quran.data.di.AppCoroutineScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.highlight.HighlightColor
import com.quran.mobile.bookmark.db.inMemoryMobileSyncDatabase
import com.quran.mobile.bookmark.time.FakeMobileSyncTimestampProvider
import com.quran.shared.persistence.repository.collectionbookmark.repository.CollectionBookmarksRepositoryImpl
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class HighlightsDaoImplTest {
  @Test
  fun `a fresh read sees a deletion before the shared flow catches up`() = runTest {
    val scope = AppCoroutineScope()
    val dao = HighlightsDaoImpl(
      FakeMobileSyncTimestampProvider(),
      CollectionBookmarksRepositoryImpl(inMemoryMobileSyncDatabase().synced),
      scope
    )
    val ayah = SuraAyah(2, 255)
    try {
      dao.setHighlight(ayah, HighlightColor.BLUE)
      dao.highlightsFlow().first { it.isNotEmpty() }
    } finally {
      // Freeze the replayed value to make the lag deterministic.
      scope.cancel()
    }
    dao.clearHighlight(ayah)
    assertThat(dao.highlightsFlow().first()).hasSize(1)
    assertThat(dao.highlights()).isEmpty()
  }
}
