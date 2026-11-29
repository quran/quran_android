plugins {
  id("quran.android.library.compose")
}

android.namespace = "com.quran.mobile.feature.translation"

dependencies {
  api(project(":common:translation"))
  api(libs.kotlinx.coroutines.core)
  implementation(libs.molecule)

  testImplementation(project(":common:test-utils"))
}
