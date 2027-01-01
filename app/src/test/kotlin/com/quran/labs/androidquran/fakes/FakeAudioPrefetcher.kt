package com.quran.labs.androidquran.fakes

import com.quran.labs.androidquran.service.util.AudioPrefetcher

class FakeAudioPrefetcher : AudioPrefetcher {
  val requests: MutableList<Pair<String, Long>> = mutableListOf()

  override suspend fun prefetch(url: String, positionMs: Long) {
    requests.add(url to positionMs)
  }
}
