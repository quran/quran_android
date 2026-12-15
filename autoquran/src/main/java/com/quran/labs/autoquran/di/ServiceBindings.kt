package com.quran.labs.autoquran.di

import android.content.Context
import com.quran.data.source.PageProvider
import com.quran.data.source.QuranDataSource
import com.quran.labs.androidquran.common.audio.util.AudioDecoderCapabilities
import com.quran.labs.androidquran.common.audio.util.AudioExtensionDecider
import com.quran.labs.androidquran.common.audio.util.MediaCodecAudioDecoderCapabilities
import com.quran.labs.androidquran.common.audio.util.QuranAudioExtensionDecider
import com.quran.labs.androidquran.pages.common.madani.MadaniPageProvider
import com.quran.labs.feature.autoquran.common.DownloadedAudioProvider
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.Provides

@BindingContainer
class ServiceBindings(private val appContext: Context) {

  @ApplicationContext
  @Provides
  fun provideApplicationContext(): Context = appContext

  @Provides
  fun provideQuranPageProvider(): PageProvider = MadaniPageProvider()

  @Provides
  fun provideQuranDataSource(pageProvider: PageProvider): QuranDataSource {
    return pageProvider.getDataSource()
  }

  @Provides
  fun provideAudioExtensionDecider(quranAudioExtensionDecider: QuranAudioExtensionDecider): AudioExtensionDecider =
    quranAudioExtensionDecider

  @Provides
  fun provideAudioDecoderCapabilities(
    mediaCodecAudioDecoderCapabilities: MediaCodecAudioDecoderCapabilities
  ): AudioDecoderCapabilities = mediaCodecAudioDecoderCapabilities

  @Provides
  fun provideDownloadedAudioProvider(audioExtensionDecider: AudioExtensionDecider): DownloadedAudioProvider {
    // This Automotive APK has no download directory configured. The phone app supplies
    // its configured audio directory through its own binding.
    return DownloadedAudioProvider(audioDirectory = { null }, audioExtensionDecider)
  }
}
