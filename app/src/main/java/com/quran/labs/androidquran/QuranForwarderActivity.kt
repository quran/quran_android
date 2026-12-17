package com.quran.labs.androidquran

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager.SIGNATURE_MATCH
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
          startActivity(ayahIntent(sura, ayah))
        }
      }
    }
    finish()
  }

  // handle urls of type https://mobile.quran.app/sura/ayah
  private fun openAppLink(uri: Uri) {
    val verse = verseFromAppLink(uri)
    val target = if (verse == null) {
      // not an ayah, so open the app the way its icon does
      packageManager.getLaunchIntentForPackage(packageName)
        ?.addFlags(Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
    } else {
      riwayaChooser(uri) ?: ayahIntent(verse.sura, verse.ayah)
    }
    target?.let { startActivity(it) }
  }

  // lets the user pick when another of our apps (same signing key) also opens this link
  private fun riwayaChooser(uri: Uri): Intent? {
    if (intent.hasExtra(EXTRA_PICKED)) return null
    val link = Intent(Intent.ACTION_VIEW, uri).putExtra(EXTRA_PICKED, true)
    val otherApps = packageManager.queryIntentActivities(link, 0)
      .map { it.activityInfo }
      .filter { it.packageName != packageName }
      .filter { packageManager.checkSignatures(packageName, it.packageName) == SIGNATURE_MATCH }
      .map { Intent(link).setClassName(it.packageName, it.name) }
    if (otherApps.isEmpty()) return null
    val thisApp = Intent(link).setClass(this, QuranForwarderActivity::class.java)
    return Intent.createChooser(thisApp, null)
      .putExtra(Intent.EXTRA_ALTERNATE_INTENTS, otherApps.toTypedArray())
  }

  private fun ayahIntent(sura: Int, ayah: Int): Intent {
    val page = quranInfo.getPageFromSuraAyah(sura, ayah)
    return QuranDataActivity.openPageIntent(this, page, sura, ayah).apply {
      // Match the launcher so tapping the icon resumes a task started by a link.
      // The page extra distinguishes the link from a normal launcher start.
      action = Intent.ACTION_MAIN
      addCategory(Intent.CATEGORY_LAUNCHER)

      // NEW_TASK keeps the reader out of the caller's task. CLEAR_TOP delivers later
      // links even after QuranDataActivity has finished.
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }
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

  companion object {
    // tells the app the user picked to open the link without asking again
    private const val EXTRA_PICKED = "com.quran.labs.androidquran.APP_LINK_PICKED"
  }
}
