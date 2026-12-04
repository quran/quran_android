package com.quran.labs.androidquran.view;

import static com.quran.data.model.highlight.HighlightType.Mode.BACKGROUND;
import static com.quran.data.model.highlight.HighlightType.Mode.COLOR;
import static com.quran.data.model.highlight.HighlightType.Mode.HIDE;
import static com.quran.data.model.highlight.HighlightType.Mode.HIGHLIGHT;
import static com.quran.data.model.highlight.HighlightType.Mode.UNDERLAY;
import static com.quran.data.model.highlight.HighlightType.Mode.UNDERLINE;

import android.animation.Animator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Paint.Align;
import android.graphics.Paint.FontMetrics;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;

import androidx.annotation.ColorInt;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.appcompat.widget.AppCompatImageView;
import androidx.core.content.ContextCompat;
import androidx.core.view.DisplayCutoutCompat;
import androidx.core.view.ViewCompat;

import com.quran.data.model.highlight.HighlightType;
import com.quran.labs.androidquran.R;
import com.quran.labs.androidquran.data.Constants;
import com.quran.labs.androidquran.ui.helpers.AyahHighlight;
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.SingleAyahHighlight;
import com.quran.labs.androidquran.ui.helpers.AyahHighlight.TransitionAyahHighlight;
import com.quran.labs.androidquran.ui.helpers.HighlightAnimationConfig;
import com.quran.labs.androidquran.ui.helpers.HighlightTypes;
import com.quran.page.common.data.AyahBounds;
import com.quran.page.common.data.AyahCoordinates;
import com.quran.page.common.data.PageCoordinates;
import com.quran.page.common.draw.ImageDrawHelper;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

import kotlin.Unit;

public class HighlightingImageView extends AppCompatImageView {
  // for debugging / visualizing glyph bounds:
  // when enabled, will draw bounds around each glyph to visualize the glyph bounds
  private static final boolean DEBUG_BOUNDS = false;

  private static ColorMatrixColorFilter cachedNightModeFilter;
  private static int cachedFilterTextBrightness = -1;
  private static int cachedFilterBgColor = 0;

  private static int cachedMetricsDensityDpi = -1;
  private static float cachedMetricsFontScale = -1f;
  private static int cachedMetricsNightMask = -1;
  private static int cachedOverlayTextColor;
  private static int cachedHeaderFooterSize;
  private static int cachedScrollableHeaderFooterSize;
  private static int cachedDualPageHeaderFooterSize;
  private static int cachedHeaderFooterFontSize;
  private static int cachedScrollableHeaderFooterFontSize;
  private static int cachedDualPageHeaderFooterFontSize;

  private int overlayTextColor;
  private int headerFooterSize;
  private int headerFooterFontSize;
  private int scrollableHeaderFooterSize;
  private int scrollableHeaderFooterFontSize;
  private int dualPageHeaderFooterSize;
  private int dualPageHeaderFooterFontSize;

  // Sorted map so we use highest priority highlighting when iterating
  private final SortedMap<HighlightType, Set<AyahHighlight>> currentHighlights = new TreeMap<>();

  private boolean isNightMode;
  private boolean isColorFilterOn;
  private int nightModeTextBrightness = Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS;
  private int nightModeBackgroundColor = Color.BLACK;
  private boolean isScrollable = false;
  private boolean suppressRequestLayout = false;

  // Params for drawing text
  private int fontSize;
  private OverlayParams overlayParams = null;
  private RectF pageBounds = null;
  private final RectF tempMappedRect = new RectF();
  private final FontMetrics tempFontMetrics = new FontMetrics();
  private boolean didDraw = false;
  private PageCoordinates pageCoordinates;
  private AyahCoordinates ayahCoordinates;
  private Map<AyahHighlight, List<AyahBounds>> highlightCoordinates;
  private Set<ImageDrawHelper> imageDrawHelpers;
  private ValueAnimator animator;

  private int topSafeOffset = 0;
  private int bottomSafeOffset = 0;
  private int horizontalSafeOffset = 0;
  private int verticalOffsetForScrolling = 0;

  // Lazily allocated on first highlight draw so unhighlighted Mushaf pages avoid 3x drawer
  // + EnumSet + HashMap + RectF allocations during ViewPager measure/page flips.
  private ImageDrawHelper underlayHighlightsDrawer;
  private ImageDrawHelper clippingHighlightsDrawer;
  private ImageDrawHelper highlightsDrawer;

  private final ImageDrawHelper glyphBoundsDebuggingDrawer = DEBUG_BOUNDS ?
      new GlyphBoundsDebuggingDrawer(() -> ayahCoordinates) : null;

  public HighlightingImageView(Context context) {
    this(context, null);
  }

  public HighlightingImageView(Context context, AttributeSet attrs) {
    super(context, attrs);
    final Resources res = context.getResources();
    final Configuration cfg = res.getConfiguration();
    final int densityDpi = res.getDisplayMetrics().densityDpi;
    final float fontScale = cfg.fontScale;
    final int nightMask = cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK;
    if (cachedMetricsDensityDpi != densityDpi ||
        cachedMetricsFontScale != fontScale ||
        cachedMetricsNightMask != nightMask) {
      cachedOverlayTextColor = ContextCompat.getColor(context, R.color.overlay_text_color);
      cachedHeaderFooterSize = res.getDimensionPixelSize(R.dimen.page_overlay_size);
      cachedScrollableHeaderFooterSize = res.getDimensionPixelSize(R.dimen.page_overlay_size_scrollable);
      cachedDualPageHeaderFooterSize = res.getDimensionPixelSize(R.dimen.page_overlay_size_dualPage);
      cachedHeaderFooterFontSize = res.getDimensionPixelSize(R.dimen.page_overlay_font_size);
      cachedScrollableHeaderFooterFontSize =
          res.getDimensionPixelSize(R.dimen.page_overlay_font_size_scrollable);
      cachedDualPageHeaderFooterFontSize =
          res.getDimensionPixelSize(R.dimen.page_overlay_font_size_dualPage);
      cachedMetricsDensityDpi = densityDpi;
      cachedMetricsFontScale = fontScale;
      cachedMetricsNightMask = nightMask;
    }
    overlayTextColor = cachedOverlayTextColor;
    headerFooterSize = cachedHeaderFooterSize;
    scrollableHeaderFooterSize = cachedScrollableHeaderFooterSize;
    dualPageHeaderFooterSize = cachedDualPageHeaderFooterSize;
    headerFooterFontSize = cachedHeaderFooterFontSize;
    scrollableHeaderFooterFontSize = cachedScrollableHeaderFooterFontSize;
    dualPageHeaderFooterFontSize = cachedDualPageHeaderFooterFontSize;

    ViewCompat.setOnApplyWindowInsetsListener(this, (view, insets) -> {
      final DisplayCutoutCompat cutout = insets.getDisplayCutout();
      if (cutout != null) {
        topSafeOffset = cutout.getSafeInsetTop();
        bottomSafeOffset = cutout.getSafeInsetBottom();
        horizontalSafeOffset = Math.max(cutout.getSafeInsetLeft(), cutout.getSafeInsetRight());
        setPaddingIfChanged(horizontalSafeOffset,
            topSafeOffset + verticalOffsetForScrolling,
            horizontalSafeOffset,
            bottomSafeOffset + verticalOffsetForScrolling);
      }
      return insets;
    });
  }

  private void ensureHighlightDrawers() {
    if (underlayHighlightsDrawer != null) {
      return;
    }
    underlayHighlightsDrawer = new HighlightsDrawer(
        () -> ayahCoordinates,
        this::getOrBuildHighlightCoordinates,
        () -> currentHighlights,
        c -> { super.onDraw(c); return Unit.INSTANCE; },
        () -> isNightMode,
        UNDERLAY, UNDERLINE
    );
    clippingHighlightsDrawer = new HighlightsDrawer(
        () -> ayahCoordinates,
        this::getOrBuildHighlightCoordinates,
        () -> currentHighlights,
        c -> { super.onDraw(c); return Unit.INSTANCE; },
        () -> isNightMode,
        COLOR, HIDE
    );
    highlightsDrawer = new HighlightsDrawer(
        () -> ayahCoordinates,
        this::getOrBuildHighlightCoordinates,
        () -> currentHighlights,
        c -> { super.onDraw(c); return null; },
        () -> isNightMode,
        HIGHLIGHT, BACKGROUND
    );
  }

  private void setPaddingIfChanged(int left, int top, int right, int bottom) {
    if (left != getPaddingLeft() || top != getPaddingTop() ||
        right != getPaddingRight() || bottom != getPaddingBottom()) {
      setPadding(left, top, right, bottom);
    }
  }

  @Override
  public void requestLayout() {
    if (suppressRequestLayout) {
      return;
    }
    super.requestLayout();
  }

  @VisibleForTesting
  boolean areHighlightDrawersInitializedForTest() {
    return underlayHighlightsDrawer != null;
  }

  @VisibleForTesting
  boolean isHighlightCoordinatesBuiltForTest() {
    return highlightCoordinates != null;
  }

  public boolean hasHighlights() {
    return !currentHighlights.isEmpty();
  }

  @VisibleForTesting
  @Nullable
  ValueAnimator getAnimator() {
    return animator;
  }

  @Override
  protected void onDetachedFromWindow() {
    if (animator != null) {
      animator.cancel();
      animator.removeAllUpdateListeners();
      animator.removeAllListeners();
      animator = null;
    }
    super.onDetachedFromWindow();
  }

  public void setIsScrollable(boolean scrollable, boolean landscape) {
    this.isScrollable = scrollable;
    int topBottom = scrollable ? scrollableHeaderFooterSize :
        landscape ? dualPageHeaderFooterSize : headerFooterSize;
    verticalOffsetForScrolling = topBottom;
    setPaddingIfChanged(horizontalSafeOffset,
        topBottom + topSafeOffset,
        horizontalSafeOffset,
        topBottom + bottomSafeOffset);
    fontSize = scrollable ? scrollableHeaderFooterFontSize :
        landscape ? dualPageHeaderFooterFontSize : headerFooterFontSize;
  }

  public void unHighlight(int surah, int ayah, HighlightType type) {
    unHighlight(surah, ayah, -1, type);
  }

  public void unHighlight(int surah, int ayah, int word, HighlightType type) {
    Set<AyahHighlight> highlights = currentHighlights.get(type);
    if (highlights != null && highlights.remove(new SingleAyahHighlight(surah, ayah, word))) {
      invalidate();
    }
  }

  public void highlightAyat(Set<String> ayahKeys, HighlightType type) {
    Set<AyahHighlight> highlights = currentHighlights.get(type);
    if (highlights == null) {
      highlights = new HashSet<>();
      currentHighlights.put(type, highlights);
    }
    highlights.addAll(SingleAyahHighlight.createSet(ayahKeys));
  }

  public void unHighlight(HighlightType type) {
    if (currentHighlights.remove(type) != null) {
      if (type.isTransitionAnimated()) {
        //stop animation here
        if (animator != null) {
          // this check is essential because
          // if playing first time and stopping
          // before animation is setup
          animator.cancel();
        }
      }
      invalidate();
    }
  }

  public void setPageData(PageCoordinates pageCoordinates, Set<ImageDrawHelper> imageDrawHelpers) {
    this.imageDrawHelpers = imageDrawHelpers;
    this.pageCoordinates = pageCoordinates;
  }

  public void setAyahData(AyahCoordinates ayahCoordinates) {
    this.ayahCoordinates = ayahCoordinates;
    // Lazily converted to Map<AyahHighlight, List<AyahBounds>> only when highlights are drawn
    // or floated, avoiding per-page main-thread HashMap + key allocations on unhighlighted pages.
    this.highlightCoordinates = null;
  }

  @Nullable
  private Map<AyahHighlight, List<AyahBounds>> getOrBuildHighlightCoordinates() {
    if (highlightCoordinates != null) {
      return highlightCoordinates;
    }
    if (ayahCoordinates == null) {
      return null;
    }
    Map<String, List<AyahBounds>> source = ayahCoordinates.getAyahCoordinates();
    Map<AyahHighlight, List<AyahBounds>> built = new HashMap<>((int) (source.size() / 0.75f) + 1);
    for (Map.Entry<String, List<AyahBounds>> entry : source.entrySet()) {
      built.put(new SingleAyahHighlight(entry.getKey()), entry.getValue());
    }
    highlightCoordinates = built;
    return built;
  }

  public void setNightMode(boolean isNightMode, int textBrightness, int backgroundBrightness) {
    setNightModeWithBackgroundColor(
        isNightMode,
        textBrightness,
        Color.rgb(backgroundBrightness, backgroundBrightness, backgroundBrightness));
  }

  public void setNightModeWithBackgroundColor(
      boolean isNightMode, int textBrightness, @ColorInt int backgroundColor) {
    if (this.isNightMode == isNightMode &&
        (!isNightMode || (nightModeTextBrightness == textBrightness &&
            nightModeBackgroundColor == backgroundColor)) &&
        isColorFilterOn == isNightMode) {
      return;
    }
    this.isNightMode = isNightMode;
    if (isNightMode) {
      nightModeTextBrightness = textBrightness;
      nightModeBackgroundColor = backgroundColor;
      // we need a new color filter now
      isColorFilterOn = false;
    }
    // Re-init overlay params color based on the new night mode setting
    initOverlayParamsColor();
    adjustNightMode();
  }

  class AnimationUpdateListener implements ValueAnimator.AnimatorUpdateListener, Animator.AnimatorListener {
    /*
    This is an inner class because it needs access to invalidate()
     */
    Set<AyahHighlight> highlights;
    TransitionAyahHighlight transitionHighlight;

    public AnimationUpdateListener(Set<AyahHighlight> highlights, TransitionAyahHighlight transitionHighlight) {
      this.highlights = highlights;
      this.transitionHighlight = transitionHighlight;
    }

    @Override
    public void onAnimationUpdate(ValueAnimator animation) {
      List<AyahBounds> value = (List<AyahBounds>) animation.getAnimatedValue();
      Map<AyahHighlight, List<AyahBounds>> coords = getOrBuildHighlightCoordinates();
      if (coords != null) {
        coords.put(transitionHighlight, value);
      }
      invalidate();
    }

    @Override
    public void onAnimationStart(Animator animation) {

    }

    @Override
    public void onAnimationEnd(Animator animation) {
      if (highlightCoordinates != null) {
        highlightCoordinates.remove(transitionHighlight);
      }
      highlights.remove(transitionHighlight);
      highlights.add(transitionHighlight.getDestination());
    }

    @Override
    public void onAnimationCancel(Animator animation) {
      if (highlightCoordinates != null) {
        highlightCoordinates.remove(transitionHighlight);
      }
      highlights.remove(transitionHighlight);
    }

    @Override
    public void onAnimationRepeat(Animator animation) {
    }
  }

  private void highlightFloatableAyah(Set<AyahHighlight> highlights, AyahHighlight destinationHighlight, HighlightAnimationConfig config) {
    Map<AyahHighlight, List<AyahBounds>> coords = getOrBuildHighlightCoordinates();
    if (coords == null) {
      return;
    }
    AyahHighlight previousHighlight = highlights.iterator().next();
    AyahHighlight sourceHighlight;

    List<AyahBounds> startingBounds;
    if (previousHighlight.isTransition()) {
      // The ayah changed during animating
      startingBounds = (List<AyahBounds>)animator.getAnimatedValue();
      animator.cancel();
      sourceHighlight = ((TransitionAyahHighlight)previousHighlight).getSource();
    } else {
      sourceHighlight = previousHighlight;
      startingBounds = coords.get(sourceHighlight);
    }

    final TransitionAyahHighlight transitionHighlight = new TransitionAyahHighlight(sourceHighlight, destinationHighlight);

    if (startingBounds == null) {
      startingBounds = new ArrayList<>();
    }

    // yes we make copies, because normalizing the bounds will change them
    List<AyahBounds> sourceBounds = new ArrayList<>(startingBounds);

    List<AyahBounds> destinationBounds = new ArrayList<>();
    final List<AyahBounds> source = coords.get(destinationHighlight);
    if (source != null) {
      destinationBounds.addAll(source);
    }

    highlights.clear();
    highlights.add(transitionHighlight);

    animator = ValueAnimator.ofObject(config.getTypeEvaluator(), sourceBounds, destinationBounds);

    animator.setDuration(config.getDuration());

    AnimationUpdateListener listener = new AnimationUpdateListener(highlights, transitionHighlight);
    animator.addUpdateListener(listener);
    animator.addListener(listener);
    animator.setInterpolator(config.getInterpolator());
    animator.start();
  }

  private boolean shouldFloatHighlight(Set<AyahHighlight> highlights, HighlightType type, AyahHighlight destinationHighlight) {
    // only animating AUDIO highlights, for now
    if (!type.isTransitionAnimated()) {
      return false;
    }

    // can only animate from one ayah to another, for now
    Map<AyahHighlight, List<AyahBounds>> coords = getOrBuildHighlightCoordinates();
    if (highlights.size() != 1 || coords == null) {
      return false;
    }

    AyahHighlight previousAyahHighlight = highlights.iterator().next();

    if (destinationHighlight.equals(previousAyahHighlight)) {
      // can't animate to the same location
      return false;
    }

    List<AyahBounds> startingBounds;
    if (previousAyahHighlight.isTransition()) {
      if (animator == null) {
        return false;
      }
      startingBounds = (List<AyahBounds>) animator.getAnimatedValue();
    } else {
      startingBounds = coords.get(previousAyahHighlight);
    }

    List<AyahBounds> destinationBounds = coords.get(destinationHighlight);
    // normalization needs rectangles on both sides, including when retargeting a transition.
    return startingBounds != null && !startingBounds.isEmpty()
        && destinationBounds != null && !destinationBounds.isEmpty();
  }

  public void highlightAyah(int surah, int ayah, int word, HighlightType type) {
    final Set<AyahHighlight> highlights = currentHighlights.get(type);
    final SingleAyahHighlight singleAyahHighlight = new SingleAyahHighlight(surah, ayah, word);
    if (highlights == null) {
      final Set<AyahHighlight> updatedHighlights = new HashSet<>();
      updatedHighlights.add(singleAyahHighlight);
      currentHighlights.put(type, updatedHighlights);
    } else if (type.isSingle()) {
      // If multiple highlighting not allowed (e.g. audio)
      // clear all others of this type first
      // only if highlight type is floatable
      if (shouldFloatHighlight(highlights, type, singleAyahHighlight)) {
        highlightFloatableAyah(highlights, singleAyahHighlight, HighlightTypes.INSTANCE.getAnimationConfig(type));
      } else {
        // cancel before replacing highlights, since its callbacks modify this set.
        if (type.isTransitionAnimated() && animator != null) {
          animator.cancel();
        }
        highlights.clear();
        highlights.add(singleAyahHighlight);
      }
    } else {
      highlights.add(singleAyahHighlight);
      currentHighlights.put(type, highlights);
    }
  }

  @Override
  public void setImageDrawable(Drawable bitmap) {
    // In fixed-size portrait mode (not scrollable), QuranPageLayout always measures this view
    // with MeasureSpec.EXACTLY independent of drawable intrinsic size. ImageView.setImageDrawable
    // already invokes configureBounds() + applyColorMod() + invalidate(), so suppressing the
    // redundant requestLayout() avoids full-window ViewPager relayout cascades on every page flip.
    final boolean skipLayout = !isScrollable && isLaidOut() && getWidth() > 0 && getHeight() > 0;
    if (skipLayout) {
      suppressRequestLayout = true;
    }
    try {
      super.setImageDrawable(bitmap);
    } finally {
      suppressRequestLayout = false;
    }
    if (bitmap != null) {
      if (overlayParams != null && overlayParams.hasText) {
        overlayParams.init = false;
      }
      if (isNightMode) {
        ColorMatrixColorFilter filter = getOrCreateNightModeFilter();
        if (!isColorFilterOn || getColorFilter() != filter) {
          setColorFilter(filter);
          isColorFilterOn = true;
        }
      } else if (isColorFilterOn || getColorFilter() != null) {
        clearColorFilter();
        isColorFilterOn = false;
      }
    }
  }

  private ColorMatrixColorFilter getOrCreateNightModeFilter() {
    ColorMatrixColorFilter filter = cachedNightModeFilter;
    if (filter == null ||
        cachedFilterTextBrightness != nightModeTextBrightness ||
        cachedFilterBgColor != nightModeBackgroundColor) {
      float[] matrix = NightModeColorMatrix.create(
          nightModeTextBrightness,
          Color.red(nightModeBackgroundColor),
          Color.green(nightModeBackgroundColor),
          Color.blue(nightModeBackgroundColor));
      filter = new ColorMatrixColorFilter(matrix);
      cachedNightModeFilter = filter;
      cachedFilterTextBrightness = nightModeTextBrightness;
      cachedFilterBgColor = nightModeBackgroundColor;
    }
    return filter;
  }

  public void adjustNightMode() {
    if (isNightMode) {
      ColorMatrixColorFilter filter = getOrCreateNightModeFilter();
      if (!isColorFilterOn || getColorFilter() != filter) {
        setColorFilter(filter);
        isColorFilterOn = true;
      } else if (getDrawable() != null) {
        invalidate();
      }
    } else if (isColorFilterOn || getColorFilter() != null) {
      clearColorFilter();
      isColorFilterOn = false;
    }
  }

  private static class OverlayParams {
    boolean hasText = false;
    boolean init = false;
    Paint paint = null;
    float offsetX;
    float topBaseline;
    float bottomBaseline;
    String suraText = null;
    String pageText = null;
    String rightHeaderText = null;
  }

  public void setOverlayText(String suraText, String juzText, String pageText, String rub3Text, String manzilText) {
    // Calculate page bounding rect from ayahinfo db
    if (pageBounds == null) {
      return;
    }

    if (overlayParams == null) {
      overlayParams = new OverlayParams();
      overlayParams.paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DEV_KERN_TEXT_FLAG);
    }
    overlayParams.hasText = true;
    overlayParams.init = false;
    overlayParams.suraText = suraText;
    overlayParams.pageText = pageText;
    overlayParams.rightHeaderText = juzText + rub3Text + manzilText;
    overlayParams.paint.setTextSize(fontSize);
//    if (juzText.contains("ج")) {
//      // change typeface for Arabic
//      overlayParams.paint.setTypeface(TypefaceManager.getHeaderFooterTypeface(context));
//    }
    if (!didDraw) {
      invalidate();
    }
  }

  public void setPageBounds(RectF rect) {
    pageBounds = rect;
  }

  private boolean initOverlayParams(Matrix matrix) {
    if (overlayParams == null || !overlayParams.hasText || pageBounds == null) {
      return false;
    }

    // Overlay params previously initiated; skip
    if (overlayParams.init) {
      return true;
    }

    initOverlayParamsColor();

    // Use font metrics to calculate the maximum possible height of the text
    overlayParams.paint.getFontMetrics(tempFontMetrics);

    matrix.mapRect(tempMappedRect, pageBounds);

    // Calculate where the text's baseline should be
    // (for top text and bottom text)
    // (p.s. parts of the glyphs will be below the baseline such as a
    // 'y' or 'ي')
    overlayParams.topBaseline = -tempFontMetrics.top;
    overlayParams.bottomBaseline = getHeight() - tempFontMetrics.bottom;

    // Calculate the horizontal margins off the edge of screen
    overlayParams.offsetX = Math.min(
        tempMappedRect.left, getWidth() - tempMappedRect.right);

    overlayParams.init = true;
    return true;
  }

  private void initOverlayParamsColor() {
    if (overlayParams == null || overlayParams.paint == null) {
      return;
    }
    int overlayColor = overlayTextColor;
    if (isNightMode) {
      overlayColor = Color.rgb(nightModeTextBrightness,
          nightModeTextBrightness, nightModeTextBrightness);
    }
    overlayParams.paint.setColor(overlayColor);
  }

  private void overlayText(Canvas canvas, Matrix matrix) {
    if (overlayParams == null || !overlayParams.hasText || !initOverlayParams(matrix)) {
      return;
    }

    overlayParams.paint.setTextAlign(Align.LEFT);
    canvas.drawText(overlayParams.suraText,
        overlayParams.offsetX + horizontalSafeOffset,
        overlayParams.topBaseline + topSafeOffset,
        overlayParams.paint);
    overlayParams.paint.setTextAlign(Align.CENTER);
    canvas.drawText(overlayParams.pageText,
        getWidth() / 2.0f,
        overlayParams.bottomBaseline - bottomSafeOffset,
        overlayParams.paint);
    // Merge the current rub3 text with the juz' text
    overlayParams.paint.setTextAlign(Align.RIGHT);
    canvas.drawText(overlayParams.rightHeaderText,
        (getWidth() - overlayParams.offsetX) - horizontalSafeOffset,
        overlayParams.topBaseline + topSafeOffset,
        overlayParams.paint);
    didDraw = true;
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    if (overlayParams != null) {
      overlayParams.init = false;
    }
  }

  @Override
  protected void onDraw(@NonNull Canvas canvas) {
    final Drawable d = getDrawable();
    if (d == null) {
      // no image, forget it.
      return;
    }

    final boolean hasHighlights = pageCoordinates != null && !currentHighlights.isEmpty();
    // draw the highlights that go under the page image first
    if (hasHighlights) {
      ensureHighlightDrawers();
      underlayHighlightsDrawer.draw(pageCoordinates, canvas, this);

      // Save the canvas before applying any clippings
      canvas.save();

      // Draw highlights that involve clipping the canvas (HIDE, COLOR)
      // Note: this must be done before the super.onDraw call so that HighlightsDrawer has a chance
      //       to apply canvas clippings (e.g. hiding) before the image is drawn
      clippingHighlightsDrawer.draw(pageCoordinates, canvas, this);

      // Draw the page image (excluding clipped out sections)
      super.onDraw(canvas);

      // Restore the canvas to remove any clippings so the remaining highlights/drawers don't get clipped
      canvas.restore();

      // Draw remaining highlights (other than HIDE, COLOR)
      highlightsDrawer.draw(pageCoordinates, canvas, this);
    } else {
      super.onDraw(canvas);
    }

    // Draw overlay text
    didDraw = false;
    if (overlayParams != null && overlayParams.hasText) {
      overlayText(canvas, getImageMatrix());
    }

    // run additional image draw helpers if any
    if (imageDrawHelpers != null && pageCoordinates != null) {
      for (ImageDrawHelper imageDrawHelper : imageDrawHelpers) {
        imageDrawHelper.draw(pageCoordinates, canvas, this);
      }
    }

    // for debugging
    if (DEBUG_BOUNDS && pageCoordinates != null) {
      glyphBoundsDebuggingDrawer.draw(pageCoordinates, canvas, this);
    }
  }

  /**
   * Resets per-page state so this view can be recycled safely across [QuranPageFragment] instances
   * without re-allocating drawers, insets listeners, Paint, or reading dimension resources.
   */
  public void resetForReuse() {
    if (animator != null) {
      animator.cancel();
      animator = null;
    }
    currentHighlights.clear();
    setImageDrawable(null);
    didDraw = false;
    pageCoordinates = null;
    ayahCoordinates = null;
    highlightCoordinates = null;
    imageDrawHelpers = null;
    pageBounds = null;
    if (overlayParams != null) {
      overlayParams.hasText = false;
      overlayParams.init = false;
      overlayParams.suraText = null;
      overlayParams.pageText = null;
      overlayParams.rightHeaderText = null;
    }
  }
}
