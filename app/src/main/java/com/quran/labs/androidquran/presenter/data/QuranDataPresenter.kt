package com.quran.labs.androidquran.presenter.data

import android.content.Context
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.core.os.UserManagerCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy.KEEP
import androidx.work.NetworkType.CONNECTED
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.quran.common.upgrade.LocalDataUpgrade
import com.quran.data.core.QuranInfo
import com.quran.data.di.AppCoroutineScope
import com.quran.data.di.AppScope
import com.quran.data.model.QuranDataStatus
import com.quran.data.source.PageContentType
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.QuranDataActivity
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.service.QuranDownloadService
import com.quran.labs.androidquran.util.QuranFileUtils
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.SettingsImpl
import com.quran.labs.androidquran.worker.AudioUpdateWorker
import com.quran.labs.androidquran.worker.MissingPageDownloadWorker
import com.quran.labs.androidquran.worker.PartialPageCheckingWorker
import com.quran.labs.androidquran.worker.WorkerConstants
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.Provider
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.util.concurrent.TimeUnit.DAYS
import java.util.concurrent.atomic.AtomicBoolean

@SingleIn(AppScope::class)
class QuranDataPresenter @Inject internal constructor(
  @ApplicationContext val appContext: Context,
  private val quranInfoProvider: Provider<QuranInfo>,
  private val quranScreenInfoProvider: Provider<QuranScreenInfo>,
  private val quranPageProvider: Provider<PageProvider>,
  private val quranFileUtilsProvider: Provider<QuranFileUtils>,
  private val localDataUpgrade: Provider<LocalDataUpgrade>,
  private val legacyBookmarksMigrator: Provider<LegacyBookmarksMigrator>,
  private val readerReadinessTracker: ReaderReadinessTracker,
  private val settingsImpl: SettingsImpl,
  private val appCoroutineScope: AppCoroutineScope
) : Presenter<QuranDataActivity> {

  private class CachedCheckResult(
    val pageType: String,
    val status: QuranDataStatus
  )

  private class InFlightPrefetch(
    val pageType: String,
    val deferred: CompletableDeferred<QuranDataStatus?>
  ) {
    @Volatile
    var completedStatus: QuranDataStatus? = null
  }

  private var activity: QuranDataActivity? = null
  @Volatile
  private var checkPagesJob: Job? = null
  @Volatile
  private var cachedResult: CachedCheckResult? = null
  @Volatile
  private var inFlightPrefetch: InFlightPrefetch? = null
  private val postCheckHousekeepingScheduled = AtomicBoolean(false)

  private val quranSettings = QuranSettings.getInstance(appContext)

  /**
   * Starts page readiness verification off the main thread during [QuranApplication.onCreate]
   * when storage/upgrade/migration preconditions are already satisfied, so [QuranDataActivity]
   * gets an instant in-memory cache hit without waiting on disk or RxJava startup.
   */
  @WorkerThread
  fun prefetchPagesIfReady() {
    if (checkPagesJob?.isActive == true ||
      quranSettings.isFreshInstall ||
      quranSettings.version != BuildConfig.VERSION_CODE ||
      !quranSettings.haveMigratedLegacyBookmarksToMobileSync() ||
      QuranDownloadService.isRunning()
    ) {
      return
    }
    if (quranSettings.appCustomLocation != quranSettings.defaultLocation) {
      return
    }
    val pageType = settingsImpl.currentPageType()
    val existing = cachedResult
    if (existing != null && existing.pageType == pageType) {
      return
    }
    if (inFlightPrefetch?.pageType == pageType) {
      return
    }

    val deferred = CompletableDeferred<QuranDataStatus?>()
    val prefetch = InFlightPrefetch(pageType, deferred)
    inFlightPrefetch = prefetch
    try {
      val fileUtils = quranFileUtilsProvider()
      if (fileUtils.getQuranBaseDirectory(appContext) == null) {
        deferred.complete(null)
        return
      }
      val pages = quranInfoProvider().numberOfPages
      val status = computePageCheckStatus(pages, pageType, fileUtils)
      if (status.havePages() && status.patchParam == null) {
        cachedResult = CachedCheckResult(pageType, status)
        readerReadinessTracker.markReady(pageType)
      }
      prefetch.completedStatus = status
      deferred.complete(status)
    } catch (t: Throwable) {
      Timber.w(t, "Prefetch page readiness check failed; falling back to activity check")
      deferred.complete(null)
    } finally {
      if (inFlightPrefetch === prefetch) {
        inFlightPrefetch = null
      }
    }
  }

  @UiThread
  fun checkPages() {
    val pageType = settingsImpl.currentPageType()

    // Fast synchronous in-memory hit when pages were already verified in this process
    // (including from Application.onCreate prefetch) and no download is active.
    val cached = cachedResult
    if (cached != null && cached.pageType == pageType && !QuranDownloadService.isRunning()) {
      readerReadinessTracker.markReady(pageType)
      scheduleDeferredPostCheckHousekeeping(cached.status)
      scheduleAudioUpdater()
      activity?.onPagesChecked(cached.status)
      return
    }

    // If Application.onCreate prefetch already completed with a valid ready result, consume synchronously.
    val activePrefetch = inFlightPrefetch
    if (activePrefetch != null &&
      activePrefetch.pageType == pageType &&
      !QuranDownloadService.isRunning()
    ) {
      val prefetchedStatus = activePrefetch.completedStatus
      if (prefetchedStatus != null && prefetchedStatus.havePages() && prefetchedStatus.patchParam == null) {
        cachedResult = CachedCheckResult(pageType, prefetchedStatus)
        readerReadinessTracker.markReady(pageType)
        scheduleDeferredPostCheckHousekeeping(prefetchedStatus)
        scheduleAudioUpdater()
        activity?.onPagesChecked(prefetchedStatus)
        return
      }
    }

    if (checkPagesJob?.isActive == true) {
      return
    }

    scheduleAudioUpdater()
    checkPagesJob = appCoroutineScope.launch(Dispatchers.IO) {
      try {
        val fileUtils = quranFileUtilsProvider()
        if (fileUtils.getQuranBaseDirectory(appContext) == null) {
          withContext(Dispatchers.Main.immediate) {
            checkPagesJob = null
            activity?.onStorageNotAvailable()
          }
          return@launch
        }

        if (!quranSettings.haveMigratedLegacyBookmarksToMobileSync()) {
          legacyBookmarksMigrator().migrateIfNeeded()
        }

        val currentPrefetch = inFlightPrefetch
        val prefetched = if (currentPrefetch != null && currentPrefetch.pageType == pageType) {
          currentPrefetch.deferred.await()
        } else {
          null
        }

        val status = prefetched ?: computePageCheckStatus(
          totalPages = quranInfoProvider().numberOfPages,
          pageType = pageType,
          fileUtils = fileUtils
        )

        if (status.havePages() && status.patchParam == null) {
          // only cache cases where no downloads are needed - otherwise, caching
          // is risky since after coming back to the app, the downloads could be
          // done, though the cached data suggests otherwise.
          cachedResult = CachedCheckResult(pageType, status)
          readerReadinessTracker.markReady(pageType)
        }
        scheduleDeferredPostCheckHousekeeping(status)

        withContext(Dispatchers.Main.immediate) {
          checkPagesJob = null
          activity?.onPagesChecked(status)
        }
      } catch (t: Throwable) {
        Timber.e(t, "Error checking Quran pages")
        withContext(Dispatchers.Main.immediate) {
          checkPagesJob = null
        }
      }
    }
  }

  @WorkerThread
  private fun computePageCheckStatus(
    totalPages: Int,
    pageType: String,
    fileUtils: QuranFileUtils
  ): QuranDataStatus {
    supportLegacyPages(totalPages, pageType, fileUtils)
    var status = actuallyCheckPages(totalPages, fileUtils)
    val upgrade = if (!status.havePages()) localDataUpgrade() else null
    if (upgrade != null) {
      status = upgrade.processData(status)
    }
    status = checkPatchStatus(status, fileUtils)
    if (status.patchParam != null) {
      status = (upgrade ?: localDataUpgrade()).processPatch(status)
    }
    return status
  }

  private fun scheduleDeferredPostCheckHousekeeping(status: QuranDataStatus) {
    if (postCheckHousekeepingScheduled.compareAndSet(false, true)) {
      appCoroutineScope.launch(Dispatchers.IO) {
        delay(POST_CHECK_HOUSEKEEPING_DELAY_MS)
        val fileUtils = quranFileUtilsProvider()
        fileUtils.hasArabicSearchDatabase()

        try {
          val quranHiddenDirectoryMarkerFile = ".q4a"
          File(appContext.noBackupFilesDir, quranHiddenDirectoryMarkerFile).delete()

          val baseDirectory = fileUtils.quranBaseDirectory
          File(baseDirectory, quranHiddenDirectoryMarkerFile).delete()
          val quranDirectoryMarkerFile = "q4a"
          File(baseDirectory, quranDirectoryMarkerFile).delete()
        } catch (e: Exception) {
          Timber.e(e)
        }
      }
    }

    if (status.havePages()) {
      scheduleDeferredPartialPageCheck()
    }
  }

  private fun scheduleAudioUpdater() {
    if (!audioUpdaterScheduled.compareAndSet(false, true)) {
      return
    }
    appCoroutineScope.launch(Dispatchers.IO) {
      delay(AUDIO_UPDATER_DELAY_MS)
      try {
        if (!UserManagerCompat.isUserUnlocked(appContext)) {
          audioUpdaterScheduled.set(false)
          return@launch
        }
        val audioUpdaterTaskConstraints = Constraints.Builder()
          .setRequiredNetworkType(CONNECTED)
          .build()

        // setup audio update task
        val updateAudioTask = PeriodicWorkRequestBuilder<AudioUpdateWorker>(7, DAYS)
          .setConstraints(audioUpdaterTaskConstraints)
          .build()

        // run audio update task once a week
        WorkManager.getInstance(appContext)
          .enqueueUniquePeriodicWork(
            Constants.AUDIO_UPDATE_UNIQUE_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            updateAudioTask
          )
      } catch (t: Throwable) {
        audioUpdaterScheduled.set(false)
        Timber.w(t, "Unable to schedule periodic audio update work")
      }
    }
  }

  fun imagesVersion() = quranPageProvider().getImageVersion()

  fun canProceedWithoutDownload() = quranPageProvider().getPageContentType() == PageContentType.Image

  fun fallbackToImageType() {
    val fallbackType = quranPageProvider().getFallbackPageType()
    if (fallbackType != null) {
      cachedResult = null
      quranSettings.pageType = fallbackType
    }
  }

  @WorkerThread
  private fun supportLegacyPages(
    totalPages: Int,
    pageType: String,
    fileUtils: QuranFileUtils
  ) {
    if (!quranSettings.haveDefaultImagesDirectory() && "madani" == pageType) {
      /* this code is only valid for the legacy madani pages.
       *
       * previously, we would send any screen widths greater than 1280
       * to get 1920 images. this was problematic for various reasons,
       * including:
       * a. a texture limit for the maximum size of a bitmap that could
       *    be loaded, which the 1920x3106 images exceeded on devices
       *    with the minimum 2048 height capacity.
       * b. slow to switch pages due to the massive size of the gl
       *    texture loaded by android.
       *
       * consequently, in this new version, we make anything above 1024
       * fallback to a 1260 bucket (height of 2038). this works around
       * both problems (much faster page flipping now too) with a very
       * minor loss in quality.
       *
       * this code checks and sees, if the user already has a complete
       * folder of 1920 images, in which case it sets that in the pref
       * so we load those instead of 1260s.
       */
      val fallback = fileUtils.getPotentialFallbackDirectory(totalPages)
      if (fallback != null) {
        Timber.d("setting fallback pages to %s", fallback)
        quranSettings.setDefaultImagesDirectory(fallback)
      } else {
        // stop doing this check every launch if the images don't exist.
        // since the method checks for the key being missing (and since
        // override parameter ignores the empty string), empty string is
        // fine here.
        quranSettings.setDefaultImagesDirectory("")
      }
    }
  }

  private fun scheduleDeferredPartialPageCheck() {
    val pageType = settingsImpl.currentPageType()
    if (quranSettings.didCheckPartialImages(pageType) || pageType.endsWith("lines")) {
      return
    }
    if (!partialCheckScheduled.compareAndSet(false, true)) {
      return
    }
    appCoroutineScope.launch(Dispatchers.IO) {
      delay(PARTIAL_CHECK_DEFER_MS)
      try {
        if (!quranSettings.didCheckPartialImages(pageType) &&
          UserManagerCompat.isUserUnlocked(appContext)
        ) {
          Timber.d("enqueuing deferred work for $pageType...")
          val checkTasksInputData = workDataOf(WorkerConstants.PAGE_TYPE to pageType)
          val checkPartialPagesTask = OneTimeWorkRequestBuilder<PartialPageCheckingWorker>()
            .setInputData(checkTasksInputData)
            .build()

          val missingPageTaskConstraints = Constraints.Builder()
            .setRequiredNetworkType(CONNECTED)
            .build()
          val missingPageDownloadTask = OneTimeWorkRequestBuilder<MissingPageDownloadWorker>()
            .setConstraints(missingPageTaskConstraints)
            .build()

          WorkManager.getInstance(appContext)
            .beginUniqueWork(
              "${WorkerConstants.CLEANUP_PREFIX}$pageType",
              KEEP,
              checkPartialPagesTask
            )
            .then(missingPageDownloadTask)
            .enqueue()
        }
      } catch (t: Throwable) {
        partialCheckScheduled.set(false)
        Timber.w(t, "Unable to schedule partial page check")
      }
    }
  }

  @WorkerThread
  private fun actuallyCheckPages(
    totalPages: Int,
    fileUtils: QuranFileUtils
  ): QuranDataStatus {
    val screenInfo = quranScreenInfoProvider()
    val width = screenInfo.widthParam
    val havePortrait = fileUtils.haveAllImages(width, totalPages, true)

    val tabletWidth = screenInfo.tabletWidthParam
    val needLandscapeImages = if (screenInfo.isDualPageMode && width != tabletWidth) {
      val haveLandscape = fileUtils.haveAllImages(tabletWidth, totalPages, true)
      Timber.d(
        "checkPages: have portrait images: %s, have landscape images: %s",
        if (havePortrait) "yes" else "no", if (haveLandscape) "yes" else "no"
      )
      !haveLandscape
    } else {
      // either not dual screen mode or the widths are the same
      Timber.d("checkPages: have all images: %s", if (havePortrait) "yes" else "no")
      false
    }

    return QuranDataStatus(width, tabletWidth, havePortrait, !needLandscapeImages, null, totalPages)
  }

  @WorkerThread
  private fun checkPatchStatus(
    quranDataStatus: QuranDataStatus,
    fileUtils: QuranFileUtils
  ): QuranDataStatus {
    // only need patches if we have all the pages
    if (quranDataStatus.havePages()) {
      val latestImagesVersion = quranPageProvider().getImageVersion()

      val width = quranDataStatus.portraitWidth
      val needPortraitPatch =
        !fileUtils.isVersion(width, latestImagesVersion)

      val tabletWidth = quranDataStatus.landscapeWidth
      if (width != tabletWidth) {
        val needLandscapePatch =
          !fileUtils.isVersion(tabletWidth, latestImagesVersion)
        if (needLandscapePatch) {
          return quranDataStatus.copy(patchParam = width + tabletWidth)
        }
      }

      if (needPortraitPatch) {
        return quranDataStatus.copy(patchParam = width)
      }
    }
    return quranDataStatus
  }

  override fun bind(activity: QuranDataActivity) {
    this.activity = activity
  }

  override fun unbind(activity: QuranDataActivity) {
    if (this.activity === activity) {
      this.activity = null
    }
  }

  private companion object {
    const val POST_CHECK_HOUSEKEEPING_DELAY_MS = 5000L
    const val AUDIO_UPDATER_DELAY_MS = 9000L
    const val PARTIAL_CHECK_DEFER_MS = 9000L
    val audioUpdaterScheduled = AtomicBoolean(false)
    val partialCheckScheduled = AtomicBoolean(false)
  }
}
