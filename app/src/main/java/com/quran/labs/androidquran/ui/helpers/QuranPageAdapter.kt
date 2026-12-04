package com.quran.labs.androidquran.ui.helpers

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import com.quran.data.core.QuranInfo
import com.quran.data.di.QuranReadingPageScope
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.selectionIndicator
import com.quran.data.model.selection.withSelectionIndicator
import com.quran.data.model.selection.withYScroll
import com.quran.labs.androidquran.common.ui.core.CleanablePageFragment
import com.quran.labs.androidquran.common.ui.core.PooledPageView
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.presenter.quran.QuranPagePresenter
import com.quran.labs.androidquran.presenter.quran.QuranPageScreen
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahImageTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahScrollableImageTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerPresenter
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerPresenter.AyahInteractionHandler
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.fragment.QuranPageFragment
import com.quran.labs.androidquran.ui.fragment.TabletFragment
import com.quran.labs.androidquran.ui.fragment.TranslationFragment
import com.quran.labs.androidquran.ui.util.PageController
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.view.QuranImagePageLayout
import com.quran.mobile.di.QuranReadingPageComponentProvider
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import com.quran.page.common.data.PageMode
import com.quran.page.common.draw.ImageDrawHelper
import com.quran.page.common.factory.PageViewFactory
import com.quran.reading.common.ReadingEventPresenter
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Inject
import timber.log.Timber

class QuranPageAdapter(
  fm: FragmentManager?,
  private val isDualPages: Boolean,
  var isShowingTranslation: Boolean,
  private val quranInfo: QuranInfo,
  private val isSplitScreen: Boolean,
  private val pageViewFactory: PageViewFactory? = null
) : FragmentStatePagerAdapter(fm, if (isDualPages) "dualPages" else "singlePage") {
  private var pageMode: PageMode = makePageMode()
  private val totalPages: Int = quranInfo.numberOfPagesConsideringSkipped
  private val totalPagesDual: Int = totalPages / 2 + (totalPages % 2)
  private val viewPool = ArrayDeque<View>(MAX_VIEW_POOL_SIZE)
  private val activeViews = LinkedHashMap<Int, View>(4)

  override fun shouldSaveFragmentHistory(): Boolean = false

  fun setTranslationMode() {
    if (!isShowingTranslation) {
      isShowingTranslation = true
      pageMode = makePageMode()
      notifyDataSetChanged()
      clearViewPool()
    }
  }

  fun setQuranMode() {
    if (isShowingTranslation) {
      isShowingTranslation = false
      pageMode = makePageMode()
      notifyDataSetChanged()
    }
  }

  private fun makePageMode(): PageMode {
    return if (isDualPages) {
      if (isShowingTranslation && isSplitScreen) {
        PageMode.DualScreenMode.Mix
      } else if (isShowingTranslation) {
        PageMode.DualScreenMode.Translation
      } else {
        PageMode.DualScreenMode.Arabic
      }
    } else {
      if (isShowingTranslation) {
        PageMode.SingleTranslationPage
      } else {
        PageMode.SingleArabicPage
      }
    }
  }

  override fun getItemPosition(currentItem: Any): Int {
    /** when the ViewPager gets a notifyDataSetChanged (or invalidated),
     * it goes through its set of saved views and runs this method on
     * each one to figure out whether or not it should remove the view
     * or not.  the default implementation returns POSITION_UNCHANGED,
     * which means that "this page is as is."
     *
     * as noted in http://stackoverflow.com/questions/7263291 in one
     * of the answers, if you're just updating your view (changing a
     * field's value, etc), this is highly inefficient (because you
     * recreate the view for nothing).
     *
     * in our case, however, this is the right thing to do since we
     * change the fragment completely when we notifyDataSetChanged.
     */
    return POSITION_NONE
  }

  override fun getCount(): Int {
    return if (isDualPagesVisible) {
      totalPagesDual
    } else {
      totalPages
    }
  }

  override fun getItem(position: Int): Fragment {
    val page = quranInfo.getPageFromPosition(position, isDualPagesVisible)
    Timber.d("getting page: %d, from position %d", page, position)
    return pageViewFactory?.providePage(page, pageMode) ?: when {
      isDualPages -> {
        TabletFragment.newInstance(
          page,
          if (isShowingTranslation) TabletFragment.Mode.TRANSLATION else TabletFragment.Mode.ARABIC,
          isSplitScreen
        )
      }
      isShowingTranslation -> {
        TranslationFragment.newInstance(page)
      }
      else -> {
        QuranPageFragment.newInstance(page)
      }
    }
  }

  override fun instantiateItem(container: ViewGroup, position: Int): Any {
    if (pageMode == PageMode.SingleArabicPage) {
      val page = quranInfo.getPageFromPosition(position, isDualPagesVisible)
      activeViews[position]?.let { existing ->
        if (existing.parent === container) {
          return existing
        }
      }
      if (pageViewFactory != null) {
        val pooled = if (viewPool.isNotEmpty()) viewPool.removeFirst() else null
        if (pooled != null) {
          if (pooled is PooledPageView) {
            pooled.rebindPage(page)
          }
          (pooled.parent as? ViewGroup)?.removeView(pooled)
          container.addView(pooled)
          activeViews[position] = pooled
          return pooled
        }
        val created = pageViewFactory.providePageView(container.context, page, pageMode)
        if (created != null) {
          container.addView(created)
          activeViews[position] = created
          return created
        }
      } else if (resolveComponentProvider(container.context) != null) {
        val pooled = if (viewPool.isNotEmpty()) viewPool.removeFirst() else null
        if (pooled is PooledQuranImagePageView) {
          pooled.rebindPage(page)
          (pooled.parent as? ViewGroup)?.removeView(pooled)
          container.addView(pooled)
          activeViews[position] = pooled
          return pooled
        }
        val created = PooledQuranImagePageView(container.context, page)
        if (created.isInjected()) {
          container.addView(created)
          activeViews[position] = created
          return created
        }
      }
    }
    return super.instantiateItem(container, position)
  }

  override fun setPrimaryItem(container: ViewGroup, position: Int, currentItem: Any) {
    if (currentItem is View) {
      (currentItem as? PooledQuranImagePageView)?.ensureSecondaryBoundIfAttached()
      return
    }
    super.setPrimaryItem(container, position, currentItem)
  }

  override fun isViewFromObject(view: View, currentItem: Any): Boolean {
    if (currentItem is View) {
      return view === currentItem
    }
    return super.isViewFromObject(view, currentItem)
  }

  override fun destroyItem(container: ViewGroup, position: Int, currentItem: Any) {
    if (currentItem is View) {
      if (activeViews[position] === currentItem) {
        activeViews.remove(position)
      }
      (currentItem as? PooledPageView)?.cleanup()
      container.removeView(currentItem)
      if (currentItem is PooledPageView &&
        pageMode == PageMode.SingleArabicPage &&
        viewPool.size < MAX_VIEW_POOL_SIZE
      ) {
        viewPool.addLast(currentItem)
      }
      return
    }
    val f = currentItem as Fragment
    Timber.d("destroying item: %d, %s", position, f)
    cleanupFragment(f)
    super.destroyItem(container, position, currentItem)
  }

  fun getActiveViewIfExists(position: Int): View? = activeViews[position]

  fun onHostStart() {
    activeViews.values.forEach { view ->
      (view as? PooledQuranImagePageView)?.onHostStart()
    }
  }

  fun onHostStop() {
    activeViews.values.forEach { view ->
      (view as? PooledQuranImagePageView)?.onHostStop()
    }
  }

  fun clearViewPool() {
    while (viewPool.isNotEmpty()) {
      val view = viewPool.removeFirst()
      (view as? PooledPageView)?.cleanup()
    }
    activeViews.values.forEach { view ->
      (view as? PooledPageView)?.cleanup()
    }
    activeViews.clear()
  }

  fun clearDetachedViewPool() {
    while (viewPool.isNotEmpty()) {
      val view = viewPool.removeFirst()
      (view as? PooledPageView)?.cleanup()
    }
  }

  fun invalidateActivePageViews() {
    activeViews.values.forEach { view ->
      view.invalidate()
      if (view is ViewGroup) {
        for (i in 0 until view.childCount) {
          view.getChildAt(i).invalidate()
        }
      }
    }
  }

  internal fun pooledViewCountForTest(): Int = viewPool.size

  internal fun activeViewForTest(position: Int): View? = activeViews[position]

  override fun cleanupFragment(f: Fragment) {
    if (f is QuranPageFragment) {
      f.cleanup()
    } else if (f is TabletFragment) {
      f.cleanup()
    } else if (f is CleanablePageFragment) {
      f.cleanup()
    }
  }

  private val isDualPagesVisible: Boolean
    get() = isDualPages && !(isSplitScreen && isShowingTranslation)

  private companion object {
    const val MAX_VIEW_POOL_SIZE = 3
  }
}

@ContributesTo(QuranReadingPageScope::class)
interface PooledQuranImagePageViewInjector {
  fun inject(view: PooledQuranImagePageView)
}

private tailrec fun resolveComponentProvider(context: Context): QuranReadingPageComponentProvider? {
  return context as? QuranReadingPageComponentProvider
    ?: if (context is ContextWrapper) {
      resolveComponentProvider(context.baseContext)
    } else {
      null
    }
}

private tailrec fun resolveHostActivity(context: Context): Activity? {
  return context as? Activity
    ?: if (context is ContextWrapper) {
      resolveHostActivity(context.baseContext)
    } else {
      null
    }
}

/**
 * Direct-View pooled implementation of a single-page Mushaf image page that eliminates
 * `FragmentStatePagerAdapter.commitNowAllowingStateLoss()` and per-flip Metro subcomponent
 * allocations on every page swipe, while preserving 100% of [QuranPageFragment] features
 * (night/sepia/OLED themes, bookmark/audio/selection highlights, multi-ayah long-press drag,
 * single/double tap, Floating Ayah Action Bar bounds, and landscape scrolling).
 */
class PooledQuranImagePageView(
  context: Context,
  initialPage: Int
) : QuranImagePageLayout(context),
  PooledPageView,
  PageController,
  QuranPage,
  QuranPageScreen,
  AyahInteractionHandler {

  private var currentPageNumber: Int = initialPage
  private var ayahTrackerItems: Array<AyahTrackerItem>? = null
  private val hostActivity: Activity? = resolveHostActivity(context)

  @Inject lateinit var quranInfo: QuranInfo
  @Inject lateinit var quranDisplayData: QuranDisplayData
  @Inject lateinit var quranSettings: QuranSettings
  @Inject lateinit var quranPagePresenter: QuranPagePresenter
  @Inject lateinit var ayahTrackerPresenter: AyahTrackerPresenter
  @Inject lateinit var quranScreenInfo: QuranScreenInfo
  @Inject lateinit var imageDrawHelpers: Set<@JvmSuppressWildcards ImageDrawHelper>
  @Inject lateinit var readingEventPresenter: ReadingEventPresenter

  private var currentPageBitmap: Bitmap? = null
  private var currentPageSourceWidth: Int = 0
  private var currentPageSourceHeight: Int = 0
  private var ayahCoordinatesError: Boolean = false
  private var isAyahTrackerBound: Boolean = false
  private var isCoordinatesRequested: Boolean = false
  private var isViewStarted: Boolean = false
  private var isCleanedUp: Boolean = false
  private var isHostStopped: Boolean = false
  private var deferredBindRunnable: Runnable? = null
  private val tempMatrix = Matrix()
  private val tempIvLocation = IntArray(2)
  private val tempRelLocation = IntArray(2)

  init {
    val provider = resolveComponentProvider(context)
    val component = provider?.provideQuranReadingPageComponent(initialPage)
    (component as? PooledQuranImagePageViewInjector)?.inject(this)
    if (::quranInfo.isInitialized) {
      setPageController(this, currentPageNumber, quranInfo.skip)
      updateView()
    }
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    if (!::quranPagePresenter.isInitialized) return
    isCleanedUp = false
    if (!isHostStopped) {
      updateView()
      startLoading()
    }
  }

  override fun onDetachedFromWindow() {
    if (!isCleanedUp) {
      cleanup()
    }
    super.onDetachedFromWindow()
  }

  fun onHostStart() {
    if (!::quranPagePresenter.isInitialized || isCleanedUp) return
    if (isHostStopped) {
      isHostStopped = false
      if (isAttachedToWindow) {
        startLoading()
      }
    }
  }

  fun onHostStop() {
    if (!::quranPagePresenter.isInitialized || isCleanedUp) return
    isHostStopped = true
    stopPresentersKeepingBitmap()
  }

  override fun rebindPage(page: Int) {
    if (!::quranPagePresenter.isInitialized) return
    if (currentPageNumber == page && !isCleanedUp && isViewStarted) {
      return
    }
    if (!isCleanedUp) {
      cleanup()
    }
    currentPageNumber = page
    isCleanedUp = false
    isHostStopped = false
    ayahCoordinatesError = false
    isCoordinatesRequested = false
    isAyahTrackerBound = false
    ayahTrackerItems = null
    quranPagePresenter.rebindPage(page)
    ayahTrackerPresenter.resetForRebind()
    setPageController(this, page, quranInfo.skip)
    updateView()
    if (isAttachedToWindow) {
      startLoading()
    }
  }

  private fun startLoading() {
    if (isViewStarted) return
    isViewStarted = true
    isCoordinatesRequested = false
    val existingBmp = currentPageBitmap
    if (existingBmp != null && existingBmp.isRecycled) {
      currentPageBitmap = null
      getImageView().setImageDrawable(null)
      quranPagePresenter.resetImageState()
    }
    val pagerActivity = hostActivity as? PagerActivity
    quranPagePresenter.bindImagesOnly(this)
    deferredBindRunnable?.let { removeCallbacks(it) }
    val hasActiveSelection = readingEventPresenter.currentAyahSelection() !is AyahSelection.None
    if (pagerActivity != null) {
      val shouldDefer = pagerActivity.shouldDeferPageSecondaryBind(currentPageNumber)
      if (!shouldDefer && hasActiveSelection) {
        deferredBindRunnable = null
        bindSecondaryIfNeeded()
      } else {
        val runnable = Runnable {
          deferredBindRunnable = null
          if (isViewStarted && !isCleanedUp && isAttachedToWindow) {
            bindSecondaryIfNeeded()
          }
        }
        deferredBindRunnable = runnable
        if (shouldDefer) {
          postDelayed(runnable, OFFSCREEN_SECONDARY_BIND_DELAY_MS)
        } else {
          post(runnable)
        }
      }
    } else {
      bindSecondaryIfNeeded()
    }
  }

  private fun bindSecondaryIfNeeded() {
    if (!isCoordinatesRequested) {
      isCoordinatesRequested = true
      quranPagePresenter.loadCoordinates()
    }
    if (!isAyahTrackerBound) {
      isAyahTrackerBound = true
      ayahTrackerPresenter.bind(this)
    }
  }

  internal fun ensureSecondaryBoundIfAttached() {
    ensureSecondaryBound()
  }

  private fun ensureSecondaryBound() {
    if (!isAyahTrackerBound && isViewStarted && !isCleanedUp && isAttachedToWindow) {
      deferredBindRunnable?.let { removeCallbacks(it) }
      deferredBindRunnable = null
      bindSecondaryIfNeeded()
    }
  }

  private fun stopPresentersKeepingBitmap() {
    isViewStarted = false
    isCoordinatesRequested = false
    deferredBindRunnable?.let { removeCallbacks(it) }
    deferredBindRunnable = null
    quranPagePresenter.unbind(this)
    if (isAyahTrackerBound) {
      isAyahTrackerBound = false
      ayahTrackerPresenter.unbind(this)
    }
  }

  override fun cleanup() {
    if (isCleanedUp) return
    Timber.d("cleaning up pooled page %d", currentPageNumber)
    isCleanedUp = true
    isHostStopped = false
    if (::quranPagePresenter.isInitialized) {
      stopPresentersKeepingBitmap()
      ayahTrackerPresenter.resetForRebind()
    } else {
      deferredBindRunnable?.let { removeCallbacks(it) }
      deferredBindRunnable = null
    }
    ayahTrackerItems = null
    ayahCoordinatesError = false
    resetForReuse()

    val bitmapToRecycle = currentPageBitmap
    val sourceWidth = currentPageSourceWidth
    val sourceHeight = currentPageSourceHeight
    currentPageBitmap = null
    currentPageSourceWidth = 0
    currentPageSourceHeight = 0
    if (bitmapToRecycle != null) {
      val activity = hostActivity
      val canReturnToCache = activity != null &&
        !activity.isFinishing &&
        !activity.isDestroyed &&
        ::quranPagePresenter.isInitialized
      if (::quranPagePresenter.isInitialized) {
        quranPagePresenter.resetImageState()
      }
      val cached = canReturnToCache &&
        quranPagePresenter.releasePageBitmapToCache(
          currentPageNumber,
          bitmapToRecycle,
          sourceWidth,
          sourceHeight
        )
      if (!cached) {
        PageBitmapRecycler.scheduleRecycle(bitmapToRecycle)
      }
    }
  }

  override fun updateView() {
    if (isCleanedUp || !::quranSettings.isInitialized) return
    updateView(quranSettings)
    if (!quranSettings.highlightBookmarks()) {
      getImageView().unHighlight(HighlightTypes.BOOKMARK)
    }
    if (::quranPagePresenter.isInitialized) {
      quranPagePresenter.refresh()
    }
  }

  override fun getAyahTracker(): AyahTracker {
    ensureSecondaryBound()
    return ayahTrackerPresenter
  }

  override fun getAyahTrackerItems(): Array<AyahTrackerItem> {
    val trackerItems = ayahTrackerItems
    return if (trackerItems == null) {
      val imageView = getImageView()
      val height = quranScreenInfo.getHeight()
      val items: Array<AyahTrackerItem> = arrayOf(
        if (canScroll()) {
          AyahScrollableImageTrackerItem(
            currentPageNumber,
            height,
            quranInfo,
            quranDisplayData,
            this,
            imageDrawHelpers,
            imageView
          )
        } else {
          AyahImageTrackerItem(
            currentPageNumber,
            quranInfo,
            quranDisplayData,
            false,
            imageDrawHelpers,
            imageView
          )
        }
      )
      ayahTrackerItems = items
      items
    } else {
      trackerItems
    }
  }

  override fun setPageCoordinates(pageCoordinates: PageCoordinates) {
    if (isCleanedUp || pageCoordinates.page != currentPageNumber) return
    ayahTrackerPresenter.setPageBounds(pageCoordinates)
  }

  override fun setAyahCoordinatesData(ayahCoordinates: AyahCoordinates) {
    if (isCleanedUp || ayahCoordinates.page != currentPageNumber) return
    ayahTrackerPresenter.setAyahCoordinates(ayahCoordinates)
    ayahCoordinatesError = false
    notifyAyahSelectionCoordinatesIfNeeded()
  }

  fun getAyahOverlayRects(sura: Int, ayah: Int, relativeTo: View): List<RectF>? {
    if (isCleanedUp) return null
    val iv = getImageView()
    if (iv.width <= 0 || iv.height <= 0 || iv.drawable == null) {
      return null
    }
    val trackerItem = ayahTrackerItems?.firstOrNull() as? AyahImageTrackerItem ?: return null
    val bounds = trackerItem.coordinates?.get("$sura:$ayah") ?: return null
    if (bounds.isEmpty()) {
      return null
    }

    tempMatrix.set(iv.imageMatrix)
    iv.getLocationInWindow(tempIvLocation)
    relativeTo.getLocationInWindow(tempRelLocation)
    val offsetX = iv.paddingLeft.toFloat() + (tempIvLocation[0] - tempRelLocation[0]).toFloat()
    val offsetY = iv.paddingTop.toFloat() + (tempIvLocation[1] - tempRelLocation[1]).toFloat()

    return bounds.map { ayahBound ->
      RectF().apply {
        tempMatrix.mapRect(this, ayahBound.bounds)
        offset(offsetX, offsetY)
      }
    }
  }

  private fun notifyAyahSelectionCoordinatesIfNeeded() {
    if (isCleanedUp || !isAttachedToWindow) return
    if (readingEventPresenter.currentAyahSelection() !is AyahSelection.None) {
      val pageForCallback = currentPageNumber
      getImageView().doOnLayout {
        if (!isCleanedUp && isAttachedToWindow && currentPageNumber == pageForCallback) {
          (hostActivity as? PagerActivity)?.onPageAyahCoordinatesReady(pageForCallback)
        }
      }
    }
  }

  override fun setAyahCoordinatesError() {
    ayahCoordinatesError = true
  }

  override fun onScrollChanged(y: Float) {
    val selection = readingEventPresenter.currentAyahSelection()
    if (selection !is AyahSelection.None) {
      val selectionIndicator = selection.selectionIndicator()
      val updatedIndicator = selectionIndicator.withYScroll(-y)
      val updatedSelection = selection.withSelectionIndicator(updatedIndicator)
      readingEventPresenter.onAyahSelection(updatedSelection)
    }
  }

  override fun setPageDownloadError(@StringRes errorMessage: Int) {
    if (isCleanedUp) return
    showError(errorMessage)
    setOnClickListener { ayahTrackerPresenter.onPressIgnoringSelectionState() }
  }

  override fun setPageBitmap(page: Int, pageBitmap: Bitmap) {
    setPageBitmap(page, pageBitmap, pageBitmap.width, pageBitmap.height)
  }

  override fun setPageBitmap(
    page: Int,
    pageBitmap: Bitmap,
    sourceWidth: Int,
    sourceHeight: Int
  ) {
    if (isCleanedUp || page != currentPageNumber) {
      if (currentPageBitmap !== pageBitmap) {
        PageBitmapRecycler.scheduleRecycle(pageBitmap)
      }
      return
    }
    val previousBitmap = currentPageBitmap
    currentPageBitmap = pageBitmap
    currentPageSourceWidth = sourceWidth
    currentPageSourceHeight = sourceHeight
    getImageView().setImageDrawable(
      ScaledPageBitmapDrawable.create(resources, pageBitmap, sourceWidth, sourceHeight)
    )
    if (previousBitmap != null && previousBitmap !== pageBitmap) {
      PageBitmapRecycler.scheduleRecycle(previousBitmap)
    }
    notifyAyahSelectionCoordinatesIfNeeded()
  }

  override fun hidePageDownloadError() {
    hideError()
    setOnClickListener(null)
    isClickable = false
  }

  override fun handleRetryClicked() {
    hidePageDownloadError()
    quranPagePresenter.downloadImages()
  }

  override fun handleTouchEvent(
    event: MotionEvent,
    eventType: AyahSelectedListener.EventType,
    page: Int
  ): Boolean {
    val activity = hostActivity ?: return false
    if (!isAttachedToWindow || isCleanedUp) return false
    ensureSecondaryBound()
    return ayahTrackerPresenter.handleTouchEvent(
      activity,
      event,
      eventType,
      page,
      ayahCoordinatesError
    )
  }

  override fun handleLongPress(suraAyah: SuraAyah) {
    if (isAttachedToWindow && !isCleanedUp) {
      ensureSecondaryBound()
      ayahTrackerPresenter.onLongPress(suraAyah)
    }
  }

  override fun endAyahMode() {
    if (isAttachedToWindow && !isCleanedUp) {
      ensureSecondaryBound()
      ayahTrackerPresenter.endAyahMode()
    }
  }

  internal fun isInjected(): Boolean = ::quranPagePresenter.isInitialized

  internal fun currentPageForTest(): Int = currentPageNumber

  private companion object {
    const val OFFSCREEN_SECONDARY_BIND_DELAY_MS = 64L
  }
}
