package com.quran.mobile.bookmark.model

import com.quran.data.dao.HighlightsDao
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import com.quran.mobile.bookmark.mapper.fromPlatform
import com.quran.mobile.bookmark.mapper.toPlatform
import com.quran.mobile.bookmark.time.MobileSyncTimestampProvider
import com.quran.shared.persistence.repository.collectionbookmark.repository.CollectionBookmarksRepository
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.withContext

@SingleIn(AppScope::class)
@ContributesBinding(AppScope::class)
@Inject
class HighlightsDaoImpl(
  private val timestampProvider: MobileSyncTimestampProvider,
  private val collectionBookmarksRepository: CollectionBookmarksRepository,
  private val appCoroutineScope: AppCoroutineScope
) : HighlightsDao {

  private val highlightsDataState: StateFlow<List<Highlight>> by lazy(
    LazyThreadSafetyMode.SYNCHRONIZED
  ) {
    collectionBookmarksRepository.getHighlightsFlow()
      .map { it.map { highlight -> highlight.fromPlatform() } }
      .flowOn(Dispatchers.IO)
      .stateIn(appCoroutineScope, SharingStarted.Eagerly, emptyList())
  }

  override fun highlightsFlow(): Flow<List<Highlight>> {
    return highlightsDataState
  }

  override fun highlightsFlow(currentAyah: SuraAyah): Flow<Highlight?> {
    return highlightsDataState
      .map { highlights -> highlights.firstOrNull { it.suraAyah == currentAyah } }
      .distinctUntilChanged()
  }

  override suspend fun setHighlight(ayah: SuraAyah, color: HighlightColor) {
    withContext(Dispatchers.IO) {
      collectionBookmarksRepository.setHighlight(
        ayah.sura, ayah.ayah, color.toPlatform(),
        timestampProvider.now()
      )
    }
  }

  override suspend fun clearHighlight(ayah: SuraAyah) {
    withContext(Dispatchers.IO) {
      collectionBookmarksRepository.deleteHighlight(ayah.sura, ayah.ayah, timestampProvider.now())
    }
  }
}
