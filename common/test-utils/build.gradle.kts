plugins {
  id("quran.android.library.android")
}

android.namespace = "com.quran.labs.test"

dependencies {
  // Access to real domain models for test factories
  api(project(":common:data"))

  // mobile-core's reading bookmark rules
  implementation(project(":common:bookmark")) { withoutSignIn() }
  implementation(libs.quran.mobile.core) { withoutSignIn() }

  // Coroutines test support
  api(libs.kotlinx.coroutines.core)
  api(libs.kotlinx.coroutines.test)

  // RxJava for RxSchedulerRule
  api(libs.rxjava)
  api(libs.rxandroid)

  // Testing frameworks - exposed as api so consumers get them transitively
  api(libs.junit)
  api(libs.truth)
  api(libs.turbine)

  // Android test support
  api(libs.robolectric)
}

/** Its manifest needs redirect placeholders in every module whose tests use this one. */
fun ModuleDependency.withoutSignIn() = exclude(group = "com.quran", module = "auth")
