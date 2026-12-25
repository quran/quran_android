plugins {
  id("quran.android.library.compose")
}

android.namespace = "com.quran.mobile.feature.translation"
android.testOptions.unitTests.isIncludeAndroidResources = true

dependencies {
  api(project(":common:translation"))
  api(libs.compose.ui)
  implementation(project(":common:ui:core"))
  api(libs.kotlinx.coroutines.core)
  implementation(libs.molecule)
  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui.tooling.preview)

  testImplementation(project(":common:test-utils"))
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation(libs.compose.ui.test.manifest)
}
