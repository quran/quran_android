package com.quran.labs.androidquran.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.test.helpers.clearFileProviderCache
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import kotlin.time.Duration.Companion.hours

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class SyncReportTest {
  @Before fun setUp() = clearFileProviderCache()

  @Test fun `cleanup without another share removes only reports older than a day`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val directory = File(context.cacheDir, "sync-reports").apply { mkdirs() }
    val expired = File.createTempFile("quran-sync-", ".txt", directory)
    val recent = File.createTempFile("quran-sync-", ".txt", directory)
    val now = System.currentTimeMillis()
    assertThat(expired.setLastModified(now - 25.hours.inWholeMilliseconds)).isTrue()
    assertThat(recent.setLastModified(now - 23.hours.inWholeMilliseconds)).isTrue()

    deleteExpiredSyncReports(context)

    assertThat(expired.exists()).isFalse()
    assertThat(recent.exists()).isTrue()
  }

  @Test fun `each share grants read access to exactly the reviewed snapshot`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val report = "Quran Android\nMANUAL FAILED\n"
    val send = syncReportIntent(context, report)
    val uri = checkNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
    assertThat(send.action).isEqualTo(Intent.ACTION_SEND)
    assertThat(send.type).isEqualTo("text/plain")
    assertThat(send.flags).isEqualTo(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    assertThat(uri.scheme).isEqualTo("content")
    assertThat(uri.authority).isEqualTo("${context.packageName}.fileprovider")
    assertThat(uri.path).startsWith("/sync-reports/")
    assertThat(send.clipData!!.getItemAt(0).uri).isEqualTo(uri)

    val next = syncReportIntent(context, "later report")
    assertThat(next.clipData!!.getItemAt(0).uri).isNotEqualTo(uri)
    val shared = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readText() }
    assertThat(shared).isEqualTo(report)
  }
}
