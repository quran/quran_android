package com.quran.labs.androidquran.data

import com.quran.data.page.provider.MadaniConstants
import com.quran.labs.androidquran.database.DatabaseHandler
import com.quran.labs.androidquran.ui.util.TypefaceManager

object QuranFileConstants {
  // server urls
  const val FONT_TYPE = TypefaceManager.TYPE_UTHMANI_HAFS

  // arabic database
  const val ARABIC_DATABASE = MadaniConstants.ARABIC_DATABASE
  const val ARABIC_SHARE_TABLE = DatabaseHandler.SHARE_TEXT_TABLE

  // SDK_INT is always >= 21
  const val ARABIC_SHARE_TEXT_HAS_BASMALLAH = true
  const val FETCH_QUARTER_NAMES_FROM_DATABASE = false
  const val QUARTER_NAMES_ARE_UTHMANI = true

  var ICON_RESOURCE_ID = com.quran.labs.androidquran.R.drawable.icon
}
