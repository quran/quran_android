plugins {
  id("quran.android.library.compose")
  id("app.cash.sqldelight")
  alias(libs.plugins.metro)
}

sqldelight {
  databases {
    create("MutashabihatDatabase") {
      packageName.set("com.quran.mobile.feature.mutashabihat.data")
    }
  }
}

android.namespace = "com.quran.mobile.feature.mutashabihat"
android.testOptions.unitTests.isIncludeAndroidResources = true

dependencies {
  implementation(project(":common:data"))
  implementation(project(":common:di"))
  implementation(project(":common:pages"))
  implementation(project(":common:ui:core"))

  implementation(libs.compose.foundation)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.tooling.preview)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.sqldelight.android.driver)
  implementation(libs.timber)

  testImplementation(project(":common:test-utils"))
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation(libs.compose.ui.test.manifest)
  testImplementation(libs.sqldelight.sqlite.driver)
}
