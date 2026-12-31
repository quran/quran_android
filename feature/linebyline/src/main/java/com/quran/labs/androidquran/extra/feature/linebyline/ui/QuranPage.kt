package com.quran.labs.androidquran.extra.feature.linebyline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.toSize
import com.quran.data.source.PageContentType
import com.quran.labs.androidquran.extra.feature.linebyline.model.LineModel
import com.quran.labs.androidquran.extra.feature.linebyline.model.PageInfo
import com.quran.labs.androidquran.extra.feature.linebyline.ui.modifier.pageGradient
import com.quran.mobile.linebyline.data.dao.AyahHighlight
import com.quran.mobile.linebyline.data.dao.AyahMarkerInfo
import com.quran.mobile.linebyline.data.dao.SuraHeader
import com.quran.mobile.linebyline.ui.renderer.composable.QuranLineLayout
import com.quran.mobile.linebyline.ui.renderer.composable.QuranPageLayout
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch

@Composable
fun QuranPage(
  pageInfo: PageInfo,
  pageContentType: PageContentType,
  isScrollable: Boolean,
  headerComposable: @Composable () -> Unit,
  footerComposable: @Composable () -> Unit,
  quranLineComposable: @Composable (LineModel) -> Unit,
  suraHeaderComposable: @Composable (SuraHeader) -> Unit,
  ayahMarkerInfoComposable: @Composable (AyahMarkerInfo) -> Unit,
  highlightComposable: @Composable (AyahHighlight, Color) -> Unit,
  readingBookmarkComposable: @Composable (AyahHighlight, ImmutableList<Color>) -> Unit,
  sidelinesComposable: @Composable () -> Unit,
  onTextPositioned: (labels: Rect, lines: Rect, pageWidth: Int) -> Unit,
  onScrolled: (Int) -> Unit,
  onPagePositioned: (Float, Float, Int, Int) -> Unit,
  onSelectionStart: (Float, Float) -> Unit,
  onSelectionModified: (Float, Float) -> Unit,
  onSelectionEnd: () -> Unit,
  modifier: Modifier = Modifier,
  isNightMode: Boolean = false,
  backgroundColor: Color? = null
) {
  val mod = if (backgroundColor != null) {
    modifier.background(backgroundColor)
  } else {
    val skip = pageInfo.skippedPageCount
    val target = skip % 2
    modifier.pageGradient(pageInfo.page % 2 == target)
  }

  val scrollState = rememberScrollState()
  val coroutineScope = rememberCoroutineScope()

  LaunchedEffect(key1 = pageInfo.targetScrollPosition) {
    if (pageInfo.targetScrollPosition >= 0 && pageInfo.targetScrollPosition != scrollState.value) {
      coroutineScope.launch {
        scrollState.animateScrollTo(pageInfo.targetScrollPosition)
      }
    }
  }

  // jumps and playback also move the scroll state of a page that can't scroll
  fun scrollY() = if (isScrollable) scrollState.value else 0
  LaunchedEffect(scrollState, isScrollable) {
    snapshotFlow { scrollY() }.collect { onScrolled(it) }
  }

  // where they are before any scrolling
  var labels by remember { mutableStateOf<Rect?>(null) }
  var lines by remember { mutableStateOf<Rect?>(null) }
  var pageWidth by remember { mutableIntStateOf(0) }
  fun LayoutCoordinates.boundsOnPage() =
    Rect(positionInRoot() + Offset(0f, scrollY().toFloat()), size.toSize())

  val ratio = (pageContentType as PageContentType.Line).ratio
  val allowLinesToOverlap = pageContentType.allowOverlapOfLines
  val labelBounds = labels
  val lineBounds = lines
  if (labelBounds != null && lineBounds != null && pageInfo.lineModels.isNotEmpty()) {
    LaunchedEffect(pageInfo.page, pageInfo.displaySettings, labelBounds, lineBounds, pageWidth) {
      onTextPositioned(labelBounds, lineBounds, pageWidth)
    }
  }

  Box(modifier = mod.fillMaxSize().onSizeChanged { pageWidth = it.width }) {
    QuranPageLayout(
      pageInfo.page,
      isScrollable = isScrollable,
      scrollState = scrollState,
      showSidelines = pageInfo.showSidelines,
      header = {
        Box(
          propagateMinConstraints = true,
          modifier = Modifier.onGloballyPositioned { labels = it.boundsOnPage() }
        ) {
          headerComposable()
        }
      },
      footer = footerComposable,
      sidelines = sidelinesComposable
    ) {
      Box {
        // highlights that act as a background are painted before the lines are drawn
        pageInfo.ayahHighlights
          .filter { it.highlightType.isUnderText }
          .forEach { highlightAyah ->
            val color = highlightAyah.highlightType.paintColor(isNightMode)
            highlightAyah.ayahHighlights.forEach { highlightComposable(it, color) }
          }

        pageInfo.readingBookmarks.forEach { readingBookmark ->
          val colors = readingBookmark.slots.map { it.paintColor(isNightMode) }.toImmutableList()
          readingBookmark.ayahHighlights.forEach { readingBookmarkComposable(it, colors) }
        }

        QuranLineLayout(
          lineHeightWidthRatio = ratio,
          allowLinesToOverlap = allowLinesToOverlap,
          modifier = Modifier
            .pointerInput(Unit) {
              detectDragGesturesAfterLongPress(
                onDragStart = { onSelectionStart(it.x, it.y) },
                onDragEnd = { onSelectionEnd() },
              ) { change, dragAmount ->
                change.consume()
                onSelectionModified(dragAmount.x, dragAmount.y)
              }
            }
            .onGloballyPositioned {
              lines = it.boundsOnPage()
              val position = it.positionInWindow()
              onPagePositioned(position.x, position.y, it.size.width, it.size.height)
            }
        ) {
          pageInfo.lineModels.forEach { lineInfo ->
            Box {
              val lineId = lineInfo.lineId
              quranLineComposable(lineInfo)

              // Sura Headers
              val suraHeaders = pageInfo.suraHeaders.filter { it.lineId == lineId }
              suraHeaders.forEach {
                suraHeaderComposable(it)
              }
            }
          }
        }

        // highlights and ayah markers all overlay the QuranLineLayout
        pageInfo.lineModels.forEach { lineInfo ->
          val lineId = lineInfo.lineId

          // Ayah Markers
          val markers = pageInfo.ayahMarkers.filter { it.lineId == lineId }
          markers.forEach {
            ayahMarkerInfoComposable(it)
          }

          // Highlights
          val highlights = pageInfo.ayahHighlights.filter { highlightAyah ->
            !highlightAyah.highlightType.isUnderText &&
                highlightAyah.ayahHighlights.any { it.lineId == lineId }
          }
          highlights.forEach { highlightAyah ->
            val color = highlightAyah.highlightType.paintColor(isNightMode)
            highlightAyah.ayahHighlights
              .filter { it.lineId == lineId }
              .forEach {
                highlightComposable(it, color)
              }
          }
        }
      }
    }
  }
}
