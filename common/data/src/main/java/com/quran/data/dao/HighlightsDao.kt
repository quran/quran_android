package com.quran.data.dao

import com.quran.data.model.SuraAyah
import com.quran.data.model.highlight.Highlight
import com.quran.data.model.highlight.HighlightColor
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

interface HighlightsDao {
  suspend fun highlights(): List<Highlight> = highlightsFlow().first()
  fun highlightsFlow(): Flow<List<Highlight>>
  fun highlightsFlow(currentAyah: SuraAyah): Flow<Highlight?>
  suspend fun setHighlight(ayah: SuraAyah, color: HighlightColor)
  suspend fun clearHighlight(ayah: SuraAyah)
}
