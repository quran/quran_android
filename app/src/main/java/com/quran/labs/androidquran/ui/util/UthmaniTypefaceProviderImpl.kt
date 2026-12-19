package com.quran.labs.androidquran.ui.util

import android.content.Context
import com.quran.data.di.AppScope
import com.quran.mobile.di.qualifier.ApplicationContext
import com.quran.page.common.data.UthmaniTypefaceProvider
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject

@ContributesBinding(AppScope::class)
class UthmaniTypefaceProviderImpl @Inject constructor(
  @param:ApplicationContext private val context: Context
) : UthmaniTypefaceProvider {
  override fun typeface() = TypefaceManager.getUthmaniTypeface(context)
}
