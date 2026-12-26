pluginManagement {
  includeBuild("build-logic")
  repositories {
    google()
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    gradlePluginPortal()
    mavenCentral()
  }
}

dependencyResolutionManagement {
  repositories {
    // prototype only: a local build of mobile-core's unreleased 0.3.0
    maven(File(rootDir, "../maven")) {
      content { includeGroup("com.quran") }
    }
    maven("https://quran.github.io/mobile-core-artifacts/maven") {
      content { includeGroup("com.quran") }
    }
    google()
    maven("https://maven-central.storage-download.googleapis.com/maven2/")
    mavenCentral()
    maven("https://androidx.dev/storage/compose-compiler/repository/")
  }
}

include(":app")
include(":common:analytics")
include(":common:audio")
include(":common:bookmark")
include(":common:data")
include(":common:drawing")
include(":common:di")
include(":common:download")
include(":common:mapper")
include(":common:mapper:imlaei")
include(":common:networking")
include(":common:pages")
include(":common:reading")
include(":common:linebyline:data")
include(":common:linebyline:ui")
include(":common:recitation")
include(":common:preference")
include(":common:search")
include(":common:translation")
include(":common:upgrade")
include(":common:test-utils")
include(":common:ui:core")
include(":feature:analytics-noop")
include(":feature:firebase-analytics")
include(":feature:audio")
include(":feature:autoquran")
include(":feature:audiobar")
include(":feature:ayahbookmark")
include(":feature:ayahmenu")
include(":feature:downloadmanager")
include(":feature:linebyline")
include(":feature:notes")
include(":feature:pagetheme")
include(":feature:qarilist")
include(":feature:recitation")
include(":feature:share")
include(":feature:sync")
include(":feature:translation")
include(":pages:madani")
include(":pages:data:madani")
include(":pages:data:warsh")
include(":pages:common:madani")
include(":pages:common:warsh")
include(":autoquran")

if (File(rootDir, "extras/settings-extra.gradle").exists()) {
  apply(File(rootDir, "extras/settings-extra.gradle"))
}
