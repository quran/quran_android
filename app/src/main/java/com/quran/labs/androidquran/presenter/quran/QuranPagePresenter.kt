package com.quran.labs.androidquran.presenter.quran

import android.graphics.Bitmap
import android.os.Looper
import com.quran.data.core.QuranInfo
import com.quran.data.di.QuranPageScope
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.common.Response
import com.quran.labs.androidquran.model.quran.CoordinatesModelInterface
import com.quran.labs.androidquran.presenter.Presenter
import com.quran.labs.androidquran.ui.helpers.QuranPageLoader
import com.quran.labs.androidquran.ui.helpers.QuranPageLoaderInterface
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.page.common.data.AyahCoordinates
import com.quran.page.common.data.PageCoordinates
import dev.zacsweers.metro.Inject
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.core.Observable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import io.reactivex.rxjava3.observers.DisposableObserver
import java.util.concurrent.TimeUnit

@QuranPageScope
class QuranPagePresenter @Inject constructor(
  private val coordinatesModel: CoordinatesModelInterface,
  private val quranSettings: QuranSettings,
  private val quranPageLoader: QuranPageLoaderInterface,
  private val quranInfo: QuranInfo,
  pages: IntArray,
) : Presenter<QuranPageScreen> {

  private val compositeDisposable: CompositeDisposable = CompositeDisposable()
  private var activePages: IntArray = pages

  private var screen: QuranPageScreen? = null
  private var encounteredError = false
  private var didDownloadImages = false

  override fun bind(screen: QuranPageScreen) {
    bindImagesOnly(screen)
    loadCoordinates()
  }

  fun bindImagesOnly(screen: QuranPageScreen) {
    this.screen = screen
    if (!didDownloadImages) {
      downloadImages()
    }
  }

  fun loadCoordinates() {
    if (screen != null) {
      getPageCoordinates(activePages)
    }
  }

  override fun unbind(screen: QuranPageScreen) {
    this.screen = null
    compositeDisposable.clear()
  }

  /**
   * Rebinds this presenter to a new single page inside a pooled page view without allocating a
   * fresh presenter or DI subcomponent.
   */
  fun rebindPage(page: Int) {
    compositeDisposable.clear()
    activePages = intArrayOf(page)
    didDownloadImages = false
    encounteredError = false
  }

  private fun getPageCoordinates(pages: IntArray) {
    compositeDisposable.add(
      coordinatesModel.getPageCoordinates(quranSettings.shouldOverlayPageInfo(), *pages)
        .observeOn(AndroidSchedulers.mainThread())
        .subscribeWith(object : DisposableObserver<PageCoordinates>() {
          override fun onNext(pageCoordinates: PageCoordinates) {
            screen?.setPageCoordinates(pageCoordinates)
          }

          override fun onError(e: Throwable) {
            encounteredError = true
            screen?.setAyahCoordinatesError()
          }

          override fun onComplete() {
            getAyahCoordinates(pages)
          }
        })
    )
  }

  private fun getAyahCoordinates(pages: IntArray) {
    val coordsObservable = if (pages.size == 1) {
      coordinatesModel.getAyahCoordinates(pages[0])
    } else {
      Observable.fromArray(*pages.toTypedArray())
        .flatMap { coordinatesModel.getAyahCoordinates(it) }
    }
    compositeDisposable.add(
      Completable.timer(AYAH_COORDINATES_DELAY_MS, TimeUnit.MILLISECONDS)
        .andThen(coordsObservable)
        .observeOn(AndroidSchedulers.mainThread())
        .subscribeWith(object : DisposableObserver<AyahCoordinates>() {
          override fun onNext(coordinates: AyahCoordinates) {
            screen?.setAyahCoordinatesData(coordinates)
          }

          override fun onError(e: Throwable) {}

          override fun onComplete() {}
        })
    )
  }

  fun downloadImages() {
    screen?.hidePageDownloadError()
    // drop empty pages - this happens in Shemerly, for example, where there are an odd number of
    // pages. in dual page mode, we have an empty page at the end, so we don't want to try to load
    // the empty page.
    val currentPages = activePages
    val actualPages = if (currentPages.size == 1) {
      if (quranInfo.isValidPage(currentPages[0])) arrayOf(currentPages[0]) else emptyArray()
    } else {
      currentPages.filter { quranInfo.isValidPage(it) }.toTypedArray()
    }
    if (actualPages.isEmpty()) {
      return
    }
    if (actualPages.size == 1 &&
      Looper.myLooper() == Looper.getMainLooper() &&
      quranPageLoader is QuranPageLoader
    ) {
      val cached = quranPageLoader.takeCachedPageSync(actualPages[0])
      val cachedBitmap = cached?.bitmap
      if (cached != null && cachedBitmap != null) {
        didDownloadImages = true
        screen?.setPageBitmap(
          cached.pageNumber,
          cachedBitmap,
          cached.sourceWidth,
          cached.sourceHeight
        )
        return
      }
    }
    compositeDisposable.add(
      quranPageLoader.loadPages(actualPages)
        .observeOn(AndroidSchedulers.mainThread())
        .subscribeWith(object : DisposableObserver<Response>() {
          override fun onNext(response: Response) {
            screen?.let { pageScreen ->
              val bitmap = response.bitmap
              if (bitmap != null) {
                didDownloadImages = true
                pageScreen.setPageBitmap(
                  response.pageNumber,
                  bitmap,
                  response.sourceWidth,
                  response.sourceHeight
                )
              } else {
                didDownloadImages = false
                val errorRes: Int = when (response.errorCode) {
                    Response.ERROR_SD_CARD_NOT_FOUND -> R.string.sdcard_error
                    Response.ERROR_NO_INTERNET, Response.ERROR_DOWNLOADING_ERROR -> R.string.download_error_network
                    else -> R.string.download_error_general
                  }
                pageScreen.setPageDownloadError(errorRes)
              }
            }
          }

          override fun onError(e: Throwable) {}

          override fun onComplete() {}
        })
    )
  }

  internal fun releasePageBitmapToCache(
    page: Int,
    bitmap: Bitmap,
    sourceWidth: Int,
    sourceHeight: Int
  ): Boolean {
    return (quranPageLoader as? QuranPageLoader)
      ?.releasePageBitmapToCache(page, bitmap, sourceWidth, sourceHeight)
      ?: false
  }

  fun resetImageState() {
    didDownloadImages = false
  }

  fun refresh() {
    if (encounteredError) {
      encounteredError = false
      getPageCoordinates(activePages)
    }
  }

  companion object {
    internal const val AYAH_COORDINATES_DELAY_MS = 150L
  }
}
