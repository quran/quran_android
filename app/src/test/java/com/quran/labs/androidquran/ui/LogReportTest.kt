package com.quran.labs.androidquran.ui

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Looper
import androidx.appcompat.widget.Toolbar
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.QuranAdvancedPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.test.helpers.clearFileProviderCache
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.hours

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class LogReportTest {
  @Before fun setUp() = clearFileProviderCache()

  @Test fun `advanced options opens Send logs from its only menu item`() {
    Robolectric.buildActivity(QuranAdvancedPreferenceActivity::class.java).use { controller ->
      val activity = controller.setup().get()
      shadowOf(Looper.getMainLooper()).idleFor(50, TimeUnit.MILLISECONDS)
      val menu = activity.findViewById<Toolbar>(R.id.toolbar).menu
      assertThat(menu.size()).isEqualTo(1)
      val item = menu.getItem(0)
      assertThat(item.title.toString()).isEqualTo("Send logs")
      assertThat(menu.performIdentifierAction(item.itemId, 0)).isTrue()
      val intent = shadowOf(activity).nextStartedActivity
      assertThat(intent.component).isEqualTo(ComponentName(activity, SendLogsActivity::class.java))
    }
  }

  @Test fun `cleanup without another share removes only reports older than a day`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val directory = File(context.cacheDir, "sync-reports").apply { mkdirs() }
    val expired = File.createTempFile("quran-sync-", ".txt", directory)
    val recent = File.createTempFile("quran-sync-", ".txt", directory)
    val now = System.currentTimeMillis()
    assertThat(expired.setLastModified(now - 25.hours.inWholeMilliseconds)).isTrue()
    assertThat(recent.setLastModified(now - 23.hours.inWholeMilliseconds)).isTrue()

    deleteExpiredLogReports(context)

    assertThat(expired.exists()).isFalse()
    assertThat(recent.exists()).isTrue()
  }

  @Test fun `each share grants read access to exactly the reviewed snapshot`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val report = "Quran Android\nMANUAL FAILED\n"
    val send = logReportIntent(context, report)
    val uri = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
    assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
    assertThat(send.hasExtra(Intent.EXTRA_EMAIL)).isFalse()
    assertThat(send.hasExtra(Intent.EXTRA_TEXT)).isFalse()
    assertThat(send.getStringExtra(Intent.EXTRA_SUBJECT)).isNotEmpty()
    assertThat(send.clipData!!.itemCount).isEqualTo(1)
    assertThat(send.type).isEqualTo("text/plain")
    assertThat(send.flags).isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    assertThat(uri.scheme).isEqualTo("content")
    assertThat(uri.authority).isEqualTo("${context.packageName}.fileprovider")
    assertThat(uri.path).startsWith("/sync-reports/")
    assertThat(send.clipData!!.getItemAt(0).uri).isEqualTo(uri)

    val next = logReportIntent(context, "later report")
    assertThat(next.clipData!!.getItemAt(0).uri).isNotEqualTo(uri)
    val shared = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
    assertThat(shared).isEqualTo(report)
  }
}
