package com.quran.mobile.feature.share

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.common.toolbar.R as ToolbarR
import com.quran.mobile.translation.verse.QuranAyahInfo
import com.quran.page.common.data.QuranNaming
import dev.zacsweers.metro.Inject
import java.text.NumberFormat
import java.util.Locale

sealed interface AyahShareText {
  data object MissingDatabase : AyahShareText
  data object Empty : AyahShareText
  data class Ready(val text: String) : AyahShareText {
    fun share(activity: Activity) {
      sendText(activity, text, ToolbarR.string.share_ayah_text)
    }

    fun copyToClipboard(context: Context, label: String) {
      val clipboard = context.getSystemService(ClipboardManager::class.java)
      clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }
  }
}

class AyahSharer @Inject internal constructor(
  private val source: ArabicShareTextSource,
  private val naming: QuranNaming,
  private val quranInfo: QuranInfo
) {
  fun shareLink(activity: Activity, start: SuraAyah, end: SuraAyah) {
    val link = buildAyahLink(
      start, end, quranInfo.getNumberOfAyahs(start.sura), naming.getSuraName(activity, start.sura),
      NumberFormat.getIntegerInstance(activity.resources.configuration.locales[0])
    )
    sendText(activity, link.url, ToolbarR.string.share_ayah, link.previewTitle)
  }

  suspend fun prepareText(
    context: Context,
    start: SuraAyah,
    end: SuraAyah,
    translation: QuranAyahInfo?
  ): AyahShareText {
    if (!source.hasArabicSearchDatabase()) return AyahShareText.MissingDatabase
    if (translation != null) {
      val reference = if (translation.arabicText == null) {
        naming.getSuraAyahString(context, translation.sura, translation.ayah)
      } else {
        val name = naming.getSuraName(context, translation.sura, wantPrefix = false)
        context.getString(R.string.sura_ayah_sharing_str, name, translation.ayah)
      }
      return AyahShareText.Ready(formatTranslatedAyah(translation, reference))
    }

    val verses = source.readVerses(start, end)
    if (verses.isEmpty()) return AyahShareText.Empty
    val locale = AppCompatDelegate.getApplicationLocales()[0] ?: Locale.getDefault()
    val text = formatArabicVerses(verses, NumberFormat.getNumberInstance(locale)) { sura ->
      naming.getSuraName(context, sura)
    }
    return AyahShareText.Ready(text)
  }
}

private fun sendText(activity: Activity, text: String, @StringRes title: Int, preview: String? = null) {
  val intent = Intent(Intent.ACTION_SEND).apply {
    type = "text/plain"
    putExtra(Intent.EXTRA_TEXT, text)
    preview?.let { putExtra(Intent.EXTRA_TITLE, it) }
  }
  activity.startActivity(Intent.createChooser(intent, activity.getString(title)))
}
