package com.quran.labs.androidquran

import android.content.Context
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import com.google.common.truth.Truth.assertThat
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.model.bookmark.BookmarkJsonModel
import okio.Buffer
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranImportActivityTest {
  private val context = getApplicationContext<Context>()

  @Test
  fun `backup with a reading bookmark shows the replacement warning and keeps ordinary counts`() {
    val message = confirmationMessage(
      """
      {
        "bookmarks": [{"id":"1","sura":1,"ayah":1,"page":1}],
        "tags": [{"id":"1","name":"First"},{"id":"2","name":"Second"}],
        "readingBookmarks": [{"type":"page","slot":"TEAL","page":42,"timestamp":1700000000}]
      }
      """
    )

    assertThat(message).isEqualTo(context.getString(R.string.import_data_with_reading_bookmarks, 1, 2))
  }

  @Test
  @Config(qualifiers = "ar")
  fun `backup containing only a reading bookmark shows the localized warning`() {
    val message = confirmationMessage(
      """
      {"readingBookmarks": [
        {"type":"ayah","slot":"RED","sura":2,"ayah":255,"name":"Daily","timestamp":1700000000}
      ]}
      """
    )

    assertThat(message).isEqualTo(context.getString(R.string.import_data_with_reading_bookmarks, 0, 0))
    assertThat(message).contains("علامة قراءة")
  }

  @Test
  fun `empty reading bookmarks keep the merge confirmation`() {
    val message = confirmationMessage("""{"bookmarks":[],"tags":[],"readingBookmarks":[]}""")

    assertThat(message).isEqualTo(context.getString(R.string.import_data_and_merge, 0, 0))
  }

  @Test
  fun `legacy backup without the reading bookmarks field keeps the merge confirmation`() {
    val message = confirmationMessage(
      """{"bookmarks":[{"id":1,"page":42}],"tags":[],"recentPages":[]}"""
    )

    assertThat(message).isEqualTo(context.getString(R.string.import_data_and_merge, 1, 0))
  }

  private fun confirmationMessage(json: String): String {
    val data = BookmarkJsonModel().fromJson(Buffer().writeUtf8(json))
    Robolectric.buildActivity(QuranImportActivity::class.java).use { controller ->
      val activity = controller.create().get()
      activity.showImportConfirmationDialog(data)
      val dialog = ShadowDialog.getLatestDialog()
      return dialog.findViewById<TextView>(android.R.id.message).text.toString()
    }
  }
}
