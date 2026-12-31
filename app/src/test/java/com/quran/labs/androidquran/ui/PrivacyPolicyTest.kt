package com.quran.labs.androidquran.ui

import android.content.Intent
import androidx.preference.Preference
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.QuranPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.fragment.QuranSettingsFragment
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class PrivacyPolicyTest {
  @Test fun `settings opens the shared privacy policy without a signed-in account`() {
    Robolectric.buildActivity(QuranPreferenceActivity::class.java).use { controller ->
      val activity = controller.setup().get()
      val settings = activity.supportFragmentManager.findFragmentById(R.id.content) as QuranSettingsFragment
      val policy = checkNotNull(settings.findPreference<Preference>("key_privacy_policy"))
      assertThat(policy.isVisible).isTrue()
      policy.performClick()
      val intent = shadowOf(activity).nextStartedActivity
      assertThat(intent.action).isEqualTo(Intent.ACTION_VIEW)
      assertThat(intent.dataString).isEqualTo("https://quran.com/privacy")
    }
  }
}
