package com.quran.labs.androidquran.cast

import android.content.Context
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability

/**
 * Cast needs Google Play services. Builds or devices without it must skip Cast
 * entirely, so check this before touching any Cast API.
 */
object CastAvailability {
  fun isPlayServicesAvailable(context: Context): Boolean =
    GoogleApiAvailability.getInstance()
      .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
}
