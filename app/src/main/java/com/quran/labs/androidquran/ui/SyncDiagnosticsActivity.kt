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
import com.quran.mobile.feature.sync.SyncDiagnosticsScreen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.time.Duration.Companion.days

class SyncDiagnosticsActivity : AppCompatActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    val manager = (application as QuranApplication).quranSyncManager
    enableEdgeToEdge()
    setContentView(ComposeView(this).apply {
      setContent {
        QuranTheme {
          SyncDiagnosticsScreen(
            manager = manager,
            buildInfo = "Quran ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) " +
              "${BuildConfig.FLAVOR} / Android API ${Build.VERSION.SDK_INT}",
            onBack = { finish() },
            onShare = { report ->
              val send = withContext(Dispatchers.IO) { syncReportIntent(applicationContext, report) }
              startActivity(Intent.createChooser(send, null))
            }
          )
        }
      }
    })
  }
}

private val Context.syncReportDirectory get() = File(cacheDir, "sync-reports")

/** Give recipients a day to open an attachment, even if the app restarts. */
internal fun deleteExpiredSyncReports(context: Context) {
  val cutoff = System.currentTimeMillis() - 1.days.inWholeMilliseconds
  context.syncReportDirectory.listFiles()?.forEach { if (it.lastModified() < cutoff) it.delete() }
}

/** Called only on explicit share. Never reuse a URI a previous recipient may still have. */
internal fun syncReportIntent(context: Context, report: String): Intent {
  deleteExpiredSyncReports(context)
  val directory = context.syncReportDirectory.apply { mkdirs() }
  val file = File.createTempFile("quran-sync-", ".txt", directory)
  file.writeText(report)
  val uri = FileProvider.getUriForFile(context, context.getString(R.string.file_authority), file)
  return Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    clipData = ClipData.newRawUri("Sync report", uri)
    putExtra(Intent.EXTRA_STREAM, uri)
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
  }
}
