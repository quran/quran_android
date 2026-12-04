package com.quran.labs.androidquran.ui.fragment

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.graphics.RectF
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.doOnLayout
import androidx.fragment.app.Fragment
import com.quran.data.core.QuranInfo
import com.quran.data.model.SuraAyah
import com.quran.data.model.selection.AyahSelection
import com.quran.data.model.selection.selectionIndicator
import com.quran.data.model.selection.withSelectionIndicator
import com.quran.data.model.selection.withYScroll
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.presenter.quran.QuranPagePresenter
import com.quran.labs.androidquran.presenter.quran.QuranPageScreen
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahImageTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahScrollableImageTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerItem
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerPresenter
import com.quran.labs.androidquran.presenter.quran.ayahtracker.AyahTrackerPresenter.AyahInteractionHandler
import com.quran.labs.androidquran.ui.PagerActivity
import com.quran.labs.androidquran.ui.helpers.AyahSelectedListener
import com.quran.labs.androidquran.ui.helpers.AyahTracker
import com.quran.labs.androidquran.ui.helpers.HighlightTypes
import com.quran.labs.androidquran.ui.helpers.PageBitmapRecycler
import com.quran.labs.androidquran.ui.helpers.QuranPage
import com.quran.labs.androidquran.ui.helpers.ScaledPageBitmapDrawable
import com.quran.labs.androidquran.ui.util.PageController
import com.quran.labs.androidquran.util.QuranScreenInfo
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.view.HighlightingImageView
import com.quran.labs.androidquran.view.QuranImagePageLayout
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import com.quran.page.common.draw.ImageDrawHelper
import com.quran.reading.common.ReadingEventPresenter
import dev.zacsweers.metro.Inject
import timber.log.Timber

class QuranPageFragment : Fragment(), PageController, QuranPage, QuranPageScreen,
  AyahInteractionHandler {
  private var pageNumber = 0
  private var ayahTrackerItems: Array<AyahTrackerItem>? = null

  @Inject
  lateinit var quranInfo: QuranInfo

  @Inject
  lateinit var quranDisplayData: QuranDisplayData

  @Inject
  lateinit var quranSettings: QuranSettings

  @Inject
  lateinit var quranPagePresenter: QuranPagePresenter

  @Inject
  lateinit var ayahTrackerPresenter: AyahTrackerPresenter

  @Inject
  lateinit var quranScreenInfo: QuranScreenInfo

  @Inject
  lateinit var imageDrawHelpers: Set<@JvmSuppressWildcards ImageDrawHelper>

  @Inject
  lateinit var readingEventPresenter: ReadingEventPresenter

  private var imageView: HighlightingImageView? = null
  private var quranPageLayout: QuranImagePageLayout? = null
  private var pooledLayoutToRelease: QuranImagePageLayout? = null
  private var currentPageBitmap: Bitmap? = null
  private var currentPageSourceWidth = 0
  private var currentPageSourceHeight = 0
  private var ayahCoordinatesError = false
  private var isAyahTrackerBound = false
  private var isCoordinatesRequested = false
  private var isFragmentStarted = false
  private var deferredBindRunnable: Runnable? = null
  private val tempMatrix = Matrix()
  private val tempIvLocation = IntArray(2)
  private val tempRelLocation = IntArray(2)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
  }

  override fun onResume() {
    super.onResume()
    updateView()
  }

  override fun onCreateView(
    inflater: LayoutInflater,
    container: ViewGroup?,
    savedInstanceState: Bundle?
  ): View {
    val context = requireContext()
    val quranPageLayout = (activity as? PagerActivity)?.acquireImagePageLayout()
      ?: QuranImagePageLayout(context)
    quranPageLayout.setPageController(this, pageNumber, quranInfo.skip)
    this.quranPageLayout = quranPageLayout
    imageView = quranPageLayout.getImageView()
    return quranPageLayout
  }

  override fun updateView() {
    val quranPageLayout = quranPageLayout
    if (isAdded && quranPageLayout != null) {
      quranPageLayout.updateView(quranSettings)
      if (!quranSettings.highlightBookmarks()) {
        imageView?.unHighlight(HighlightTypes.BOOKMARK)
      }
      quranPagePresenter.refresh()
    }
  }

  override fun getAyahTracker(): AyahTracker {
    return ayahTrackerPresenter
  }

  override fun getAyahTrackerItems(): Array<AyahTrackerItem> {
    val trackerItems = ayahTrackerItems
    return if (trackerItems == null) {
      val imageView = imageView
      val quranPageLayout = quranPageLayout
      val height = quranScreenInfo.getHeight()
      if (imageView != null && quranPageLayout != null) {
        val items: Array<AyahTrackerItem> = arrayOf(
          if (quranPageLayout.canScroll()) {
            AyahScrollableImageTrackerItem(
              pageNumber,
              height,
              quranInfo,
              quranDisplayData,
              quranPageLayout,
              imageDrawHelpers,
              imageView
            )
          } else {
            AyahImageTrackerItem(
              pageNumber,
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
        emptyArray()
      }
    } else {
      trackerItems
    }
  }

  override fun onAttach(context: Context) {
    super.onAttach(context)

    pageNumber = arguments?.getInt(PAGE_NUMBER_EXTRA) ?: 1
    val pages = intArrayOf(pageNumber)
    (activity as PagerActivity).pagerActivityComponent
      .quranPageComponentFactory()
      .generate(pages)
      .inject(this)
  }

  override fun onStart() {
    super.onStart()
    isFragmentStarted = true
    isCoordinatesRequested = false
    val pagerActivity = activity as? PagerActivity
    val layout = quranPageLayout
    if (pagerActivity != null && layout != null) {
      quranPagePresenter.bindImagesOnly(this)
      deferredBindRunnable?.let { layout.removeCallbacks(it) }
      val runnable = Runnable {
        deferredBindRunnable = null
        if (isFragmentStarted && isAdded && quranPageLayout != null) {
          bindSecondaryIfNeeded()
        }
      }
      deferredBindRunnable = runnable
      if (pagerActivity.shouldDeferPageSecondaryBind(pageNumber)) {
        layout.postDelayed(runnable, OFFSCREEN_SECONDARY_BIND_DELAY_MS)
      } else {
        layout.post(runnable)
      }
    } else {
      quranPagePresenter.bind(this)
      isCoordinatesRequested = true
      isAyahTrackerBound = true
      ayahTrackerPresenter.bind(this)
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

  override fun onStop() {
    isFragmentStarted = false
    isCoordinatesRequested = false
    deferredBindRunnable?.let { quranPageLayout?.removeCallbacks(it) }
    deferredBindRunnable = null
    quranPagePresenter.unbind(this)
    if (isAyahTrackerBound) {
      isAyahTrackerBound = false
      ayahTrackerPresenter.unbind(this)
    }
    super.onStop()
  }

  fun cleanup() {
    Timber.d("cleaning up page %d", pageNumber)
    deferredBindRunnable?.let { quranPageLayout?.removeCallbacks(it) }
    deferredBindRunnable = null
    isCoordinatesRequested = false
    ayahTrackerItems = null
    imageView?.setImageDrawable(null)
    imageView = null
    val layoutToPool = quranPageLayout
    quranPageLayout = null
    if (layoutToPool != null) {
      layoutToPool.resetForReuse()
      pooledLayoutToRelease = layoutToPool
    }
    val bitmapToRecycle = currentPageBitmap
    val sourceWidth = currentPageSourceWidth
    val sourceHeight = currentPageSourceHeight
    currentPageBitmap = null
    currentPageSourceWidth = 0
    currentPageSourceHeight = 0
    if (bitmapToRecycle != null) {
      val hostActivity = activity
      val canReturnToCache = hostActivity != null &&
        !hostActivity.isFinishing &&
        !hostActivity.isDestroyed &&
        ::quranPagePresenter.isInitialized
      if (::quranPagePresenter.isInitialized) {
        quranPagePresenter.resetImageState()
      }
      val cached = canReturnToCache &&
        quranPagePresenter.releasePageBitmapToCache(
          pageNumber,
          bitmapToRecycle,
          sourceWidth,
          sourceHeight
        )
      if (!cached) {
        PageBitmapRecycler.scheduleRecycle(bitmapToRecycle)
      }
    }
  }

  override fun onDestroyView() {
    cleanup()
    super.onDestroyView()
  }

  override fun onDestroy() {
    val layoutToRelease = pooledLayoutToRelease
    pooledLayoutToRelease = null
    if (layoutToRelease != null && layoutToRelease.parent == null) {
      (activity as? PagerActivity)?.releaseImagePageLayout(layoutToRelease)
    }
    super.onDestroy()
  }

  override fun setPageCoordinates(pageCoordinates: PageCoordinates) {
    ayahTrackerPresenter.setPageBounds(pageCoordinates)
  }

  override fun setAyahCoordinatesData(ayahCoordinates: AyahCoordinates) {
    ayahTrackerPresenter.setAyahCoordinates(ayahCoordinates)
    ayahCoordinatesError = false
    notifyAyahSelectionCoordinatesIfNeeded()
  }

  fun getAyahOverlayRects(sura: Int, ayah: Int, relativeTo: View): List<RectF>? {
    val iv = imageView ?: return null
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
    if (!isAdded) return
    if (readingEventPresenter.currentAyahSelection() !is AyahSelection.None) {
      imageView?.doOnLayout {
        if (isAdded) {
          (activity as? PagerActivity)?.onPageAyahCoordinatesReady(pageNumber)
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
      val updatedIndicator =
        selectionIndicator.withYScroll(-y)
      val updatedSelection =
        selection.withSelectionIndicator(updatedIndicator)
      readingEventPresenter.onAyahSelection(updatedSelection)
    }
  }

  override fun setPageDownloadError(@StringRes errorMessage: Int) {
    quranPageLayout?.let {
      it.showError(errorMessage)
      it.setOnClickListener { _: View? -> ayahTrackerPresenter.onPressIgnoringSelectionState() }
    }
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
    val previousBitmap = currentPageBitmap
    val targetView = imageView
    if (targetView != null) {
      currentPageBitmap = pageBitmap
      currentPageSourceWidth = sourceWidth
      currentPageSourceHeight = sourceHeight
      targetView.setImageDrawable(
        ScaledPageBitmapDrawable.create(resources, pageBitmap, sourceWidth, sourceHeight)
      )
      if (previousBitmap != null && previousBitmap !== pageBitmap) {
        PageBitmapRecycler.scheduleRecycle(previousBitmap)
      }
      notifyAyahSelectionCoordinatesIfNeeded()
    } else {
      currentPageBitmap = null
      currentPageSourceWidth = 0
      currentPageSourceHeight = 0
      quranPagePresenter.resetImageState()
      PageBitmapRecycler.scheduleRecycle(previousBitmap)
      PageBitmapRecycler.scheduleRecycle(pageBitmap)
    }
  }

  override fun hidePageDownloadError() {
    quranPageLayout?.let {
      it.hideError()
      it.setOnClickListener(null)
      it.isClickable = false
    }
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
    if (!isVisible) return false
    if (!isAyahTrackerBound && isFragmentStarted && isAdded) {
      deferredBindRunnable?.let { quranPageLayout?.removeCallbacks(it) }
      deferredBindRunnable = null
      bindSecondaryIfNeeded()
    }
    return ayahTrackerPresenter.handleTouchEvent(
      requireActivity(), event, eventType,
      page, ayahCoordinatesError
    )
  }

  override fun handleLongPress(suraAyah: SuraAyah) {
    if (isVisible) {
      if (!isAyahTrackerBound && isFragmentStarted && isAdded) {
        deferredBindRunnable?.let { quranPageLayout?.removeCallbacks(it) }
        deferredBindRunnable = null
        bindSecondaryIfNeeded()
      }
      ayahTrackerPresenter.onLongPress(suraAyah)
    }
  }

  override fun endAyahMode() {
    if (isVisible) {
      if (!isAyahTrackerBound && isFragmentStarted && isAdded) {
        deferredBindRunnable?.let { quranPageLayout?.removeCallbacks(it) }
        deferredBindRunnable = null
        bindSecondaryIfNeeded()
      }
      ayahTrackerPresenter.endAyahMode()
    }
  }

  companion object {
    private const val PAGE_NUMBER_EXTRA = "pageNumber"
    private const val OFFSCREEN_SECONDARY_BIND_DELAY_MS = 64L

    fun newInstance(page: Int): QuranPageFragment {
      val f = QuranPageFragment()
      val args = Bundle()
      args.putInt(PAGE_NUMBER_EXTRA, page)
      f.setArguments(args)
      return f
    }
  }
}
