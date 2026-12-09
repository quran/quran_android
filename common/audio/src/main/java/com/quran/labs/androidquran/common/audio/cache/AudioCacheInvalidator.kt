package com.quran.labs.androidquran.common.audio.cache

import com.quran.data.di.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

@SingleIn(AppScope::class)
@Inject
class AudioCacheInvalidator {
  private val pendingQaris = Channel<Int>(Channel.UNLIMITED)

  /** The cache manager is the sole consumer. Removals are queued even during its initial scan. */
  fun qarisToInvalidate(): Flow<Int> = pendingQaris.receiveAsFlow()

  fun invalidateCacheForQari(qariId: Int) {
    if (qariId >= 0) {
      pendingQaris.trySend(qariId)
    }
  }
}
