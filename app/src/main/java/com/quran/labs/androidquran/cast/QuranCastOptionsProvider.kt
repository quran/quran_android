package com.quran.labs.androidquran.cast

import android.content.Context
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.LaunchOptions
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionProvider

/**
 * Cast setup. The Cast SDK creates this class by name (see the manifest entry),
 * and it tells the SDK which receiver app to use on the Cast device.
 */
class QuranCastOptionsProvider : OptionsProvider {
  override fun getCastOptions(context: Context): CastOptions =
    CastOptions.Builder()
      .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
      // restart the receiver when we connect, so Quran takes the speaker from another app
      .setLaunchOptions(LaunchOptions.Builder().setRelaunchIfRunning(true).build())
      .build()

  override fun getAdditionalSessionProviders(context: Context): List<SessionProvider>? = null
}
