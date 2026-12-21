plugins {
  id("quran.android.library.compose")
}

android.namespace = "com.quran.mobile.feature.notes"

dependencies {
  implementation(libs.compose.ui)
  implementation(libs.richeditor.compose)

  testImplementation(libs.junit)
  testImplementation(libs.truth)
}
