plugins {
  id("quran.android.library.compose")
  alias(libs.plugins.metro)
}

android.namespace = "com.quran.mobile.feature.ayahmenu"
android.testOptions.unitTests.isIncludeAndroidResources = true

dependencies {
  implementation(project(":common:data"))
  implementation(project(":common:di"))
  implementation(project(":common:pages"))
  implementation(project(":common:reading"))
  implementation(project(":common:recitation"))
  implementation(project(":common:ui:core"))

  implementation(libs.androidx.core.ktx)

  // compose
  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui)

  // implementation but removed for release builds
  implementation(libs.compose.ui.tooling.preview)
  implementation(libs.compose.ui.tooling)

  // immutable collections
  implementation(libs.kotlinx.collections.immutable)

  // molecule
  implementation(libs.molecule)

  testImplementation(project(":common:test-utils"))
  testImplementation(libs.androidx.appcompat)
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation(libs.compose.ui.test.manifest)
}
