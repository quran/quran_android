package com.quran.page.common.ribbon

import android.content.Context
import android.view.View

/** The ribbon hanging beside the fold of a page that has reading bookmarks of its own. */
interface PageRibbon {
  /** Goes on top of the whole page. */
  val view: View

  /** Nothing is drawn until this is known. */
  var space: PageRibbonSpace?
  var isNightMode: Boolean
}

fun interface PageRibbonFactory {
  /** [onMoveLabel] gets how many pixels the label on the fold side has to move over for the ribbon. */
  fun create(context: Context, page: Int, onMoveLabel: (Int) -> Unit): PageRibbon
}

/** The room a page has for its ribbon, in pixels from the fold and from the top of the page. */
data class PageRibbonSpace(
  val isFoldOnLeft: Boolean,
  val hasFacingPage: Boolean,
  /** Between the fold and the text. */
  val margin: Int,
  /** Null when no label can be in the way. */
  val labelStart: Int?,
  val labelTop: Int,
  val textTop: Int
)
