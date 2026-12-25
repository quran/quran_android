package com.quran.labs.androidquran.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.core.content.FileProvider
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.ui.core.QuranTheme
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.labs.androidquran.util.RecordingLogTree
import com.quran.mobile.feature.sync.SendLogs
import dev.zacsweers.metro.Inject
import timber.log.Timber
import java.io.File
import kotlin.time.Duration.Companion.days
import com.quran.mobile.feature.sync.R as SyncR

class SendLogsActivity : AppCompatActivity() {
  @Inject lateinit var quranScreenInfo: QuranScreenInfo

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val app = application as QuranApplication
    app.applicationComponent.inject(this)
    enableEdgeToEdge()
    setContentView(ComposeView(this).apply {
      setContent {
        QuranTheme {
          SendLogs(
            manager = app.quranSyncManager,
            appInfo = {
              "Quran ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
                "${BuildConfig.FLAVOR} / Android API ${Build.VERSION.SDK_INT}\n" +
                QuranUtils.getDebugInfo(app, quranScreenInfo)
            },
            logs = { Timber.forest().filterIsInstance<RecordingLogTree>().firstOrNull()?.getLogs().orEmpty() },
            onBack = { finish() },
            prepareShare = ::prepareShare
          )
        }
      }
    })
  }

  private fun prepareShare(report: String): () -> Unit {
    val send = logReportIntent(this, report)
    return { startActivity(Intent.createChooser(send, null)) }
  }
}

private val Context.logReportDirectory get() = File(cacheDir, "sync-reports")

/** Give recipients a day to open an attachment, even if the app restarts. */
internal fun deleteExpiredLogReports(context: Context) {
  val cutoff = System.currentTimeMillis() - 1.days.inWholeMilliseconds
  context.logReportDirectory.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
}

/** Called only on explicit share. Never reuse a URI a previous recipient may still have. */
internal fun logReportIntent(context: Context, report: String): Intent {
  deleteExpiredLogReports(context)
  val directory = context.logReportDirectory.apply { mkdirs() }
  val file = File.createTempFile("quran-logs-", ".txt", directory)
  file.writeText(report)
  val uri = FileProvider.getUriForFile(context, context.getString(R.string.file_authority), file)
  val subject = context.getString(SyncR.string.quran_send_logs_subject)
  return Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    clipData = ClipData.newRawUri(subject, uri)
    putExtra(Intent.EXTRA_SUBJECT, subject)
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
}
