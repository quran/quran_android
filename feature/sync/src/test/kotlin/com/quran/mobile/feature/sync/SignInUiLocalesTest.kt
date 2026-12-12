package com.quran.mobile.feature.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SignInUiLocalesTest {
  @Test fun `app languages come first and overlapping phone languages appear only once`() {
    assertEquals(
      listOf("ar-EG", "fr-CA", "en-US", "fr-FR"),
      signInUiLocales(appLanguageTags = "ar-EG,fr-CA", systemLanguageTags = "en-US,fr-CA,fr-FR")
    )
  }

  @Test fun `without an app override the phone order is used`() {
    assertEquals(listOf("en-US", "fr-CA"), signInUiLocales("", "en-US,fr-CA"))
  }

  @Test fun `empty locale lists add no language tags`() {
    assertEquals(listOf("ar-EG"), signInUiLocales("ar-EG", ""))
    assertEquals(emptyList<String>(), signInUiLocales("", ""))
  }
}
