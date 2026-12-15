package com.quran.labs.androidquran

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.quran.data.core.QuranConstants.NUMBER_OF_SURAS
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.pageinfo.mapper.AyahMapper
import dev.zacsweers.metro.Inject

class QuranForwarderActivity : Activity() {
  @Inject
  lateinit var quranInfo: QuranInfo

  @Inject
  lateinit var ayahMapper: AyahMapper

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    (application as QuranApplication).applicationComponent.inject(this)

    val appLink = intent?.data?.takeIf { it.scheme == "https" }
    if (appLink != null) {
      openAppLink(appLink)
      finish()
      return
    }

    // handle urls of type quran://sura/ayah
    val intent = intent
    if (intent != null) {
      val data = intent.data
      if (data != null) {
        val urlString = data.toString()
        val pieces = urlString.split("/".toRegex()).toTypedArray()

        var sura: Int? = null
        var ayah = 1
        for (s in pieces) {
          try {
            val i = s.toInt()
            if (sura == null) {
              sura = i
            } else {
              ayah = i
              break
            }
          } catch (nfe: NumberFormatException) {
            // leave it as null
          }
        }

        if (sura != null) {
          val page = quranInfo.getPageFromSuraAyah(sura, ayah)
          val showSuraIntent = QuranDataActivity.openPageIntent(
            context = this,
            page = page,
            sura = sura,
            ayah = ayah
          )
          startActivity(showSuraIntent.addFlags(OPEN_PAGE_FLAGS))
        }
      }
    }
    finish()
  }

  // handle urls of type https://mobile.quran.foundation/sura/ayah
  private fun openAppLink(uri: Uri) {
    val verse = verseFromAppLink(uri)
    val target = if (verse == null) {
      // not an ayah, so open the app the way its icon does
      packageManager.getLaunchIntentForPackage(packageName)
    } else {
      QuranDataActivity.openPageIntent(
        context = this,
        page = quranInfo.getPageFromSuraAyah(verse.sura, verse.ayah),
        sura = verse.sura,
        ayah = verse.ayah
      ).addFlags(OPEN_PAGE_FLAGS)
    }
    target?.let { startActivity(it) }
  }

  private fun verseFromAppLink(uri: Uri): SuraAyah? {
    val segments = uri.pathSegments
    if (segments.size != 2) return null
    val (sura, ayah) = segments.map { it.toIntOrNull() ?: return null }
    if (sura !in 1..NUMBER_OF_SURAS || ayah < 1) return null
    // links use Kufi counting, like Quran.com, so map them to this mushaf's counting
    val verse = ayahMapper.reverseMapAyah(SuraAyah(sura, ayah)).firstOrNull() ?: return null
    return verse.takeIf { it.ayah in 1..quranInfo.getNumberOfAyahs(it.sura) }
  }

  private companion object {
    // This activity runs in its own task (see the manifest), so a page needs NEW_TASK to open in
    // the app's task. QuranDataActivity finishes itself, so without CLEAR_TOP a task that an earlier
    // link started matches the intent and is only brought to the front.
    const val OPEN_PAGE_FLAGS = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
  }
}
