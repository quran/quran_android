package com.quran.labs.androidquran.ui.helpers

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.source.DisplaySize
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.BitmapPoolTrimRegistry
import com.quran.labs.androidquran.fakes.FakePageProvider
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit

@Config(application = TestApplication::class, sdk = [33])
@RunWith(RobolectricTestRunner::class)
class QuranPageLoaderTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Before
  fun setUp() {
    PageBitmapCache.clear()
    File(context.filesDir, "quran_android").deleteRecursively()
  }

  @After
  fun tearDown() {
    PageBitmapCache.clear()
  }

  @Test
  fun `loadPages emits responses for all requested pages`() {
    val pageProvider = object : PageProvider by FakePageProvider() {
      override fun getImagesDirectoryName(): String = "images"
    }
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val screenInfo = QuranScreenInfo(
      context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    )
    val quranFileUtils = QuranFileUtils(context, pageProvider, screenInfo)
    val width = "_1024"
    val imagesDir = quranFileUtils.getQuranImagesDirectory(width)
    imagesDir.mkdirs()

    for (page in listOf(1, 2)) {
      val bmp = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)
      FileOutputStream(File(imagesDir, QuranFileUtils.getPageFileName(page))).use { out ->
        bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
      }
      bmp.recycle()
    }

    val loader = QuranPageLoader(
      activityContext = context,
      appContext = context,
      okHttpClient = OkHttpClient.Builder().build(),
      imageWidth = width,
      quranScreenInfo = screenInfo,
      quranFileUtils = quranFileUtils,
    )

    val observer = loader.loadPages(arrayOf(1, 2)).test()
    assertThat(observer.await(5, TimeUnit.SECONDS)).isTrue()
    observer.assertNoErrors()
    observer.assertValueCount(2)

    val pages = observer.values().map { it.pageNumber }
    assertThat(pages).containsExactly(1, 2)
    observer.values().forEach { response ->
      assertThat(response.isSuccessful).isTrue()
      assertThat(response.bitmap).isNotNull()
      response.bitmap?.recycle()
    }
  }

  @Test
  @Config(qualifiers = "w960dp-h600dp-xhdpi")
  fun `resolveTargetPageWidth tracks Activity window width and halves in dual-page layout`() {
    Robolectric.buildActivity(Activity::class.java).use { controller ->
      val activity = controller.create().start().resume().get()
      val windowWidth = QuranPageLoader.resolveWindowWidthPx(activity)
      assertThat(windowWidth).isEqualTo(1920)

      assertThat(QuranPageLoader.resolveTargetPageWidth(activity, isDualPageLayout = false))
        .isEqualTo(1920)
      assertThat(QuranPageLoader.resolveTargetPageWidth(activity, isDualPageLayout = true))
        .isEqualTo(960)
    }
  }

  @Test
  @Config(qualifiers = "w540dp-h900dp-xhdpi")
  fun `getImageFromSD respects explicit maxTargetWidth override`() {
    val pageProvider = object : PageProvider by FakePageProvider() {
      override fun getImagesDirectoryName(): String = "images"
    }
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val screenInfo = QuranScreenInfo(
      context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    )
    val quranFileUtils = QuranFileUtils(context, pageProvider, screenInfo)
    val width = "_1260"
    val imagesDir = quranFileUtils.getQuranImagesDirectory(width)
    imagesDir.mkdirs()

    val bmp = Bitmap.createBitmap(200, 320, Bitmap.Config.ARGB_8888)
    val pageName = QuranFileUtils.getPageFileName(1)
    FileOutputStream(File(imagesDir, pageName)).use { out ->
      bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    bmp.recycle()

    val response = quranFileUtils.getImageFromSD(width, pageName, maxTargetWidth = 100)
    assertThat(response.isSuccessful).isTrue()
    assertThat(response.sourceWidth).isEqualTo(200)
    assertThat(response.sourceHeight).isEqualTo(320)
    assertThat(response.bitmap).isNotNull()
    response.bitmap?.recycle()
  }

  @Test
  fun `PageBitmapCache enforces exclusive ownership and clears safely on BitmapPoolTrimRegistry`() {
    val bitmaps = (1..4).map { Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888) }
    for (i in 0 until 4) {
      val accepted = PageBitmapCache.put(
        key = PageBitmapCache.Key("_1024", i + 1, 1080),
        bitmap = bitmaps[i],
        sourceWidth = 16,
        sourceHeight = 16
      )
      assertThat(accepted).isTrue()
    }

    // Bounded to MAX_ENTRIES = 3; oldest (page 1) evicted.
    assertThat(PageBitmapCache.sizeForTest()).isEqualTo(3)
    assertThat(PageBitmapCache.contains(PageBitmapCache.Key("_1024", 1, 1080))).isFalse()

    // Taking transfers exclusive ownership to caller so trim cannot recycle the taken bitmap.
    val taken = PageBitmapCache.take(PageBitmapCache.Key("_1024", 4, 1080))
    assertThat(taken).isNotNull()
    assertThat(taken!!.bitmap).isSameInstanceAs(bitmaps[3])
    assertThat(PageBitmapCache.sizeForTest()).isEqualTo(2)

    BitmapPoolTrimRegistry.clearAll()
    assertThat(PageBitmapCache.sizeForTest()).isEqualTo(0)
    assertThat(taken.bitmap.isRecycled).isFalse()
    taken.bitmap.recycle()
  }

  @Test
  fun `releasePageBitmapToCache serves subsequent loadPages from memory without disk file`() {
    val pageProvider = object : PageProvider by FakePageProvider() {
      override fun getImagesDirectoryName(): String = "images"
    }
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val screenInfo = QuranScreenInfo(
      context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    )
    val quranFileUtils = QuranFileUtils(context, pageProvider, screenInfo)
    val width = "_1024"
    val imagesDir = quranFileUtils.getQuranImagesDirectory(width)
    imagesDir.mkdirs()

    val pageFile = File(imagesDir, QuranFileUtils.getPageFileName(1))
    val sourceBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
    FileOutputStream(pageFile).use { out ->
      sourceBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    sourceBmp.recycle()

    val loader = QuranPageLoader(
      activityContext = context,
      appContext = context,
      okHttpClient = OkHttpClient.Builder().build(),
      imageWidth = width,
      quranScreenInfo = screenInfo,
      quranFileUtils = quranFileUtils,
    )

    val firstObserver = loader.loadPages(arrayOf(1)).test()
    assertThat(firstObserver.await(5, TimeUnit.SECONDS)).isTrue()
    firstObserver.assertNoErrors()
    val firstResponse = firstObserver.values().single()
    val loadedBitmap = firstResponse.bitmap!!

    // Delete file from disk and return bitmap to cache; subsequent load must hit memory directly.
    assertThat(pageFile.delete()).isTrue()
    assertThat(
      loader.releasePageBitmapToCache(
        page = 1,
        bitmap = loadedBitmap,
        sourceWidth = firstResponse.sourceWidth,
        sourceHeight = firstResponse.sourceHeight
      )
    ).isTrue()

    val secondObserver = loader.loadPages(arrayOf(1)).test()
    assertThat(secondObserver.await(5, TimeUnit.SECONDS)).isTrue()
    secondObserver.assertNoErrors()
    val secondResponse = secondObserver.values().single()
    assertThat(secondResponse.isSuccessful).isTrue()
    assertThat(secondResponse.bitmap).isSameInstanceAs(loadedBitmap)
    loadedBitmap.recycle()
  }

  @Test
  fun `takeCachedPageSync serves memory hits synchronously and prefetchPage warms next page`() {
    val pageProvider = object : PageProvider by FakePageProvider() {
      override fun getImagesDirectoryName(): String = "images"
    }
    val display = context.getSystemService(DisplayManager::class.java)
      .getDisplay(Display.DEFAULT_DISPLAY)!!
    val screenInfo = QuranScreenInfo(
      context, display, pageProvider.getPageSizeCalculator(DisplaySize(0, 0))
    )
    val quranFileUtils = QuranFileUtils(context, pageProvider, screenInfo)
    val width = "_1024"
    val imagesDir = quranFileUtils.getQuranImagesDirectory(width)
    imagesDir.mkdirs()

    val page3File = File(imagesDir, QuranFileUtils.getPageFileName(3))
    val sourceBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
    FileOutputStream(page3File).use { out ->
      sourceBmp.compress(Bitmap.CompressFormat.PNG, 100, out)
    }
    sourceBmp.recycle()

    val loader = QuranPageLoader(
      activityContext = context,
      appContext = context,
      okHttpClient = OkHttpClient.Builder().build(),
      imageWidth = width,
      quranScreenInfo = screenInfo,
      quranFileUtils = quranFileUtils,
    )

    // Miss before prefetch
    assertThat(loader.takeCachedPageSync(3)).isNull()

    // Trigger non-blocking prefetch on swipe selection and await completion into PageBitmapCache
    loader.prefetchPage(3)
    val deadlineMs = System.currentTimeMillis() + 5_000L
    var syncHit = loader.takeCachedPageSync(3)
    while (syncHit == null && System.currentTimeMillis() < deadlineMs) {
      Thread.sleep(15)
      syncHit = loader.takeCachedPageSync(3)
    }

    assertThat(syncHit).isNotNull()
    assertThat(syncHit!!.isSuccessful).isTrue()
    assertThat(syncHit.pageNumber).isEqualTo(3)
    assertThat(syncHit.bitmap).isNotNull()
    // Exclusive ownership transferred; subsequent sync lookup misses cleanly
    assertThat(loader.takeCachedPageSync(3)).isNull()
    syncHit.bitmap?.recycle()
  }
}
