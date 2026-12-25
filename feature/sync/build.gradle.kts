import com.android.build.api.variant.HasUnitTest

plugins {
  id("quran.android.library.compose")
  alias(libs.plugins.metro)
}

android {
  namespace = "com.quran.mobile.feature.sync"
  testOptions.unitTests.isReturnDefaultValues = true
  testOptions.unitTests.isIncludeAndroidResources = true
}

androidComponents {
  onVariants { variant ->
    (variant as? HasUnitTest)?.unitTest?.manifestPlaceholders?.putAll(
      mapOf(
        "oidcRedirectScheme" to "quran-sync-test",
        "oidcRedirectHost" to "callback",
        "oidcPostLogoutRedirectScheme" to "quran-sync-test",
        "oidcPostLogoutRedirectHost" to "callback"
      )
    )
  }
}

dependencies {
  implementation(project(":common:bookmark"))
  implementation(project(":common:data"))
  implementation(project(":common:di"))
  implementation(project(":common:ui:core"))

  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.browser)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.fragment.ktx)
  implementation(libs.androidx.lifecycle.process)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.preference.ktx)

  implementation(libs.compose.foundation)
  implementation(libs.compose.material)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.tooling.preview)
  implementation(libs.compose.ui.tooling)

  implementation(libs.coil.compose)
  implementation(libs.coil.network.okhttp)

  // molecule
  implementation(libs.molecule)

  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.collections.immutable)
  implementation(libs.quran.mobile.core)
  implementation(libs.quran.mobile.core.logging)
  implementation(libs.timber)

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.compose.ui.test.junit4)
  testImplementation(libs.compose.ui.test.manifest)
  testImplementation(libs.turbine)
  testImplementation(libs.kotlinx.coroutines.test)
}
