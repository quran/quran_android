package com.quran.labs.androidquran.common.audio.cache

import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test

class AudioCacheInvalidatorTest {
  @Test
  fun `removals are delivered after the cache manager starts listening`() = runTest {
    val invalidator = AudioCacheInvalidator()
    invalidator.invalidateCacheForQari(1)
    invalidator.invalidateCacheForQari(2)

    invalidator.qarisToInvalidate().test {
      assertThat(awaitItem()).isEqualTo(1)
      assertThat(awaitItem()).isEqualTo(2)
    }
  }
}
