package com.quran.labs.androidquran.hybrid.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.util.LruCache
import android.view.View
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import com.quran.labs.androidquran.common.ui.core.BitmapPoolTrimRegistry
import com.quran.labs.androidquran.util.QuranUtils
import kotlin.math.min

/**
 * Pure Canvas View rendering the iconic 8-point rotated-square Rub' al-Hizb medallion
 * with localized Arabic-Indic numeral inside using Color 2 (`editorialAccent`) tokens.
 *
 * Pre-caches the static 8-point rotated-square medallion frame as a small shared
 * `(sidePx, fillColor, borderColor, strokeWidth)` [Bitmap] (~23 KB at 38dp xhdpi) across all
 * index/search cards so scrolling avoids per-frame 45-degree rotated stroked RRect path rendering
 * on mobile GPUs while keeping exact vector parity.
 */
class RubElHizbView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null,
  defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

  private var number: Int = 0
  private var formattedNumber: String = ""
  @ColorInt private var medallionFillColor: Int = ColorUtils.setAlphaComponent(0xFF9B6D22.toInt(), 33)
  @ColorInt private var medallionBorderColor: Int = 0xFF9B6D22.toInt()
  @ColorInt private var numeralColor: Int = 0xFF9B6D22.toInt()
  private var preferredSizePx: Int = HybridViewTokens.dp(context, 40f)

  private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.FILL
    color = medallionFillColor
  }
  private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    style = Paint.Style.STROKE
    strokeWidth = HybridViewTokens.dpF(context, 1.35f)
    color = medallionBorderColor
  }
  private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    textAlign = Paint.Align.CENTER
    typeface = BOLD_TYPEFACE
    color = numeralColor
  }
  private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

  private val squareRect = RectF()
  private val fontMetrics = Paint.FontMetrics()
  private var cachedFrameBitmap: Bitmap? = null
  private var cachedFrameSidePx: Int = -1
  private var cachedFrameFillColor: Int = 0
  private var cachedFrameBorderColor: Int = 0
  private var cachedTextSidePx: Int = -1
  private var cachedDigitCount: Int = -1
  private var cachedBaselineOffset: Float = 0f

  internal val medallionFillColorForTest: Int get() = medallionFillColor
  internal val medallionBorderColorForTest: Int get() = medallionBorderColor
  internal val numeralColorForTest: Int get() = numeralColor
  internal val strokeWidthPxForTest: Float get() = strokePaint.strokeWidth

  fun setSizeDp(sizeDp: Float) {
    val newPx = HybridViewTokens.dp(context, sizeDp)
    if (preferredSizePx != newPx) {
      preferredSizePx = newPx
      requestLayout()
    }
  }

  fun setNumber(value: Int) {
    if (number != value) {
      number = value
      formattedNumber = QuranUtils.getLocalizedNumber(value)
      invalidate()
    }
  }

  fun applyPalette(palette: HybridViewPalette) {
    if (medallionFillColor != palette.medallionFill ||
      medallionBorderColor != palette.medallionBorder ||
      numeralColor != palette.editorialAccent
    ) {
      medallionFillColor = palette.medallionFill
      medallionBorderColor = palette.medallionBorder
      numeralColor = palette.editorialAccent
      fillPaint.color = medallionFillColor
      strokePaint.color = medallionBorderColor
      textPaint.color = numeralColor
      cachedFrameBitmap = null
      invalidate()
    }
  }

  override fun hasOverlappingRendering(): Boolean = false

  override fun onDetachedFromWindow() {
    cachedFrameBitmap = null
    super.onDetachedFromWindow()
  }

  override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
    val w = resolveSize(preferredSizePx, widthMeasureSpec)
    val h = resolveSize(preferredSizePx, heightMeasureSpec)
    val side = min(w, h)
    setMeasuredDimension(side, side)
  }

  override fun onDraw(canvas: Canvas) {
    super.onDraw(canvas)
    val sidePx = min(width, height)
    if (sidePx <= 0) return

    val cx = width * 0.5f
    val cy = height * 0.5f

    var frameBmp = cachedFrameBitmap
    if (frameBmp == null ||
      frameBmp.isRecycled ||
      cachedFrameSidePx != sidePx ||
      cachedFrameFillColor != medallionFillColor ||
      cachedFrameBorderColor != medallionBorderColor
    ) {
      frameBmp = getOrRenderFrameBitmap(
        sidePx = sidePx,
        fillColor = medallionFillColor,
        borderColor = medallionBorderColor,
        strokeWidthPx = strokePaint.strokeWidth
      )
      cachedFrameBitmap = frameBmp
      cachedFrameSidePx = sidePx
      cachedFrameFillColor = medallionFillColor
      cachedFrameBorderColor = medallionBorderColor
    }

    if (frameBmp != null && !frameBmp.isRecycled) {
      if (width == sidePx && height == sidePx) {
        canvas.drawBitmap(frameBmp, 0f, 0f, null)
      } else {
        canvas.drawBitmap(
          frameBmp,
          (width - sidePx) * 0.5f,
          (height - sidePx) * 0.5f,
          bitmapPaint
        )
      }
    } else {
      drawFrameDirect(canvas, cx, cy, sidePx.toFloat())
    }

    // Centered localized numeral in Color 2 (editorialAccent)
    if (formattedNumber.isNotEmpty()) {
      val digitCount = formattedNumber.length
      if (sidePx != cachedTextSidePx || digitCount != cachedDigitCount) {
        val sizeFactor = when {
          digitCount >= 3 -> 0.27f
          digitCount == 2 -> 0.30f
          else -> 0.33f
        }
        textPaint.textSize = sidePx * sizeFactor
        textPaint.getFontMetrics(fontMetrics)
        cachedBaselineOffset = -(fontMetrics.ascent + fontMetrics.descent) * 0.5f
        cachedTextSidePx = sidePx
        cachedDigitCount = digitCount
      }
      canvas.drawText(formattedNumber, cx, cy + cachedBaselineOffset, textPaint)
    }
  }

  private fun drawFrameDirect(canvas: Canvas, cx: Float, cy: Float, side: Float) {
    val squareSide = side * (26f / 40f)
    val halfSquare = squareSide * 0.5f
    val cornerRadius = side * (4f / 40f)
    squareRect.set(-halfSquare, -halfSquare, halfSquare, halfSquare)

    // Square 1 (0 degrees): soft Color-2 fill + 1.35dp Color-2 stroke
    canvas.save()
    canvas.translate(cx, cy)
    canvas.drawRoundRect(squareRect, cornerRadius, cornerRadius, fillPaint)
    canvas.drawRoundRect(squareRect, cornerRadius, cornerRadius, strokePaint)
    canvas.restore()

    // Square 2 (45 degrees): 1.35dp Color-2 stroke only (avoids double-alpha interior stacking)
    canvas.save()
    canvas.translate(cx, cy)
    canvas.rotate(45f)
    canvas.drawRoundRect(squareRect, cornerRadius, cornerRadius, strokePaint)
    canvas.restore()
  }

  private data class MedallionFrameKey(
    val sidePx: Int,
    @ColorInt val fillColor: Int,
    @ColorInt val borderColor: Int,
    val strokeWidthBits: Int
  )

  internal companion object {
    private const val MAX_CACHED_SIDE_PX = 160
    private val BOLD_TYPEFACE: Typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val frameBitmapCache = LruCache<MedallionFrameKey, Bitmap>(12)

    init {
      BitmapPoolTrimRegistry.register { clearMedallionFrameCache() }
    }

    fun clearMedallionFrameCache() {
      synchronized(frameBitmapCache) {
        frameBitmapCache.evictAll()
      }
    }

    /**
     * Pre-renders the shared 8-point medallion frame bitmap off the main thread during cold start
     * so Frame 1 of the Hub Index avoids UI-thread Canvas allocation and rotated RRect rasterization.
     */
    fun prewarmMedallionFrame(
      context: Context,
      palette: HybridViewPalette,
      sizeDp: Float = 38f
    ) {
      val sidePx = HybridViewTokens.dp(context, sizeDp)
      val strokeWidthPx = HybridViewTokens.dpF(context, 1.35f)
      getOrRenderFrameBitmap(
        sidePx = sidePx,
        fillColor = palette.medallionFill,
        borderColor = palette.medallionBorder,
        strokeWidthPx = strokeWidthPx
      )
    }

    internal fun medallionFrameCacheSizeForTest(): Int {
      return synchronized(frameBitmapCache) { frameBitmapCache.size() }
    }

    private fun getOrRenderFrameBitmap(
      sidePx: Int,
      @ColorInt fillColor: Int,
      @ColorInt borderColor: Int,
      strokeWidthPx: Float
    ): Bitmap? {
      if (sidePx <= 0 || sidePx > MAX_CACHED_SIDE_PX) return null
      val key = MedallionFrameKey(
        sidePx = sidePx,
        fillColor = fillColor,
        borderColor = borderColor,
        strokeWidthBits = strokeWidthPx.toBits()
      )
      synchronized(frameBitmapCache) {
        frameBitmapCache.get(key)?.takeIf { !it.isRecycled }?.let { return it }
      }
      val bmp = runCatching {
        Bitmap.createBitmap(sidePx, sidePx, Bitmap.Config.ARGB_8888)
      }.getOrNull() ?: return null

      val c = Canvas(bmp)
      val side = sidePx.toFloat()
      val center = side * 0.5f
      val squareSide = side * (26f / 40f)
      val halfSquare = squareSide * 0.5f
      val cornerRadius = side * (4f / 40f)
      val rect = RectF(-halfSquare, -halfSquare, halfSquare, halfSquare)
      val fPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = fillColor
      }
      val sPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        color = borderColor
      }

      c.save()
      c.translate(center, center)
      c.drawRoundRect(rect, cornerRadius, cornerRadius, fPaint)
      c.drawRoundRect(rect, cornerRadius, cornerRadius, sPaint)
      c.restore()

      c.save()
      c.translate(center, center)
      c.rotate(45f)
      c.drawRoundRect(rect, cornerRadius, cornerRadius, sPaint)
      c.restore()

      synchronized(frameBitmapCache) {
        val existing = frameBitmapCache.get(key)
        if (existing != null && !existing.isRecycled) {
          bmp.recycle()
          return existing
        }
        frameBitmapCache.put(key, bmp)
      }
      return bmp
    }
  }
}
