package com.quran.labs.androidquran

import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.PagerActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranForwarderActivityTest {

  @Test
  fun `app link keeps the launcher identity and opens the ayah after setup`() {
    val launched = forward("https://mobile.quran.app/2/255")!!
    // Kufi 2:255 spans two ayahs in these readings. The link opens the first one.
    val firstAyah = when (BuildConfig.FLAVOR) {
      "warsh", "qaloon" -> 253
      else -> 255
    }

    assertOpensAyah(launched, page = 42, sura = 2, ayah = firstAyah)
    val reader = finishSetup(launched)
    assertThat(reader.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, -1)).isEqualTo(2)
    assertThat(reader.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, -1)).isEqualTo(firstAyah)
  }

  @Test
  fun `existing open page action still opens a page without a deep link`() {
    val launched = QuranDataActivity.openPageIntent(RuntimeEnvironment.getApplication(), page = 42)

    assertThat(launched.action).isEqualTo(QuranDataActivity.ACTION_OPEN_PAGE)
    assertThat(finishSetup(launched).getIntExtra("page", -1)).isEqualTo(42)
  }

  @Test
  fun `opening a page leaves a screen above the reader open`() {
    val reader = finishSetup(forward("https://mobile.quran.app/2/255")!!)

    assertThat(reader.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isEqualTo(0)
    assertThat(reader.flags and Intent.FLAG_ACTIVITY_REORDER_TO_FRONT).isNotEqualTo(0)
  }

  @Test
  fun `plain launcher start can still retry bookmark migration`() {
    Robolectric.buildActivity(QuranDataActivity::class.java, launcherIntent()).use { controller ->
      assertThat(controller.create().get().isLauncherStart).isTrue()
    }
  }

  @Test
  fun `app link ignores a trailing slash and query`() {
    assertOpensAyah(forward("https://mobile.quran.app/114/6/?utm_source=x")!!, 604, 114, 6)
  }

  @Test
  fun `app link that is not an ayah opens the app like its launcher icon`() {
    listOf("/", "/2", "/1/8", "/115/1", "/2/0", "/2/255/1", "/2/a").forEach { path ->
      val launched = forward("https://mobile.quran.app$path")!!

      assertThat(launched.action).isEqualTo(Intent.ACTION_MAIN)
      assertThat(launched.categories).contains(Intent.CATEGORY_LAUNCHER)
      assertThat(launched.hasExtra("page")).isFalse()
      assertThat(launched.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isEqualTo(0)
    }
  }

  @Test
  fun `quran scheme still opens the ayah`() {
    assertOpensAyah(forward("quran://2/255")!!, 42, 2, 255)
    assertOpensAyah(forward("quran://18")!!, 293, 18, 1)
  }

  @Test
  fun `quran scheme keeps the ayah when the link carries a query`() {
    assertOpensAyah(forward("quran://2/255?play=true")!!, 42, 2, 255)
    assertOpensAyah(forward("quran://2/255/?play=true")!!, 42, 2, 255)
    assertOpensAyah(forward("quran://quran.com/2/255?play=true")!!, 42, 2, 255)
  }

  @Test
  fun `quran scheme keeps the ayah when the link carries a fragment`() {
    assertOpensAyah(forward("quran://2/255#section")!!, 42, 2, 255)
  }

  @Test
  fun `quran scheme with no numbers opens nothing`() {
    assertThat(forward("quran://invalid/path")).isNull()
  }

  @Test
  fun `quran scheme without a sura opens nothing`() {
    assertThat(forward("quran://sura")).isNull()
  }

  private fun launcherIntent() = Intent.makeMainActivity(
    ComponentName(RuntimeEnvironment.getApplication(), QuranDataActivity::class.java)
  )

  private fun assertOpensAyah(intent: Intent, page: Int, sura: Int, ayah: Int) {
    assertThat(intent.filterEquals(launcherIntent())).isTrue()
    assertThat(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isNotEqualTo(0)
    assertThat(intent.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isNotEqualTo(0)
    assertThat(intent.getIntExtra("page", -1)).isEqualTo(page)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, -1)).isEqualTo(sura)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, -1)).isEqualTo(ayah)
  }

  private fun finishSetup(intent: Intent): Intent =
    Robolectric.buildActivity(QuranDataActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      assertThat(activity.isLauncherStart).isFalse()
      activity.handleDownloadSuccess()
      val reader = shadowOf(activity).nextStartedActivity
      assertThat(reader.component?.className).isEqualTo(PagerActivity::class.java.name)
      reader
    }

  private fun forward(url: String): Intent? =
    Robolectric.buildActivity(
      QuranForwarderActivity::class.java,
      Intent(Intent.ACTION_VIEW, Uri.parse(url))
    ).use { controller ->
      val activity = controller.create().get()
      assertThat(activity.isFinishing).isTrue()
      shadowOf(activity).nextStartedActivity
    }
}
