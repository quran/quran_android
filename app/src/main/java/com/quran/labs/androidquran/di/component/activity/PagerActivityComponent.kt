package com.quran.labs.androidquran.di.component.activity

import com.quran.data.di.QuranReadingScope
import com.quran.data.di.QuranScope
import com.quran.labs.androidquran.di.component.fragment.QuranPageComponent
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.fragment.AyahMutashabihatFragment
import com.quran.labs.androidquran.ui.fragment.AyahPlaybackFragment
import com.quran.labs.androidquran.ui.fragment.AyahTranslationFragment
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.mobile.di.QuranReadingActivityComponent
import com.quran.mobile.feature.audiobar.AudioBarWrapper
import com.quran.mobile.feature.ayahbookmark.AyahBookmarkWrapper
import com.quran.mobile.feature.ayahbookmark.readingbookmark.ReadingBookmarkSheetWrapper
import com.quran.mobile.feature.qarilist.QariListWrapper
import dev.zacsweers.metro.GraphExtension
import dev.zacsweers.metro.Provides

@QuranScope
@GraphExtension(QuranReadingScope::class)
interface PagerActivityComponent : QuranReadingActivityComponent {
  // subcomponents
  fun quranPageComponentFactory(): QuranPageComponent.Factory

  fun inject(pagerActivity: PagerActivity)

  fun inject(ayahPlaybackFragment: AyahPlaybackFragment)
  fun inject(ayahTranslationFragment: AyahTranslationFragment)
  fun inject(ayahMutashabihatFragment: AyahMutashabihatFragment)

  fun inject(qariListWrapper: QariListWrapper)
  fun inject(audioBarWrapper: AudioBarWrapper)
  fun inject(ayahBookmarkWrapper: AyahBookmarkWrapper)
  fun inject(readingBookmarkSheetWrapper: ReadingBookmarkSheetWrapper)

  @GraphExtension.Factory
  interface Factory {
    fun generate(@Provides ayahSelectedListener: AyahSelectedListener): PagerActivityComponent
  }
}
