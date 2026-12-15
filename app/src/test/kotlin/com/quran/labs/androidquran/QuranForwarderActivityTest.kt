package com.quran.labs.androidquran

import android.content.Intent
import android.net.Uri
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.PagerActivity
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranForwarderActivityTest {

  @Test
  fun `app link opens the ayah in the app's task`() {
    val launched = forward("https://mobile.quran.foundation/2/255")!!

    assertOpensAyah(launched, page = 42, sura = 2, ayah = 255)
    assertThat(launched.flags and Intent.FLAG_ACTIVITY_NEW_TASK).isNotEqualTo(0)
    assertThat(launched.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isNotEqualTo(0)
  }

  @Test
  fun `app link ignores a trailing slash and query`() {
    assertOpensAyah(forward("https://mobile.quran.foundation/114/6/?utm_source=x")!!, 604, 114, 6)
  }

  @Test
  fun `app link that is not an ayah opens the app like its launcher icon`() {
    listOf("/", "/2", "/1/8", "/115/1", "/2/0", "/2/255/1", "/2/a").forEach { path ->
      val launched = forward("https://mobile.quran.foundation$path")!!

      assertThat(launched.action).isEqualTo(Intent.ACTION_MAIN)
      assertThat(launched.categories).contains(Intent.CATEGORY_LAUNCHER)
      assertThat(launched.flags and Intent.FLAG_ACTIVITY_CLEAR_TOP).isEqualTo(0)
    }
  }

  @Test
  fun `quran scheme still opens the ayah`() {
    assertOpensAyah(forward("quran://2/255")!!, 42, 2, 255)
    assertOpensAyah(forward("quran://18")!!, 293, 18, 1)
  }

  @Test
  fun `quran scheme without a sura opens nothing`() {
    assertThat(forward("quran://sura")).isNull()
  }

  private fun assertOpensAyah(intent: Intent, page: Int, sura: Int, ayah: Int) {
    assertThat(intent.component?.className).isEqualTo(QuranDataActivity::class.java.name)
    assertThat(intent.action).isEqualTo(QuranDataActivity.ACTION_OPEN_PAGE)
    assertThat(intent.getIntExtra("page", -1)).isEqualTo(page)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_SURA, -1)).isEqualTo(sura)
    assertThat(intent.getIntExtra(PagerActivity.EXTRA_HIGHLIGHT_AYAH, -1)).isEqualTo(ayah)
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
