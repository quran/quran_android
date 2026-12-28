package com.quran.labs.androidquran.common.ui.core

import android.content.Context
import android.text.format.DateUtils
import kotlin.time.Instant

/** "5 minutes ago", or "Thu, Dec 24, 14:05" when [isExact]. */
fun displayTime(context: Context, at: Instant, isExact: Boolean): String {
  val millis = at.toEpochMilliseconds()
  return if (isExact) {
    DateUtils.formatDateTime(
      context,
      millis,
      DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or
          DateUtils.FORMAT_ABBREV_ALL
    )
  } else {
    DateUtils.getRelativeTimeSpanString(
      millis,
      maxOf(System.currentTimeMillis(), millis + DateUtils.MINUTE_IN_MILLIS),
      DateUtils.MINUTE_IN_MILLIS
    ).toString()
  }
}
