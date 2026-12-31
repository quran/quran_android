package com.quran.labs.androidquran.view

import android.content.Context
import android.view.View
import com.quran.page.common.ribbon.PageRibbonFactory

class QuranCustomImagePageLayout(
  context: Context,
  private val wrappedView: View
) : QuranPageLayout(context) {

  init {
    isFullWidth = true
    initialize()
  }

  override fun generateContentView(context: Context, isLandscape: Boolean): View {
    return wrappedView
  }

  override fun shouldWrapWithScrollView(): Boolean = false

  // these pages bring their own
  override fun setRibbon(factory: PageRibbonFactory, hasFacingPage: Boolean) = Unit
}
