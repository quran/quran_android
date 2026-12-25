package com.quran.labs.androidquran.test.helpers

import androidx.core.content.FileProvider

/**
 * FileProvider caches its directories in a static map keyed by authority, while Robolectric gives
 * each test new ones. Call this before a test that shares files.
 */
fun clearFileProviderCache() {
  try {
    val cacheField = FileProvider::class.java.getDeclaredField("sCache")
    cacheField.isAccessible = true
    (cacheField.get(null) as? MutableMap<*, *>)?.clear()
  } catch (_: Exception) {
    // If the field is renamed in a future AndroidX version the tests will still run;
    // they may fail for a different reason, at which point this helper needs updating.
  }
}
