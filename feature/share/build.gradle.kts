plugins {
  id("quran.android.library.android")
  alias(libs.plugins.metro)
}

android.namespace = "com.quran.mobile.feature.share"

dependencies {
  api(project(":common:data"))
  api(project(":common:translation"))
  implementation(project(":common:pages"))
  implementation(project(":common:toolbar"))
  implementation(libs.androidx.appcompat)

  testImplementation(libs.junit)
  testImplementation(libs.truth)
}
