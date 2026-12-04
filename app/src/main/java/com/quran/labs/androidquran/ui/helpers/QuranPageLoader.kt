package com.quran.labs.androidquran.ui.helpers

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.annotation.VisibleForTesting
import androidx.window.layout.WindowMetricsCalculator
import com.quran.data.di.ActivityScope
import com.quran.labs.androidquran.common.Response
import com.quran.labs.androidquran.common.ui.core.BitmapPoolTrimRegistry
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranUtils
import com.quran.mobile.di.qualifier.ActivityContext
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.schedulers.Schedulers
import okhttp3.OkHttpClient
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.FutureTask
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.abs

@ActivityScope
class QuranPageLoader @Inject internal constructor(
  @ActivityContext private val activityContext: Context,
  @ApplicationContext private val appContext: Context,
  private val okHttpClient: OkHttpClient,
  private val imageWidth: String,
  private val quranScreenInfo: QuranScreenInfo,
  private val quranFileUtils: QuranFileUtils
) : QuranPageLoaderInterface {

  @Volatile
  private var lastTargetPageWidth: Int = 0
  private var cachedFallbackWindowWidth: Int = 0
  private var cachedFallbackOrientation: Int = Configuration.ORIENTATION_UNDEFINED
  private var lastRequestedPage: Int = -1
  private var sequentialLoadCount: Int = 0

  private fun loadImage(pageNumber: Int, maxTargetWidth: Int): Response {
    val cacheKey = PageBitmapCache.Key(imageWidth, pageNumber, maxTargetWidth)
    PageBitmapCache.take(cacheKey)?.let { cached ->
      return Response(cached.bitmap, 0, cached.sourceWidth, cached.sourceHeight).apply {
        setPageData(pageNumber)
      }
    }

    awaitInFlightPrefetch(cacheKey)?.let { prefetched ->
      return Response(prefetched.bitmap, 0, prefetched.sourceWidth, prefetched.sourceHeight).apply {
        setPageData(pageNumber)
      }
    }

    var response: Response? = null
    var oom: OutOfMemoryError? = null
    try {
      response = QuranDisplayHelper.getQuranPage(
          okHttpClient, appContext, imageWidth, pageNumber, quranFileUtils, maxTargetWidth
      )
    } catch (me: OutOfMemoryError) {
      Timber.w("out of memory exception loading page $pageNumber, $imageWidth")
      PageBitmapCache.clear()
      oom = me
    }

    if (response == null ||
        response.bitmap == null &&
        response.errorCode != Response.ERROR_SD_CARD_NOT_FOUND
    ) {
      if (quranScreenInfo.isDualPageMode) {
        Timber.w("tablet got bitmap null, trying alternate width...")

        val param = quranScreenInfo.widthParam.let { widthParam ->
          if (widthParam == imageWidth) {
            quranScreenInfo.tabletWidthParam
          } else {
            widthParam
          }
        }

        response = QuranDisplayHelper.getQuranPage(
            okHttpClient, appContext, param, pageNumber, quranFileUtils, maxTargetWidth
        )

        if (response.bitmap == null) {
          Timber.w("bitmap still null, giving up... [%d]", response.errorCode)
        }
      }
      Timber.w("got response back as null... [%d]", response?.errorCode)
    }

    if ((response == null || response.bitmap == null) && oom != null) {
      throw oom
    }
    response!!.setPageData(pageNumber)
    return response
  }

  override fun loadPages(pages: Array<Int>): Observable<Response> {
    val isDualPageLayout = (activityContext as? PagerActivity)?.isDualPageLayout()
      ?: (pages.size > 1 || QuranUtils.isDualPages(activityContext, quranScreenInfo, false))
    val targetPageWidth = resolveTargetPageWidthCached(isDualPageLayout)
    lastTargetPageWidth = targetPageWidth

    if (pages.size == 1) {
      val page = pages[0]
      val prefetchTarget = if (!isDualPageLayout) computeLookaheadPage(page) else -1
      val cacheKey = PageBitmapCache.Key(imageWidth, page, targetPageWidth)
      PageBitmapCache.take(cacheKey)?.let { cached ->
        if (prefetchTarget > 0) {
          scheduleLookaheadPrefetch(prefetchTarget, targetPageWidth)
        }
        val response = Response(cached.bitmap, 0, cached.sourceWidth, cached.sourceHeight).apply {
          setPageData(page)
        }
        return Observable.just(response)
      }
      return Observable.fromCallable {
        val loaded = loadImage(page, targetPageWidth)
        if (loaded.bitmap != null && prefetchTarget > 0) {
          scheduleLookaheadPrefetch(prefetchTarget, targetPageWidth)
        }
        loaded
      }.subscribeOn(Schedulers.io())
    }

    return Observable.fromArray(*pages)
        .flatMap { page: Int ->
          Observable.fromCallable { loadImage(page, targetPageWidth) }
              .subscribeOn(Schedulers.io())
        }
  }

  /**
   * Synchronously claims an already-decoded page bitmap from [PageBitmapCache] (0ms, 0 extra
   * Handler frames, 0 RxJava allocations). Returns `null` on cache miss so the caller falls
   * through to [loadPages] (which will also join any in-flight [prefetchPage] task).
   */
  fun takeCachedPageSync(page: Int): Response? {
    if (page <= 0) return null
    val isDualPageLayout = (activityContext as? PagerActivity)?.isDualPageLayout()
      ?: QuranUtils.isDualPages(activityContext, quranScreenInfo, false)
    val targetPageWidth = resolveTargetPageWidthCached(isDualPageLayout)
    lastTargetPageWidth = targetPageWidth
    if (targetPageWidth <= 0) return null
    val cacheKey = PageBitmapCache.Key(imageWidth, page, targetPageWidth)
    val cached = PageBitmapCache.take(cacheKey) ?: return null
    val prefetchTarget = if (!isDualPageLayout) computeLookaheadPage(page) else -1
    if (prefetchTarget > 0) {
      scheduleLookaheadPrefetch(prefetchTarget, targetPageWidth)
    }
    return Response(cached.bitmap, 0, cached.sourceWidth, cached.sourceHeight).apply {
      setPageData(page)
    }
  }

  /**
   * Non-blocking background decode trigger for the next page in the user's swipe direction.
   * Invoked on `ViewPager.onPageSelected()` (`ACTION_UP`) so the next+1 PNG decodes in parallel
   * during the settle animation and hits [takeCachedPageSync] synchronously when populated.
   */
  fun prefetchPage(page: Int) {
    if (page <= 0) return
    val isDualPageLayout = (activityContext as? PagerActivity)?.isDualPageLayout()
      ?: QuranUtils.isDualPages(activityContext, quranScreenInfo, false)
    if (isDualPageLayout) return
    val targetPageWidth = lastTargetPageWidth.takeIf { it > 0 }
      ?: resolveTargetPageWidthCached(isDualPageLayout = false).also {
        if (it > 0) lastTargetPageWidth = it
      }
    if (targetPageWidth > 0) {
      scheduleLookaheadPrefetch(page, targetPageWidth)
    }
  }

  /**
   * Returns a detached, exclusively owned page bitmap to [PageBitmapCache] so backward swipes
   * and revisits hit memory with 0ms decode latency. Returns `true` if cached (caller must not
   * recycle), or `false` if rejected (caller remains responsible for recycling).
   */
  internal fun releasePageBitmapToCache(
    page: Int,
    bitmap: Bitmap,
    sourceWidth: Int,
    sourceHeight: Int
  ): Boolean {
    val targetWidth = lastTargetPageWidth
    if (page <= 0 || targetWidth <= 0 || bitmap.isRecycled) {
      return false
    }
    val key = PageBitmapCache.Key(imageWidth, page, targetWidth)
    return PageBitmapCache.put(key, bitmap, sourceWidth, sourceHeight)
  }

  private fun resolveTargetPageWidthCached(isDualPageLayout: Boolean): Int {
    val windowWidth = if (activityContext is Activity) {
      val decorWidth = activityContext.window?.decorView?.width ?: 0
      if (decorWidth > 0) {
        cachedFallbackWindowWidth = decorWidth
        decorWidth
      } else {
        val orientation = activityContext.resources.configuration.orientation
        if (cachedFallbackWindowWidth > 0 && cachedFallbackOrientation == orientation) {
          cachedFallbackWindowWidth
        } else {
          resolveWindowWidthPx(activityContext).also { resolved ->
            cachedFallbackWindowWidth = resolved
            cachedFallbackOrientation = orientation
          }
        }
      }
    } else {
      resolveWindowWidthPx(activityContext)
    }
    if (windowWidth <= 0) {
      return 0
    }
    return if (isDualPageLayout) {
      (windowWidth + 1) / 2
    } else {
      windowWidth
    }
  }

  private fun computeLookaheadPage(page: Int): Int {
    val prev = lastRequestedPage
    lastRequestedPage = page
    sequentialLoadCount++
    val delta = if (prev > 0) page - prev else 0
    // Only prefetch once sequential paging starts (never during initial Reader Open on any page:
    // Page 1 loads [1, 2]; middle pages load [P, P-1, P+1] where the 3rd load has |delta| == 2).
    if (sequentialLoadCount < 3 || abs(delta) != 1) {
      return -1
    }
    val candidate = page + delta
    return if (candidate > 0) candidate else -1
  }

  private fun scheduleLookaheadPrefetch(page: Int, targetPageWidth: Int) {
    if (targetPageWidth <= 0) return
    val key = PageBitmapCache.Key(imageWidth, page, targetPageWidth)
    if (PageBitmapCache.contains(key) || inFlightPrefetches.containsKey(key)) {
      return
    }
    val gen = prefetchGeneration.get()
    val holder = InFlightDecode(gen)
    val task = FutureTask<PageBitmapCache.Entry?> {
      if (prefetchGeneration.get() != gen) {
        inFlightPrefetches.remove(key, holder)
        return@FutureTask null
      }
      val filename = QuranFileUtils.getPageFileName(page)
      if (!quranFileUtils.hasPageImageOnDisk(imageWidth, filename)) {
        inFlightPrefetches.remove(key, holder)
        return@FutureTask null
      }
      val response = try {
        quranFileUtils.getImageFromSD(imageWidth, filename, targetPageWidth)
      } catch (_: OutOfMemoryError) {
        PageBitmapCache.clear()
        null
      } catch (_: Throwable) {
        null
      }
      inFlightPrefetches.remove(key, holder)
      val bmp = response?.bitmap
      if (bmp == null || bmp.isRecycled) {
        return@FutureTask null
      }
      val entry = PageBitmapCache.Entry(bmp, response.sourceWidth, response.sourceHeight, 0L)
      val handoffAction = synchronized(holder) {
        when {
          !holder.claimed -> 0 // Prefetch retains ownership -> cache or recycle
          holder.abandoned -> 1 // Foreground abandoned -> recycle
          else -> {
            holder.deliveredEntry = entry
            2 // Transfer exclusive ownership to foreground caller via FutureTask result
          }
        }
      }
      when (handoffAction) {
        0 -> {
          if (prefetchGeneration.get() == gen) {
            if (!PageBitmapCache.put(key, bmp, entry.sourceWidth, entry.sourceHeight)) {
              PageBitmapRecycler.scheduleRecycle(bmp)
            }
          } else {
            PageBitmapRecycler.scheduleRecycle(bmp)
          }
          null
        }
        1 -> {
          PageBitmapRecycler.scheduleRecycle(bmp)
          null
        }
        else -> entry
      }
    }
    holder.future = task
    if (inFlightPrefetches.putIfAbsent(key, holder) == null) {
      prefetchExecutor.execute(task)
    }
  }

  private fun awaitInFlightPrefetch(key: PageBitmapCache.Key): PageBitmapCache.Entry? {
    val holder = inFlightPrefetches[key] ?: return null
    val claimed = synchronized(holder) {
      if (holder.claimed) {
        false
      } else {
        holder.claimed = true
        true
      }
    }
    if (!claimed) {
      return null
    }
    inFlightPrefetches.remove(key, holder)
    val future = holder.future ?: return null
    return try {
      val entry = future.get()
      if (entry != null && !entry.bitmap.isRecycled) entry else null
    } catch (t: Throwable) {
      val leftover = synchronized(holder) {
        holder.abandoned = true
        val e = holder.deliveredEntry
        holder.deliveredEntry = null
        e
      }
      if (leftover != null) {
        PageBitmapRecycler.scheduleRecycle(leftover.bitmap)
      }
      future.cancel(false)
      if (t is InterruptedException) {
        Thread.currentThread().interrupt()
      }
      null
    }
  }

  private class InFlightDecode(val generation: Int) {
    @Volatile
    var future: FutureTask<PageBitmapCache.Entry?>? = null
    var claimed: Boolean = false
    var abandoned: Boolean = false
    var deliveredEntry: PageBitmapCache.Entry? = null
  }

  companion object {
    private val prefetchGeneration = AtomicInteger(0)
    private val inFlightPrefetches = ConcurrentHashMap<PageBitmapCache.Key, InFlightDecode>(4)
    private val prefetchExecutor: ExecutorService by lazy {
      Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "quran-page-prefetch").apply {
          isDaemon = true
          priority = (Thread.NORM_PRIORITY - 2).coerceAtLeast(Thread.MIN_PRIORITY)
        }
      }
    }

    init {
      BitmapPoolTrimRegistry.register {
        prefetchGeneration.incrementAndGet()
        inFlightPrefetches.clear()
      }
    }

    @VisibleForTesting
    internal fun resolveWindowWidthPx(context: Context): Int {
      if (context is Activity) {
        val decorWidth = context.window?.decorView?.width ?: 0
        if (decorWidth > 0) {
          return decorWidth
        }
        val metricsWidth = try {
          WindowMetricsCalculator.getOrCreate()
            .computeCurrentWindowMetrics(context)
            .bounds
            .width()
        } catch (_: RuntimeException) {
          0
        }
        if (metricsWidth > 0) {
          return metricsWidth
        }
      }
      return context.resources.displayMetrics.widthPixels
    }

    @VisibleForTesting
    internal fun resolveTargetPageWidth(context: Context, isDualPageLayout: Boolean): Int {
      val windowWidth = resolveWindowWidthPx(context)
      if (windowWidth <= 0) {
        return 0
      }
      return if (isDualPageLayout) {
        (windowWidth + 1) / 2
      } else {
        windowWidth
      }
    }
  }
}
