package com.quran.labs.androidquran.feature.mutashabihat

import android.content.Context
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.model.SuraAyah
import com.quran.data.source.DisplaySize
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.mobile.feature.mutashabihat.data.MutashabihPlace
import com.quran.mobile.feature.mutashabihat.data.MutashabihatDatabaseProvider
import com.quran.mobile.feature.mutashabihat.data.MutashabihatRepository
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Reads the database that the app ships. */
@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class MutashabihatDatabaseTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  private val fileUtils: QuranFileUtils = FakePageProvider().let { pageProvider ->
    val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)!!
    val screenInfo = QuranScreenInfo(context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0)))
    QuranFileUtils(context, pageProvider, screenInfo)
  }

  @Test
  fun `the shipped database is installed and has the similar ayah of 3 13`() = runTest {
    val directory = fileUtils.databaseDirectory().apply { mkdirs() }
    val old = File(directory, "mutashabihat.v0.db").apply { writeText("old") }
    val repository = MutashabihatRepository(MutashabihatDatabaseProvider(context, fileUtils))

    val places = repository.phrasesFor(SuraAyah(3, 13)).flatMap { it.others }

    assertThat(places).contains(MutashabihPlace(SuraAyah(24, 44), listOf(5..10)))
    assertThat(old.exists()).isFalse()
    assertThat(directory.list()!!.filter { it.endsWith(".part") }).isEmpty()
  }
}
