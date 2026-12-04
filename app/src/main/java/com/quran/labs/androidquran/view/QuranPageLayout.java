package com.quran.labs.androidquran.view;

import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.PaintDrawable;
import android.graphics.drawable.ShapeDrawable;
import android.graphics.drawable.shapes.RectShape;
import android.os.Build;
import android.util.TypedValue;
import android.view.View;

import androidx.annotation.IntDef;
import androidx.annotation.NonNull;
import androidx.annotation.Px;
import androidx.annotation.VisibleForTesting;
import androidx.annotation.WorkerThread;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.quran.labs.androidquran.R;
import com.quran.labs.androidquran.data.Constants;
import com.quran.labs.androidquran.ui.helpers.QuranDisplayHelper;
import com.quran.labs.androidquran.ui.util.PageController;
import com.quran.labs.androidquran.util.QuranSettings;
import com.quran.mobile.feature.pagetheme.PageThemeConstants;

/**
 * Generic layout class for a single page of the Quran.
 * <p>
 * The actual contents of the page are determined by the subclass, which specifies the view to
 * display with {@link #generateContentView(Context, boolean)}. If the device is landscape and
 * {@link #shouldWrapWithScrollView()} returns true, then the view is wrapped with an
 * {@link ObservableScrollView}. Margins get displayed around the page, along with an appropriate
 * background.
 */
public abstract class QuranPageLayout extends QuranPageWrapperLayout
    implements ObservableScrollView.OnScrollListener {

  @IntDef( { BorderMode.HIDDEN, BorderMode.LIGHT, BorderMode.DARK, BorderMode.LINE } )
  @interface BorderMode {
    int HIDDEN = 0;
    int LIGHT = 1;
    int DARK = 2;
    int LINE = 3;
  }

  private static final int BG_NONE = 0;
  private static final int BG_COLOR = 1;
  private static final int BG_GRADIENT = 2;

  private static final Object BORDER_LOCK = new Object();
  private static final boolean IS_ROBOLECTRIC =
      "robolectric".equalsIgnoreCase(Build.FINGERPRINT);

  private static PaintDrawable leftGradient;
  private static PaintDrawable rightGradient;
  private static int gradientForNumberOfPages;
  private static int gradientWidth;
  private static boolean areGradientsLandscape;
  private static volatile BitmapDrawable leftPageBorder;
  private static volatile BitmapDrawable rightPageBorder;
  private static volatile BitmapDrawable leftPageBorderNight;
  private static volatile BitmapDrawable rightPageBorderNight;

  private static int lineColor = Color.BLACK;
  private static ShapeDrawable lineDrawable;
  private static float cachedDimenDensity = -1f;
  private static int cachedPaddingSmall;
  private static int cachedPaddingLarge;
  private static int cachedBorderWidthPx;

  protected Context context;
  protected PageController pageController;
  protected int pageNumber;
  protected boolean shouldHideLine;
  protected boolean isFullWidth;
  protected boolean resolvedNightMode;
  protected int resolvedTextBrightness = Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS;
  protected int resolvedPageBgColor;
  private int skippedPages;

  private ObservableScrollView scrollView;
  private @BorderMode int leftBorder;
  private @BorderMode int rightBorder;
  private View innerView;
  private int viewPaddingSmall;
  private int viewPaddingLarge;
  private int borderWidthPx;
  private int appliedBgType = BG_NONE;
  private int appliedBgColor;
  private Drawable appliedBgDrawable;
  private int appliedLineColor = Color.TRANSPARENT;

  public QuranPageLayout(Context context) {
    super(context);
    this.context = context;
  }

  public void initialize() {
    ViewCompat.setLayoutDirection(this, ViewCompat.LAYOUT_DIRECTION_LTR);
    Resources resources = context.getResources();
    final boolean isLandscape =
        resources.getConfiguration().orientation == Configuration.ORIENTATION_LANDSCAPE;
    innerView = generateContentView(context, isLandscape);
    final float density = resources.getDisplayMetrics().density;
    if (cachedDimenDensity != density) {
      cachedPaddingSmall = resources.getDimensionPixelSize(R.dimen.page_margin_small);
      cachedPaddingLarge = resources.getDimensionPixelSize(R.dimen.page_margin_large);
      cachedBorderWidthPx = (int) TypedValue.applyDimension(
          TypedValue.COMPLEX_UNIT_DIP, 13f, resources.getDisplayMetrics());
      cachedDimenDensity = density;
    }
    viewPaddingSmall = cachedPaddingSmall;
    viewPaddingLarge = cachedPaddingLarge;
    borderWidthPx = cachedBorderWidthPx;

    LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    if (isLandscape && shouldWrapWithScrollView()) {
      scrollView = new ObservableScrollView(context);
      scrollView.setFillViewport(true);
      addView(scrollView, lp);
      scrollView.addView(innerView, LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
      scrollView.setOnScrollListener(this);
    } else {
      addView(innerView, lp);
    }

    if (areGradientsLandscape != isLandscape) {
      leftGradient = null;
      rightGradient = null;
      areGradientsLandscape = isLandscape;
    }

    setWillNotDraw(false);
  }

  /**
   * Decodes and pre-uploads the active page border PNGs on a background thread so Frame-1
   * {@link #onDraw(Canvas)} never stalls on {@link BitmapFactory#decodeResource} or GPU upload.
   */
  @WorkerThread
  public static void prewarmBordersSync(@NonNull Context context, boolean nightMode) {
    final Resources appResources = context.getApplicationContext().getResources();
    if (nightMode) {
      if (leftPageBorderNight == null) {
        final BitmapDrawable decoded = decodeBorderDrawable(appResources, R.drawable.night_left_border);
        synchronized (BORDER_LOCK) {
          if (leftPageBorderNight == null) {
            leftPageBorderNight = decoded;
          }
        }
      }
      if (rightPageBorderNight == null) {
        final BitmapDrawable decoded = decodeBorderDrawable(appResources, R.drawable.night_right_border);
        synchronized (BORDER_LOCK) {
          if (rightPageBorderNight == null) {
            rightPageBorderNight = decoded;
          }
        }
      }
    } else {
      if (leftPageBorder == null) {
        final BitmapDrawable decoded = decodeBorderDrawable(appResources, R.drawable.border_left);
        synchronized (BORDER_LOCK) {
          if (leftPageBorder == null) {
            leftPageBorder = decoded;
          }
        }
      }
      if (rightPageBorder == null) {
        final BitmapDrawable decoded = decodeBorderDrawable(appResources, R.drawable.border_right);
        synchronized (BORDER_LOCK) {
          if (rightPageBorder == null) {
            rightPageBorder = decoded;
          }
        }
      }
    }
  }

  private static BitmapDrawable decodeBorderDrawable(@NonNull Resources resources, int drawableRes) {
    final Bitmap bitmap = BitmapFactory.decodeResource(resources, drawableRes);
    if (bitmap != null && !IS_ROBOLECTRIC) {
      bitmap.prepareToDraw();
    }
    return new BitmapDrawable(resources, bitmap);
  }

  @VisibleForTesting
  static boolean areBordersPrewarmedForTest(boolean nightMode) {
    return nightMode
        ? (leftPageBorderNight != null && rightPageBorderNight != null)
        : (leftPageBorder != null && rightPageBorder != null);
  }

  @VisibleForTesting
  static void clearBorderCacheForTest() {
    synchronized (BORDER_LOCK) {
      leftPageBorder = null;
      rightPageBorder = null;
      leftPageBorderNight = null;
      rightPageBorderNight = null;
    }
  }

  private Drawable getBorderDrawable(@BorderMode int mode, boolean isLeft) {
    if (mode == BorderMode.LINE) {
      if (lineDrawable == null) {
        lineDrawable = new ShapeDrawable(new RectShape());
        lineDrawable.setIntrinsicWidth(1);
        lineDrawable.setIntrinsicHeight(1);
        lineDrawable.getPaint().setColor(QuranPageLayout.lineColor);
      }
      return lineDrawable;
    }
    final Resources resources = context.getApplicationContext().getResources();
    if (isLeft) {
      if (mode == BorderMode.LIGHT) {
        BitmapDrawable cached = leftPageBorder;
        if (cached == null) {
          synchronized (BORDER_LOCK) {
            cached = leftPageBorder;
            if (cached == null) {
              cached = decodeBorderDrawable(resources, R.drawable.border_left);
              leftPageBorder = cached;
            }
          }
        }
        return cached;
      } else {
        BitmapDrawable cached = leftPageBorderNight;
        if (cached == null) {
          synchronized (BORDER_LOCK) {
            cached = leftPageBorderNight;
            if (cached == null) {
              cached = decodeBorderDrawable(resources, R.drawable.night_left_border);
              leftPageBorderNight = cached;
            }
          }
        }
        return cached;
      }
    } else {
      if (mode == BorderMode.LIGHT) {
        BitmapDrawable cached = rightPageBorder;
        if (cached == null) {
          synchronized (BORDER_LOCK) {
            cached = rightPageBorder;
            if (cached == null) {
              cached = decodeBorderDrawable(resources, R.drawable.border_right);
              rightPageBorder = cached;
            }
          }
        }
        return cached;
      } else {
        BitmapDrawable cached = rightPageBorderNight;
        if (cached == null) {
          synchronized (BORDER_LOCK) {
            cached = rightPageBorderNight;
            if (cached == null) {
              cached = decodeBorderDrawable(resources, R.drawable.night_right_border);
              rightPageBorderNight = cached;
            }
          }
        }
        return cached;
      }
    }
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldw, int oldh) {
    super.onSizeChanged(w, h, oldw, oldh);
    if (w > 0 && w != oldw && (appliedBgType == BG_GRADIENT || getBackground() instanceof PaintDrawable)) {
      updateGradients(w);
      final Drawable targetGradient = pageNumber % 2 == 0 ? leftGradient : rightGradient;
      if (appliedBgDrawable != targetGradient) {
        appliedBgType = BG_GRADIENT;
        appliedBgDrawable = targetGradient;
        setBackground(targetGradient);
      }
    }
  }

  @Override
  protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
    super.onMeasure(widthMeasureSpec, heightMeasureSpec);

    View view = resolveView();
    if (view != null) {
      int width = MeasureSpec.getSize(widthMeasureSpec);
      int height = MeasureSpec.getSize(heightMeasureSpec);
      int leftLineWidth = leftBorder == BorderMode.LINE ? 1 : borderWidthPx;
      int rightLineWidth = rightBorder == BorderMode.HIDDEN ? 0 : borderWidthPx;
      width = width - (leftLineWidth + rightLineWidth);
      if (!isFullWidth) {
        int headerFooterHeight = 0;
        width = width - (viewPaddingSmall + viewPaddingLarge);
        height = height - 2 * headerFooterHeight;
      }
      view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
          MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
    }
  }

  private int getBorderWidth(@BorderMode int mode) {
    if (mode == BorderMode.LINE) {
      return 1;
    }
    return borderWidthPx;
  }

  @Override
  protected void onLayout(boolean changed, int l, int t, int r, int b) {
    View view = resolveView();
    if (view != null) {
      int width = getMeasuredWidth();
      int height = getMeasuredHeight();
      @Px int leftLineWidth = leftBorder == BorderMode.LINE ? 1 : borderWidthPx;
      @Px int rightLineWidth = rightBorder == BorderMode.HIDDEN ? 0 : borderWidthPx;
      int headerFooterHeight = 0;
      view.layout(leftLineWidth, headerFooterHeight,
          width - rightLineWidth, height - headerFooterHeight);
      super.onLayout(changed, l, t, r, b);
    }
  }

  @Override
  protected void onDraw(Canvas canvas) {
    super.onDraw(canvas);
    int width = getWidth();
    if (width > 0) {
      int height = getHeight();
      if (leftBorder != BorderMode.LINE || !shouldHideLine) {
        Drawable left = getBorderDrawable(leftBorder, true);
        left.setBounds(0, 0, getBorderWidth(leftBorder), height);
        left.draw(canvas);
      }

      if (rightBorder != BorderMode.HIDDEN) {
        Drawable right = getBorderDrawable(rightBorder, false);
        right.setBounds(width - getBorderWidth(rightBorder), 0, width, height);
        right.draw(canvas);
      }
    }
  }

  protected abstract View generateContentView(@NonNull Context context, boolean isLandscape);

  protected boolean shouldWrapWithScrollView() {
    return true;
  }

  private View resolveView() {
    return scrollView != null ? scrollView : innerView;
  }

  public void setPageController(PageController controller, int pageNumber, int skippedPages) {
    this.pageNumber = pageNumber;
    this.pageController = controller;
    this.skippedPages = skippedPages;
  }

  protected int getPagesVisible() {
    return 1;
  }

  private void updateGradients(int measuredWidth) {
    int pagesVisible = getPagesVisible();
    if (measuredWidth <= 0 && rightGradient != null && gradientForNumberOfPages == pagesVisible) {
      return;
    }
    final int width;
    if (measuredWidth > 0) {
      width = measuredWidth / pagesVisible;
    } else {
      width = context.getResources().getDisplayMetrics().widthPixels / pagesVisible;
    }
    if (rightGradient == null || gradientForNumberOfPages != pagesVisible || gradientWidth != width) {
      leftGradient = QuranDisplayHelper.getPaintDrawable(width, 0);
      rightGradient = QuranDisplayHelper.getPaintDrawable(0, width);
      gradientForNumberOfPages = pagesVisible;
      gradientWidth = width;
    }
  }

  @Override
  public void updateView(@NonNull QuranSettings quranSettings) {
    super.updateView(quranSettings);
    boolean nightMode = quranSettings.isNightMode();
    resolvedNightMode = nightMode;
    int newLineColor = Color.BLACK;
    final int nightModeTextBrightness = nightMode ?
        quranSettings.getPageTextBrightness() : Constants.DEFAULT_NIGHT_MODE_TEXT_BRIGHTNESS;
    resolvedTextBrightness = nightModeTextBrightness;
    if (nightMode) {
      newLineColor = Color.argb(nightModeTextBrightness, 255, 255, 255);
    }

    final int prevLeftBorder = leftBorder;
    final int prevRightBorder = rightBorder;
    boolean lineColorChanged = false;
    if ((pageNumber + skippedPages) % 2 == 0) {
      leftBorder = nightMode ? BorderMode.DARK : BorderMode.LIGHT;
      rightBorder = BorderMode.HIDDEN;
    } else {
      rightBorder = nightMode ? BorderMode.DARK : BorderMode.LIGHT;
      if (QuranPageLayout.lineColor != newLineColor) {
        QuranPageLayout.lineColor = newLineColor;
        if (lineDrawable != null) {
          lineDrawable.getPaint().setColor(newLineColor);
        }
      }
      if (appliedLineColor != newLineColor) {
        appliedLineColor = newLineColor;
        lineColorChanged = true;
      }
      leftBorder = BorderMode.LINE;
    }

    updateBackground(nightMode, quranSettings);
    if (prevLeftBorder != leftBorder || prevRightBorder != rightBorder || lineColorChanged) {
      if ((prevLeftBorder == BorderMode.LINE) != (leftBorder == BorderMode.LINE) ||
          (prevRightBorder == BorderMode.HIDDEN) != (rightBorder == BorderMode.HIDDEN)) {
        requestLayout();
      }
      invalidate();
    }
  }

  protected void updateBackground(boolean nightMode, QuranSettings quranSettings) {
    final boolean isLightPage =
        !nightMode && PageThemeConstants.PAGE_THEME_LIGHT.equals(quranSettings.getPageTheme());
    if (!isLightPage) {
      final int bgColor = nightMode
          ? quranSettings.getPageThemeBackgroundColor()
          : quranSettings.getDayPageBackgroundColor();
      resolvedPageBgColor = bgColor;
      if (appliedBgType != BG_COLOR || appliedBgColor != bgColor) {
        appliedBgType = BG_COLOR;
        appliedBgColor = bgColor;
        appliedBgDrawable = null;
        setBackgroundColor(bgColor);
      }
    } else if (quranSettings.useOldBackground()) {
      final int bgColor =
          ContextCompat.getColor(context, com.quran.mobile.feature.pagetheme.R.color.page_background);
      resolvedPageBgColor = bgColor;
      if (appliedBgType != BG_COLOR || appliedBgColor != bgColor) {
        appliedBgType = BG_COLOR;
        appliedBgColor = bgColor;
        appliedBgDrawable = null;
        setBackgroundColor(bgColor);
      }
    } else {
      updateGradients(getWidth());
      final Drawable targetGradient = pageNumber % 2 == 0 ? leftGradient : rightGradient;
      if (appliedBgType != BG_GRADIENT || appliedBgDrawable != targetGradient) {
        appliedBgType = BG_GRADIENT;
        appliedBgDrawable = targetGradient;
        setBackground(targetGradient);
      }
    }
  }

  @Override
  void handleRetryClicked() {
    if (pageController != null) {
      pageController.handleRetryClicked();
    }
  }

  public int getCurrentScrollY() {
    return scrollView == null ? 0 : scrollView.getScrollY();
  }

  public boolean canScroll() {
    return scrollView != null;
  }

  public void smoothScrollLayoutTo(int y) {
    scrollView.smoothScrollTo(scrollView.getScrollX(), y);
  }

  public void scrollToTop() {
    if (scrollView != null && scrollView.getScrollY() != 0) {
      scrollView.scrollTo(0, 0);
    }
  }

  @Override
  public void onScrollChanged(ObservableScrollView scrollView,
      int x, int y, int oldx, int oldy) {
    if (pageController != null) {
      pageController.onScrollChanged(y);
    }
  }
}
