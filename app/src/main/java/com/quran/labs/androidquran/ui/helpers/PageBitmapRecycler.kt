package com.quran.labs.androidquran.ui.helpers

import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.VisibleForTesting
import com.quran.labs.androidquran.common.ui.core.BitmapPoolTrimRegistry
import java.util.IdentityHashMap
import java.util.LinkedHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Schedules safe, deferred recycling of exclusively owned page bitmaps after they have been
 * detached from their [android.widget.ImageView].
 *
 * Delaying [Bitmap.recycle] past several VSync frames off the Main Looper guarantees that
 * RenderThread has completed any in-flight display list referencing the bitmap without waking the
 * UI thread mid-fling, while still reclaiming native pixel buffers and GPU textures promptly
 * during rapid page swiping or on activity stop/destroy/trim.
 */
object PageBitmapRecycler {
  @VisibleForTesting
  internal const val RECYCLE_DELAY_MS = 250L

  private val IS_ROBOLECTRIC: Boolean =
    "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)

  private val pendingLock = Any()
  private val pendingFutures = IdentityHashMap<Bitmap, ScheduledFuture<*>>()
  private val pendingMainRunnables = IdentityHashMap<Bitmap, Runnable>()

  private val mainHandler: Handler by lazy { Handler(Looper.getMainLooper()) }
  private val recycleScheduler: ScheduledExecutorService by lazy {
    Executors.newSingleThreadScheduledExecutor { runnable ->
      Thread(runnable, "quran-bitmap-recycler").apply { isDaemon = true }
    }
  }

  init {
    BitmapPoolTrimRegistry.register {
      PageBitmapCache.clear()
    }
  }

  fun scheduleRecycle(bitmap: Bitmap?, delayMs: Long = RECYCLE_DELAY_MS) {
    if (bitmap == null || bitmap.isRecycled) {
      return
    }
    if (IS_ROBOLECTRIC) {
      scheduleRecycleOnMainLooper(bitmap, delayMs)
      return
    }
    if (delayMs <= 0L) {
      synchronized(pendingLock) {
        pendingFutures.remove(bitmap)?.cancel(false)
      }
      recycleScheduler.execute {
        if (!bitmap.isRecycled) {
          runCatching { bitmap.recycle() }
        }
      }
      return
    }
    synchronized(pendingLock) {
      pendingFutures.remove(bitmap)?.cancel(false)
      var scheduled: ScheduledFuture<*>? = null
      scheduled = recycleScheduler.schedule(
        {
          val shouldRecycle = synchronized(pendingLock) {
            if (pendingFutures[bitmap] === scheduled) {
              pendingFutures.remove(bitmap)
              true
            } else {
              false
            }
          }
          if (shouldRecycle && !bitmap.isRecycled) {
            runCatching { bitmap.recycle() }
          }
        },
        delayMs,
        TimeUnit.MILLISECONDS
      )
      pendingFutures[bitmap] = scheduled
    }
  }

  private fun scheduleRecycleOnMainLooper(bitmap: Bitmap, delayMs: Long) {
    if (delayMs <= 0L) {
      synchronized(pendingLock) {
        pendingMainRunnables.remove(bitmap)?.let { mainHandler.removeCallbacks(it) }
      }
      if (!bitmap.isRecycled) {
        runCatching { bitmap.recycle() }
      }
      return
    }
    synchronized(pendingLock) {
      pendingMainRunnables.remove(bitmap)?.let { mainHandler.removeCallbacks(it) }
      var runnable: Runnable? = null
      runnable = Runnable {
        val shouldRecycle = synchronized(pendingLock) {
          if (pendingMainRunnables[bitmap] === runnable) {
            pendingMainRunnables.remove(bitmap)
            true
          } else {
            false
          }
        }
        if (shouldRecycle && !bitmap.isRecycled) {
          runCatching { bitmap.recycle() }
        }
      }
      pendingMainRunnables[bitmap] = runnable
      mainHandler.postDelayed(runnable, delayMs)
    }
  }

  fun cancelScheduledRecycle(bitmap: Bitmap?) {
    if (bitmap == null) return
    synchronized(pendingLock) {
      pendingFutures.remove(bitmap)?.cancel(false)
      pendingMainRunnables.remove(bitmap)?.let { mainHandler.removeCallbacks(it) }
    }
  }

  /**
   * Flushes pending delayed recycles asynchronously on the recycler thread so activity stop /
   * memory trim reclaims offscreen native/gralloc buffers without blocking UI teardown.
   */
  fun recyclePendingNow() {
    val toRecycle = ArrayList<Bitmap>()
    synchronized(pendingLock) {
      for ((bitmap, future) in pendingFutures) {
        future.cancel(false)
        toRecycle.add(bitmap)
      }
      pendingFutures.clear()
      for ((bitmap, runnable) in pendingMainRunnables) {
        mainHandler.removeCallbacks(runnable)
        toRecycle.add(bitmap)
      }
      pendingMainRunnables.clear()
    }
    if (toRecycle.isEmpty()) return
    if (IS_ROBOLECTRIC) {
      for (i in 0 until toRecycle.size) {
        val bitmap = toRecycle[i]
        if (!bitmap.isRecycled) {
          runCatching { bitmap.recycle() }
        }
      }
      return
    }
    recycleScheduler.execute {
      for (i in 0 until toRecycle.size) {
        val bitmap = toRecycle[i]
        if (!bitmap.isRecycled) {
          runCatching { bitmap.recycle() }
        }
      }
    }
  }

  @VisibleForTesting
  internal fun pendingCountForTest(): Int =
    synchronized(pendingLock) { pendingFutures.size + pendingMainRunnables.size }
}

/**
 * Bounded, exclusive-ownership LRU cache for offscreen and pre-decoded Mushaf page bitmaps.
 *
 * Ownership contract:
 * - While an entry resides in [PageBitmapCache], the cache is the SOLE owner of its [Bitmap].
 * - [take] atomically removes the entry and transfers 100% exclusive ownership to the caller
 *   (`QuranPageFragment` / `TabletFragment`), so [clear] or LRU eviction can NEVER recycle a
 *   bitmap currently attached to an active `ImageView`.
 * - [put] accepts a detached or freshly pre-decoded bitmap exclusively owned by the caller,
 *   evicting LRU entries via [PageBitmapRecycler.scheduleRecycle] to stay strictly within both
 *   entry count and byte-budget caps.
 * - Cleared automatically via [BitmapPoolTrimRegistry] on `onStop`, `onDestroy`, and `onTrimMemory`.
 */
internal object PageBitmapCache {
  internal data class Key(
    val widthParam: String,
    val pageNumber: Int,
    val maxTargetWidth: Int
  )

  internal data class Entry(
    val bitmap: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int,
    val byteCount: Long
  )

  private const val MAX_ENTRIES = 3
  private const val MIN_BUDGET_BYTES = 8L * 1024L * 1024L
  private const val MAX_BUDGET_BYTES = 24L * 1024L * 1024L

  private val maxBudgetBytes: Long =
    (Runtime.getRuntime().maxMemory() / 16L).coerceIn(MIN_BUDGET_BYTES, MAX_BUDGET_BYTES)

  private val lock = Any()
  private val lru = LinkedHashMap<Key, Entry>(8, 0.75f, true)
  private var currentBytes = 0L

  fun take(key: Key): Entry? {
    val entry = synchronized(lock) {
      val removed = lru.remove(key) ?: return null
      currentBytes = (currentBytes - removed.byteCount).coerceAtLeast(0L)
      removed
    }
    return if (!entry.bitmap.isRecycled) {
      PageBitmapRecycler.cancelScheduledRecycle(entry.bitmap)
      entry
    } else {
      null
    }
  }

  fun contains(key: Key): Boolean {
    synchronized(lock) {
      val entry = lru[key] ?: return false
      if (entry.bitmap.isRecycled) {
        lru.remove(key)
        currentBytes = (currentBytes - entry.byteCount).coerceAtLeast(0L)
        return false
      }
      return true
    }
  }

  /**
   * Stores an exclusively owned [bitmap] in the cache. Returns `true` if accepted into the cache
   * (caller MUST NOT recycle it), or `false` if rejected (e.g., recycled or larger than budget;
   * caller remains responsible for recycling).
   */
  fun put(
    key: Key,
    bitmap: Bitmap,
    sourceWidth: Int,
    sourceHeight: Int
  ): Boolean {
    if (bitmap.isRecycled) return false
    val bytes = estimateByteCount(bitmap)
    if (bytes <= 0L || bytes > maxBudgetBytes) {
      return false
    }

    var evictedList: ArrayList<Bitmap>? = null
    synchronized(lock) {
      val existing = lru.remove(key)
      if (existing != null) {
        currentBytes = (currentBytes - existing.byteCount).coerceAtLeast(0L)
        if (existing.bitmap !== bitmap && !existing.bitmap.isRecycled) {
          evictedList = (evictedList ?: ArrayList(2)).apply { add(existing.bitmap) }
        }
      }
      PageBitmapRecycler.cancelScheduledRecycle(bitmap)
      lru[key] = Entry(bitmap, sourceWidth, sourceHeight, bytes)
      currentBytes += bytes

      val iterator = lru.entries.iterator()
      while (iterator.hasNext() && (lru.size > MAX_ENTRIES || currentBytes > maxBudgetBytes)) {
        val oldest = iterator.next()
        if (oldest.key == key) break
        iterator.remove()
        currentBytes = (currentBytes - oldest.value.byteCount).coerceAtLeast(0L)
        if (!oldest.value.bitmap.isRecycled) {
          evictedList = (evictedList ?: ArrayList(2)).apply { add(oldest.value.bitmap) }
        }
      }
    }

    evictedList?.forEach { evicted ->
      PageBitmapRecycler.scheduleRecycle(evicted)
    }
    return true
  }

  fun clear() {
    val toRecycle: List<Bitmap>
    synchronized(lock) {
      if (lru.isEmpty()) return
      toRecycle = ArrayList<Bitmap>(lru.size).apply {
        for (entry in lru.values) {
          if (!entry.bitmap.isRecycled) {
            add(entry.bitmap)
          }
        }
      }
      lru.clear()
      currentBytes = 0L
    }
    for (i in 0 until toRecycle.size) {
      PageBitmapRecycler.scheduleRecycle(toRecycle[i])
    }
  }

  private fun estimateByteCount(bitmap: Bitmap): Long {
    val allocation = runCatching { bitmap.allocationByteCount.toLong() }.getOrDefault(0L)
    if (allocation > 0L) return allocation
    val w = bitmap.width.toLong()
    val h = bitmap.height.toLong()
    return if (w > 0L && h > 0L) w * h * 4L else 0L
  }

  @VisibleForTesting
  internal fun sizeForTest(): Int = synchronized(lock) { lru.size }

  @VisibleForTesting
  internal fun byteCountForTest(): Long = synchronized(lock) { currentBytes }
}
