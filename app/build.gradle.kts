import com.android.build.api.variant.HasUnitTest
import com.android.build.api.variant.ResValue
import net.ltgt.gradle.errorprone.ErrorProneOptions
import java.util.Locale
import java.util.Properties

plugins {
  id("quran.android.application")
  alias(libs.plugins.kotlin.parcelize)
  alias(libs.plugins.ksp)
  alias(libs.plugins.errorprone)
  alias(libs.plugins.metro)
  alias(libs.plugins.kover)
  alias(libs.plugins.sqldelight)
}

// whether or not to use Firebase - Firebase is enabled by default, and is only disabled for
// providing apks for open source distribution stores.
val useFirebase = !project.hasProperty("disableFirebase")
val oauthProperties = Properties().apply {
  // Optional local sync config. Android OAuth uses PKCE, so client secrets are intentionally unsupported.
  val oauthPropertiesFile = isolated.rootProject.projectDirectory.file("oauth.properties").asFile
  if (oauthPropertiesFile.exists()) {
    oauthPropertiesFile.inputStream().use(::load)
  }
}

// only want to apply the Firebase plugin if we're building a release build. moving this to the
// release build type won't work, since debug builds would also implicitly get the plugin.
if (getGradle().startParameter.taskRequests.toString().contains("Release") && useFirebase) {
  apply(plugin = "com.google.gms.google-services")
  apply(plugin = "com.google.firebase.crashlytics")
}

android {
  namespace = "com.quran.labs.androidquran"

  defaultConfig {
    versionCode = 3650
    versionName = "3.6.5"
    testInstrumentationRunner = "com.quran.labs.androidquran.core.QuranTestRunner"
  }

  buildFeatures.resValues = true

  androidResources {
    // Indonesian is still in instead of id due to https://issuetracker.google.com/issues/36911507
    @Suppress("UnstableApiUsage")
    localeFilters += listOf(
      "ar", "az", "bg", "bn", "bs", "cs", "da", "de", "el", "es", "et", "fa",
      "fi", "fr", "hi", "hr", "hu", "in", "it", "ja", "kk", "ko", "ku", "lt",
      "lv", "ms", "nl", "pl", "ps", "pt", "ro", "ru", "sk", "sl", "sq", "sr",
      "sv", "th", "tr", "ug", "uk", "ur", "uz", "vi", "zh"
    )
  }

  dependenciesInfo {
    // only keep dependency info block for builds with Firebase
    includeInApk = useFirebase
    includeInBundle = useFirebase
  }

  buildFeatures.buildConfig = true

  signingConfigs {
    create("release") {
      storeFile = file((project.property("STORE_FILE") as String))
      storePassword = project.property("STORE_PASSWORD") as String
      keyAlias = project.property("KEY_ALIAS") as String
      keyPassword = project.property("KEY_PASSWORD") as String
    }
  }

  flavorDimensions += listOf("pageType")
  productFlavors {
    create("madani") {
      applicationId = "com.quran.labs.androidquran"
    }
    create("qaloon") {
      applicationId = "com.quran.labs.androidquran.qaloon"
      versionCode = 2210
      versionName = "2.2.1"
    }
    create("warsh") {
      applicationId = "com.quran.labs.androidquran.warsh"
      versionCode = 2210
      versionName = "2.2.1"
    }
  }

  buildTypes {
    create("beta") {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg")
      signingConfig = signingConfigs.getByName("release")
      versionNameSuffix = "-beta"
      matchingFallbacks += listOf("debug", "release")
    }

    getByName("debug") {
      applicationIdSuffix = ".debug"
      versionNameSuffix = "-debug"
      matchingFallbacks += "release"
    }

    getByName("release") {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard.cfg")
      signingConfig = signingConfigs.getByName("release")
    }
  }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      all {
        it.maxHeapSize = "1g"
        it.testLogging {
          events("passed", "skipped", "failed", "standardOut", "standardError")
          showStandardStreams = true
        }
      }
    }
  }

  packaging {
    resources {
      excludes += setOf("META-INF/*.kotlin_module", "META-INF/DEPENDENCIES", "META-INF/INDEX.LIST")
    }
  }
}

androidComponents {
  onVariants { variant ->
    val applicationId = variant.applicationId.get()
    val unitTestManifestPlaceholders = (variant as? HasUnitTest)?.unitTest?.manifestPlaceholders
    val oauthRedirectScheme = syncProperty(
      name = "QURAN_OAUTH_REDIRECT_SCHEME",
      applicationId = applicationId,
      variantName = variant.name,
      flavorName = variant.flavorName
    ).ifBlank { applicationId }
    val oauthRedirectHost = "callback"

    variant.resValues.put(variant.makeResValueKey("string", "authority"),
      ResValue("$applicationId.data.QuranDataProvider")
    )
    variant.resValues.put(variant.makeResValueKey("string", "file_authority"),
      ResValue("$applicationId.fileprovider")
    )
    variant.resValues.put(variant.makeResValueKey("string", "quran_sync_oauth_redirect_scheme"),
      ResValue(oauthRedirectScheme)
    )
    variant.resValues.put(variant.makeResValueKey("string", "quran_sync_oauth_client_id"),
      ResValue(syncProperty("QURAN_OAUTH_CLIENT_ID", applicationId, variant.name, variant.flavorName))
    )
    variant.resValues.put(variant.makeResValueKey("string", "quran_sync_oauth_issuer_url"),
      ResValue(syncProperty("QURAN_OAUTH_ISSUER_URL", applicationId, variant.name, variant.flavorName))
    )
    variant.resValues.put(variant.makeResValueKey("string", "quran_sync_environment"),
      ResValue(syncProperty("QURAN_SYNC_ENVIRONMENT", applicationId, variant.name, variant.flavorName))
    )
    // Keep these placeholders aligned with QuranSyncConfig.redirectUri.
    mapOf(
      "oidcRedirectScheme" to oauthRedirectScheme,
      "oidcRedirectHost" to oauthRedirectHost,
      "oidcPostLogoutRedirectScheme" to oauthRedirectScheme,
      "oidcPostLogoutRedirectHost" to oauthRedirectHost
    ).forEach { (name, value) ->
      variant.manifestPlaceholders.put(name, value)
      unitTestManifestPlaceholders?.put(name, value)
    }

    if (applicationId.endsWith("debug")) {
      val name = variant.flavorName ?: variant.name
      variant.manifestPlaceholders.put("app_debug_label",
        "Quran ${name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }}")
      unitTestManifestPlaceholders?.put(
        "app_debug_label",
        "Quran ${name.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }}"
      )
    }
  }
}

fun syncProperty(
  name: String,
  applicationId: String,
  variantName: String,
  flavorName: String?
): String {
  val suffixes = buildList {
    add(applicationId.toPropertySuffix())
    add(variantName.toPropertySuffix())
    flavorName?.let { add(it.toPropertySuffix()) }
  }

  return suffixes
    .asSequence()
    .mapNotNull { suffix -> oauthProperties.getProperty("${name}_$suffix")?.trim() }
    .firstOrNull()
    ?: oauthProperties.getProperty(name)?.trim()
    ?: ""
}

fun String.toPropertySuffix(): String {
  return replace(Regex("[^A-Za-z0-9]"), "_").uppercase(Locale.US)
}

// required so that Errorprone doesn't look at generated files
afterEvaluate {
  tasks.withType<JavaCompile>().configureEach {
    (options as ExtensionAware).extensions.configure<ErrorProneOptions> {
      excludedPaths.set(".*/build/generated/.*")
      disableWarningsInGeneratedCode = true
    }
  }
}

val extrasScript = File(rootDir, "extras/extras.gradle")
if (extrasScript.exists()) {
  apply(from = extrasScript)
} else {
  dependencies.add("madaniImplementation", project(":feature:recitation"))
}

dependencies {
  add("madaniImplementation", project(":pages:madani"))
  add("qaloonImplementation", project(":pages:qaloon"))
  add("warshImplementation", project(":pages:warsh"))

  add("qaloonImplementation", project(":feature:recitation"))
  add("warshImplementation", project(":feature:recitation"))

  implementation(project(":common:analytics"))
  implementation(project(":common:audio"))
  implementation(project(":common:bookmark"))
  implementation(project(":common:data"))
  implementation(project(":common:di"))
  implementation(project(":common:download"))
  implementation(project(":common:networking"))
  implementation(project(":common:pages"))
  implementation(project(":common:preference"))
  implementation(project(":common:reading"))
  implementation(project(":common:recitation"))
  implementation(project(":common:search"))
  implementation(project(":common:translation"))
  implementation(project(":common:upgrade"))
  implementation(project(":common:ui:core"))

  implementation(project(":feature:audio"))
  implementation(project(":feature:audiobar"))
  implementation(project(":feature:ayahbookmark"))
  implementation(project(":feature:ayahmenu"))
  implementation(project(":feature:mutashabihat"))
  implementation(project(":feature:notes"))
  implementation(project(":feature:pagetheme"))
  implementation(project(":feature:downloadmanager"))
  implementation(project(":feature:qarilist"))
  implementation(project(":feature:share"))
  implementation(project(":feature:sync"))
  implementation(project(":feature:translation"))

  // android auto support
  implementation(project(":feature:autoquran"))

  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.coroutines.android)

  implementation(libs.retrofit)
  implementation(libs.converter.moshi)

  implementation(libs.androidx.appcompat)
  implementation(libs.androidx.media)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.session)
  implementation(libs.androidx.localbroadcastmanager)
  implementation(libs.androidx.preference.ktx)
  implementation(libs.androidx.recyclerview)
  implementation(libs.material)
  implementation(libs.androidx.swiperefreshlayout)
  implementation(libs.androidx.window)

  // compose
  implementation(libs.compose.foundation)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.compose.material3)
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.tooling.preview)
  implementation(libs.compose.ui.tooling)

  // okio
  implementation(libs.okio)

  // rx
  implementation(libs.rxjava)
  implementation(libs.rxandroid)

  // analytics
  debugImplementation(project(":feature:analytics-noop"))
  add("betaImplementation", project(":feature:analytics-noop"))
  if (useFirebase) {
    releaseImplementation(project(":feature:firebase-analytics"))
  } else {
    releaseImplementation(project(":feature:analytics-noop"))
  }

  // workmanager
  implementation(libs.androidx.work.runtime.ktx)

  implementation(libs.okhttp)

  implementation(libs.moshi)
  ksp(libs.moshi.codegen)

  implementation(libs.insetter)
  implementation(libs.timber)
  debugImplementation(libs.leakcanary.android)

  testImplementation(project(":common:test-utils"))
  testImplementation(project(":pages:data:madani"))
  testImplementation(libs.junit)
  testImplementation(libs.truth)
  testImplementation(libs.okhttp.mockserver)
  testImplementation(libs.junit.ktx)
  testImplementation(libs.robolectric)
  testImplementation(libs.espresso.core)
  testImplementation(libs.espresso.intents)
  testImplementation(libs.turbine)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.kotlinx.collections.immutable)
  testImplementation(libs.sqldelight.sqlite.driver)
  testImplementation(libs.sqldelight.primitive.adapters)
  testImplementation(libs.quran.mobile.core)
  testImplementation(libs.quran.mobile.core.syncengine)
  testImplementation(libs.compose.ui.test.junit4)

  errorprone(libs.errorprone.core)

  // Number Picker
  implementation(libs.number.picker)

}

// Kover coverage configuration
kover {
  reports {
    filters {
      excludes {
        // Exclude generated code (patterns target DI-generated classes only)
        classes(
          "*_Factory",
          "*_Factory\$*",
          "*_MembersInjector",
          "*_Module",
          "*_Module\$*",
          "*Module_*",
          "*Binding*",
          "*_Impl",
          "*_Impl\$*",
          "*.BuildConfig",
          "*.databinding.*",
          "*.R",
          "*.R\$*",
          "*Hilt*",
          "*_HiltModules*",
          "*_ComponentTreeDeps*",
          "*_Provide*Factory*"
        )
        packages(
          "*.di.*",
          "*.generated.*",
          "dagger.hilt.*",
          "hilt_aggregated_deps.*"
        )
        annotatedBy(
          "dagger.*",
          "javax.inject.*",
          "androidx.compose.ui.tooling.preview.Preview"
        )
      }
    }
  }
}
