package com.quran.labs.androidquran

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/**
 * A plural without the quantity a language's rules pick for a count falls back to `other`,
 * and throws [Resources.NotFoundException] when `other` is missing too.
 */
@Config(application = Application::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class PluralsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  // Each module with plurals; the app's R holds only its own, as R classes aren't transitive.
  private val plurals = listOf(
    R.plurals::class.java,
    com.quran.mobile.common.ui.core.R.plurals::class.java,
    com.quran.mobile.feature.downloadmanager.R.plurals::class.java,
    com.quran.mobile.feature.mutashabihat.R.plurals::class.java,
    com.quran.mobile.feature.notes.R.plurals::class.java,
    com.quran.mobile.feature.sync.R.plurals::class.java
  ).flatMap { type -> type.fields.map { it.name to it.getInt(null) } }

  @Test
  fun `every module's plurals are checked`() {
    // Unit tests run in the module's folder, so the repository is its parent.
    val declared = File("..").canonicalFile.walkTopDown()
      .onEnter { it.name != "build" && !it.name.startsWith(".") }
      .filter { it.path.contains("/src/main/res/values/") && it.extension == "xml" }
      .flatMap { Regex("""<plurals\b[^>]*\bname="(\w+)"""").findAll(it.readText()).map { match -> match.groupValues[1] } }
      .toSet()

    assertThat(declared).isNotEmpty()
    assertThat(plurals.map { it.first }.toSet()).containsAtLeastElementsIn(declared)
  }

  @Test
  fun `every plural resolves for whole numbers in every language`() {
    val locales = context.assets.locales.filter { it.isNotEmpty() }

    assertThat(plurals).isNotEmpty()
    assertThat(locales).contains("ar")

    val failures = locales.flatMap { locale ->
      val resources = resourcesFor(locale)
      plurals.mapNotNull { (name, id) ->
        val failing = (0..200).firstOrNull { count ->
          try {
            resources.getQuantityText(id, count)
            false
          } catch (e: Resources.NotFoundException) {
            true
          }
        }
        failing?.let { "$locale/$name fails for $it" }
      }
    }

    assertThat(failures).isEmpty()
  }

  private fun resourcesFor(locale: String): Resources {
    val configuration = Configuration(context.resources.configuration)
    configuration.setLocale(Locale.forLanguageTag(locale))
    return context.createConfigurationContext(configuration).resources
  }
}
