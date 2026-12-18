plugins {
  id("quran.android.library.compose")
}

android.namespace = "com.quran.mobile.feature.notes"

dependencies {
  implementation(libs.compose.ui)
  implementation(libs.markdown)
  implementation(libs.richeditor.compose)
  implementation(libs.richeditor.compose.json)

  testImplementation(libs.junit)
  testImplementation(libs.truth)
}
