package com.quran.labs.androidquran.ui.whatsnew

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.labs.androidquran.util.QuranSettings
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class AnnouncementActivityTest {
  private val context = getApplicationContext<Context>()
  private lateinit var settings: QuranSettings

  @Before
  fun setUp() {
    QuranSettings.setInstance(null)
    settings = QuranSettings.getInstance(context)
  }

  @After
  fun tearDown() {
    QuranSettings.setInstance(null)
  }

  private suspend fun next(isSignedIn: Boolean?) =
    AnnouncementActivity.next(settings, showsIconReveal = true, isSignedIn = { isSignedIn })

  @Test
  fun backAfterRecreationAcknowledgesAndPreservesTheDestination() {
    val destination = Intent(context, QuranActivity::class.java)
      .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
      .putExtra(QuranActivity.EXTRA_SHOW_TRANSLATION_UPGRADE, true)
    val intent = AnnouncementActivity.createIntent(context, destination, Announcement.IconReveal)

    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      controller.setup().recreate()
      val activity = controller.get()
      assertThat(settings.shouldShowAnnouncement(Announcement.IconReveal.id)).isTrue()
      assertThat(shadowOf(activity).nextStartedActivity).isNull()

      activity.onBackPressedDispatcher.onBackPressed()

      val launched = shadowOf(activity).nextStartedActivity
      assertThat(launched.component).isEqualTo(destination.component)
      assertThat(launched.flags).isEqualTo(destination.flags)
      assertThat(launched.getBooleanExtra(QuranActivity.EXTRA_SHOW_TRANSLATION_UPGRADE, false)).isTrue()
      assertThat(settings.shouldShowAnnouncement(Announcement.IconReveal.id)).isFalse()
      assertThat(activity.isFinishing).isTrue()
    }

    // A stale launch/restored activity must forward immediately once acknowledged.
    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      val activity = controller.create().get()
      assertThat(shadowOf(activity).nextStartedActivity.component).isEqualTo(destination.component)
      assertThat(activity.isFinishing).isTrue()
    }
  }

  @Test
  fun backOnTheWelcomeDismissesItForGood() = runTest {
    val destination = Intent(context, QuranActivity::class.java)
    val intent = AnnouncementActivity.createIntent(context, destination, Announcement.QuranIdWelcome)

    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      assertThat(shadowOf(activity).nextStartedActivity).isNull()

      activity.onBackPressedDispatcher.onBackPressed()

      assertThat(shadowOf(activity).nextStartedActivity.component).isEqualTo(destination.component)
      assertThat(activity.isFinishing).isTrue()
    }
    assertThat(next(isSignedIn = false)).isNull()
  }

  // a second launch's welcome was dismissed while this one waited in the background
  private fun assertRetiresOnceTheWelcomeIsSeen(announcement: Announcement) {
    settings.markAnnouncementSeen(1)
    val intent = AnnouncementActivity.createIntent(context, Intent(context, QuranActivity::class.java), announcement)
    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      val activity = controller.setup().get()
      controller.pause().stop()

      settings.markAnnouncementSeen(Announcement.QuranIdWelcome.id)
      controller.start()

      assertThat(activity.isFinishing).isTrue()
      assertThat(shadowOf(activity).nextStartedActivity).isNull()
    }
  }

  @Test
  fun aStaleWelcomeClosesWithoutOpeningAnotherReader() {
    assertRetiresOnceTheWelcomeIsSeen(Announcement.QuranIdWelcome)
  }

  @Test
  fun aStaleIconRevealClosesOnceTheWelcomeIsSeen() {
    assertRetiresOnceTheWelcomeIsSeen(Announcement.IconReveal)
  }

  @Test
  fun aRestoredStaleWelcomeClosesWithoutOpeningAnotherReader() {
    settings.markAnnouncementSeen(Announcement.IconReveal.id)
    val intent = AnnouncementActivity.createIntent(
      context, Intent(context, QuranActivity::class.java), Announcement.QuranIdWelcome
    )
    val saved = Bundle()
    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      controller.setup().saveInstanceState(saved)
    }

    settings.markAnnouncementSeen(Announcement.QuranIdWelcome.id)
    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      val activity = controller.create(saved).get()
      assertThat(activity.isFinishing).isTrue()
      assertThat(shadowOf(activity).nextStartedActivity).isNull()
    }
  }

  @Test
  fun aLaunchOpensNothingOnceAnotherLaunchShowedItsAnnouncement() {
    val destination = Intent(context, QuranActivity::class.java)
    settings.markAnnouncementSeen(Announcement.IconReveal.id)

    assertThat(AnnouncementActivity.launchIntent(context, settings, destination, null)).isSameInstanceAs(destination)
    assertThat(AnnouncementActivity.launchIntent(context, settings, destination, Announcement.QuranIdWelcome)?.component)
      .isEqualTo(Intent(context, AnnouncementActivity::class.java).component)

    settings.markAnnouncementSeen(Announcement.QuranIdWelcome.id)
    assertThat(AnnouncementActivity.launchIntent(context, settings, destination, Announcement.QuranIdWelcome)).isNull()
  }

  @Test
  fun freshInstallSkipsTheIconRevealButNotTheWelcome() = runTest {
    assertThat(settings.isFreshInstall).isTrue()
    AnnouncementActivity.skipForFreshInstall(settings)

    assertThat(next(isSignedIn = null)).isNull()
    assertThat(next(isSignedIn = false)).isEqualTo(Announcement.QuranIdWelcome)

    settings.version = BuildConfig.VERSION_CODE
    assertThat(settings.isFreshInstall).isFalse()
  }

  @Test
  fun theWelcomeReplacesAnUnseenIconReveal() = runTest {
    settings.markAnnouncementSeen(1)
    assertThat(next(isSignedIn = false)).isEqualTo(Announcement.QuranIdWelcome)

    settings.markAnnouncementSeen(Announcement.QuranIdWelcome.id)
    assertThat(next(isSignedIn = false)).isNull()
  }

  @Test
  fun signedInUsersSkipTheWelcomeForGood() = runTest {
    settings.markAnnouncementSeen(Announcement.IconReveal.id)
    assertThat(next(isSignedIn = true)).isNull()
    assertThat(next(isSignedIn = false)).isNull()
  }

  @Test
  fun anUnknownSessionKeepsTheWelcomeForLater() = runTest {
    settings.markAnnouncementSeen(1)
    assertThat(next(isSignedIn = null)).isEqualTo(Announcement.IconReveal)

    settings.markAnnouncementSeen(Announcement.IconReveal.id)
    assertThat(next(isSignedIn = null)).isNull()
    assertThat(next(isSignedIn = false)).isEqualTo(Announcement.QuranIdWelcome)
  }

  @Test
  fun otherFlavorsOnlyGetTheWelcome() = runTest {
    val showsIconReveal = false
    assertThat(AnnouncementActivity.next(settings, showsIconReveal) { null }).isNull()
    assertThat(AnnouncementActivity.next(settings, showsIconReveal) { false })
      .isEqualTo(Announcement.QuranIdWelcome)
  }

  @Test
  fun interruptedPresentationRemainsPending() {
    val destination = Intent(context, QuranActivity::class.java)
    val intent = AnnouncementActivity.createIntent(context, destination, Announcement.QuranIdWelcome)
    Robolectric.buildActivity(AnnouncementActivity::class.java, intent).use { controller ->
      controller.setup()
    }

    QuranSettings.setInstance(null)
    assertThat(QuranSettings.getInstance(context).shouldShowAnnouncement(Announcement.QuranIdWelcome.id)).isTrue()
  }
}
