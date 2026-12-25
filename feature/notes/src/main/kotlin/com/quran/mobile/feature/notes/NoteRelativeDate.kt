package com.quran.mobile.feature.notes

import android.text.format.DateUtils
import kotlin.time.Instant

internal fun noteRelativeDate(at: Instant): String {
  val timeInMillis = at.toEpochMilliseconds()
  return DateUtils.getRelativeTimeSpanString(
    timeInMillis,
    maxOf(System.currentTimeMillis(), timeInMillis + DateUtils.MINUTE_IN_MILLIS),
    DateUtils.MINUTE_IN_MILLIS
  ).toString()
}
