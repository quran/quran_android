package androidx.viewpager.widget;

import android.content.Context;
import android.os.Parcelable;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.Interpolator;
import android.widget.Scroller;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import java.lang.reflect.Field;

/**
 * NonRestoringViewPager is a hack to sometimes prevent ViewPager from restoring its
 * page in onRestoreInstanceState. This is done because in some cases, the ViewPager
 * has a different number of pages in portrait and landscape, and so restoring the
 * old page number is incorrect (and requires making 3 fragments that will be thrown
 * away shortly thereafter).
 *
 * It also contains the same swallowing of an Exception that is occasionally thrown
 * on certain devices in onTouchEvent (this hack is also present in QuranViewPager).
 *
 * Additionally, it eliminates legacy AndroidX ViewPager's post-finger swipe latency:
 * - Replaces the 600ms quintic (t-1)^5 + 1 settle tail with a crisp cubic ease-out
 *   (t-1)^3 + 1 Scroller tuned to 100-210ms for single-page swipes (with a zero-reflection
 *   fallback velocity scaler if mScroller cannot be accessed).
 * - Lowers mTouchSlop from getScaledPagingTouchSlop() (16dp) to getScaledTouchSlop() (8dp),
 *   matching ViewPager2/RecyclerView and eliminating the 8dp..16dp dead zone.
 * - Widens horizontal drag capture from 26.5° (xDiff * 0.5 > yDiff) to 45° (xDiff > yDiff)
 *   when no child under the touch point can scroll vertically, preventing dropped natural
 *   thumb arcs while preserving vertical scrolling in landscape and translation modes.
 */
public class NonRestoringViewPager extends ViewPager {
  static final int MIN_SETTLE_DURATION_MS = 100;
  static final int MAX_SINGLE_PAGE_SETTLE_DURATION_MS = 210;
  static final int MAX_MULTI_PAGE_SETTLE_DURATION_MS = 260;

  static final Interpolator CUBIC_EASE_OUT_INTERPOLATOR = new Interpolator() {
    @Override
    public float getInterpolation(float t) {
      float inv = t - 1.0f;
      return inv * inv * inv + 1.0f;
    }
  };

  private static final int INVALID_POINTER = -1;

  private static volatile boolean reflectionResolved = false;
  @Nullable private static Field scrollerField;
  @Nullable private static Field touchSlopField;

  private boolean isRestoring = false;
  private boolean useDefaultImplementation;

  @Nullable private SnappyPageScroller snappyScroller;
  private int effectiveTouchSlop;
  private float displayDensity = 1.0f;
  private int trackedPointerId = INVALID_POINTER;
  private float trackedInitialX;
  private float trackedInitialY;
  private boolean isInterceptedByPager;

  public NonRestoringViewPager(Context context) {
    super(context);
    configureSnappyPaging(context);
  }

  public NonRestoringViewPager(Context context, AttributeSet attrs) {
    super(context, attrs);
    configureSnappyPaging(context);
  }

  private void configureSnappyPaging(Context context) {
    displayDensity = context.getResources().getDisplayMetrics().density;
    final ViewConfiguration vc = ViewConfiguration.get(context);
    final int standardTouchSlop = vc.getScaledTouchSlop();
    effectiveTouchSlop = vc.getScaledPagingTouchSlop();

    ensureReflectionResolved();

    if (scrollerField != null) {
      try {
        final SnappyPageScroller customScroller = new SnappyPageScroller(context);
        scrollerField.set(this, customScroller);
        snappyScroller = customScroller;
      } catch (Throwable ignored) {
        snappyScroller = null;
      }
    }

    if (touchSlopField != null && standardTouchSlop > 0) {
      try {
        touchSlopField.setInt(this, standardTouchSlop);
        effectiveTouchSlop = standardTouchSlop;
      } catch (Throwable ignored) {
        // Keep ViewPager's default paging touch slop if reflection is unavailable.
      }
    }
  }

  private static void ensureReflectionResolved() {
    if (reflectionResolved) {
      return;
    }
    synchronized (NonRestoringViewPager.class) {
      if (reflectionResolved) {
        return;
      }
      try {
        final Field fScroller = ViewPager.class.getDeclaredField("mScroller");
        fScroller.setAccessible(true);
        scrollerField = fScroller;
      } catch (Throwable ignored) {
        scrollerField = null;
      }
      try {
        final Field fTouchSlop = ViewPager.class.getDeclaredField("mTouchSlop");
        fTouchSlop.setAccessible(true);
        touchSlopField = fTouchSlop;
      } catch (Throwable ignored) {
        touchSlopField = null;
      }
      reflectionResolved = true;
    }
  }

  public void setIsDualPagesInLandscape(boolean isDualPagesInLandscape) {
    useDefaultImplementation = !isDualPagesInLandscape;
  }

  @Override
  void setCurrentItemInternal(int item, boolean smoothScroll, boolean always) {
    if (useDefaultImplementation || !isRestoring) {
      super.setCurrentItemInternal(item, smoothScroll, always);
    }
  }

  @Override
  void setCurrentItemInternal(int item, boolean smoothScroll, boolean always, int velocity) {
    if (useDefaultImplementation || !isRestoring) {
      super.setCurrentItemInternal(item, smoothScroll, always, velocity);
    }
  }

  @Override
  void smoothScrollTo(int x, int y, int velocity) {
    final int sx = (snappyScroller != null && !snappyScroller.isFinished())
        ? snappyScroller.getCurrX()
        : getScrollX();
    final int dx = x - sx;
    final int clientWidth = getMeasuredWidth() - getPaddingLeft() - getPaddingRight();
    final int targetDurationMs = computeSettleDurationMs(dx, clientWidth, velocity, displayDensity);

    if (snappyScroller != null && targetDurationMs > 0) {
      snappyScroller.setPendingDurationMs(targetDurationMs);
      try {
        super.smoothScrollTo(x, y, velocity);
      } finally {
        snappyScroller.clearPendingDurationMs();
      }
      return;
    }

    if (targetDurationMs > 0 && clientWidth > 0) {
      final int halfWidth = clientWidth / 2;
      final float distanceRatio = Math.min(1.0f, (float) Math.abs(dx) / (float) clientWidth);
      final float distance = halfWidth + halfWidth * distanceInfluenceForSnapDuration(distanceRatio);
      final int fallbackVelocity = Math.max(1, Math.round(4000.0f * distance / (float) targetDurationMs));
      super.smoothScrollTo(x, y, fallbackVelocity);
      return;
    }

    super.smoothScrollTo(x, y, velocity);
  }

  /**
   * Computes a responsive settle duration in milliseconds (100-210ms for single-page swipes,
   * up to 260ms for multi-page programmatic jumps), scaling smoothly with both remaining
   * distance fraction and fling velocity.
   */
  @VisibleForTesting
  static int computeSettleDurationMs(
      int dx,
      int clientWidth,
      int velocityPxPerSec,
      float density
  ) {
    final int absDx = Math.abs(dx);
    if (absDx == 0 || clientWidth <= 0) {
      return 0;
    }
    final float pagesToMove = (float) absDx / (float) clientWidth;
    final float clampedFraction = Math.min(1.0f, pagesToMove);
    final int maxDuration = pagesToMove > 1.05f
        ? MAX_MULTI_PAGE_SETTLE_DURATION_MS
        : MAX_SINGLE_PAGE_SETTLE_DURATION_MS;

    final int distanceBased;
    if (pagesToMove > 1.05f) {
      distanceBased = Math.min(
          MAX_MULTI_PAGE_SETTLE_DURATION_MS,
          Math.round(MAX_SINGLE_PAGE_SETTLE_DURATION_MS + 25.0f * (pagesToMove - 1.0f))
      );
    } else {
      distanceBased = Math.round(
          MIN_SETTLE_DURATION_MS
              + (MAX_SINGLE_PAGE_SETTLE_DURATION_MS - MIN_SETTLE_DURATION_MS)
              * (float) Math.sqrt(clampedFraction)
      );
    }

    final int absVelocity = Math.abs(velocityPxPerSec);
    final int chosen;
    if (absVelocity > 0) {
      final int velocityBased = Math.round((1250.0f * (float) absDx) / (float) absVelocity);
      chosen = Math.min(distanceBased, velocityBased);
    } else {
      chosen = distanceBased;
    }
    return Math.max(MIN_SETTLE_DURATION_MS, Math.min(chosen, maxDuration));
  }

  @Override
  public void onRestoreInstanceState(Parcelable state) {
    isRestoring = true;
    super.onRestoreInstanceState(state);
    isRestoring = false;
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent ev) {
    try {
      final int action = ev.getActionMasked();
      if (action == MotionEvent.ACTION_DOWN) {
        trackedPointerId = ev.getPointerId(0);
        trackedInitialX = ev.getX(0);
        trackedInitialY = ev.getY(0);
        isInterceptedByPager = false;
        final boolean intercepted = super.onInterceptTouchEvent(ev);
        if (intercepted) {
          isInterceptedByPager = true;
        }
        return intercepted;
      }

      if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
        trackedPointerId = INVALID_POINTER;
        isInterceptedByPager = false;
        return super.onInterceptTouchEvent(ev);
      }

      if (action == MotionEvent.ACTION_POINTER_UP) {
        if (ev.getPointerId(ev.getActionIndex()) == trackedPointerId) {
          trackedPointerId = INVALID_POINTER;
        }
        return super.onInterceptTouchEvent(ev);
      }

      if (action == MotionEvent.ACTION_MOVE
          && !isInterceptedByPager
          && trackedPointerId != INVALID_POINTER
          && ev.getPointerCount() == 1) {
        final int pointerIndex = ev.findPointerIndex(trackedPointerId);
        if (pointerIndex >= 0) {
          final float x = ev.getX(pointerIndex);
          final float y = ev.getY(pointerIndex);
          final float xDiff = Math.abs(x - trackedInitialX);
          final float yDiff = Math.abs(y - trackedInitialY);
          // Widen horizontal capture from ViewPager's strict 26.5° (xDiff * 0.5 > yDiff)
          // to 45° (xDiff > yDiff) only when no child under the finger scrolls vertically.
          if (xDiff > effectiveTouchSlop
              && xDiff > yDiff
              && xDiff * 0.5f <= yDiff
              && !canChildScrollVertically(this, false, (int) x, (int) y)) {
            final MotionEvent adjusted = MotionEvent.obtain(ev);
            try {
              adjusted.setLocation(x, trackedInitialY);
              final boolean intercepted = super.onInterceptTouchEvent(adjusted);
              if (intercepted) {
                isInterceptedByPager = true;
              }
              return intercepted;
            } finally {
              adjusted.recycle();
            }
          }
        }
      }

      final boolean intercepted = super.onInterceptTouchEvent(ev);
      if (intercepted) {
        isInterceptedByPager = true;
      }
      return intercepted;
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  @Override
  public boolean onTouchEvent(MotionEvent ev) {
    try {
      return super.onTouchEvent(ev);
    } catch (IllegalArgumentException e) {
      return false;
    }
  }

  @VisibleForTesting
  static boolean canChildScrollVertically(View v, boolean checkV, int x, int y) {
    if (v instanceof ViewGroup) {
      final ViewGroup group = (ViewGroup) v;
      final int scrollX = v.getScrollX();
      final int scrollY = v.getScrollY();
      final int count = group.getChildCount();
      for (int i = count - 1; i >= 0; i--) {
        final View child = group.getChildAt(i);
        if (child.getVisibility() != VISIBLE) {
          continue;
        }
        final int childX = x + scrollX;
        final int childY = y + scrollY;
        if (childX >= child.getLeft()
            && childX < child.getRight()
            && childY >= child.getTop()
            && childY < child.getBottom()
            && canChildScrollVertically(
                child, true, childX - child.getLeft(), childY - child.getTop())) {
          return true;
        }
      }
    }
    return checkV && (v.canScrollVertically(1) || v.canScrollVertically(-1));
  }

  @VisibleForTesting
  boolean isSnappyScrollerInstalledForTest() {
    return snappyScroller != null;
  }

  @VisibleForTesting
  int getEffectiveTouchSlopForTest() {
    return effectiveTouchSlop;
  }

  @VisibleForTesting
  int getLastSettleDurationMsForTest() {
    return snappyScroller != null ? snappyScroller.getLastStartedDurationMs() : 0;
  }

  static final class SnappyPageScroller extends Scroller {
    private int pendingDurationMs = -1;
    private int lastStartedDurationMs = 0;

    SnappyPageScroller(Context context) {
      super(context, CUBIC_EASE_OUT_INTERPOLATOR);
    }

    void setPendingDurationMs(int durationMs) {
      this.pendingDurationMs = durationMs;
    }

    void clearPendingDurationMs() {
      this.pendingDurationMs = -1;
    }

    int getLastStartedDurationMs() {
      return lastStartedDurationMs;
    }

    @Override
    public void startScroll(int startX, int startY, int dx, int dy, int duration) {
      final int effectiveDuration = pendingDurationMs > 0 ? pendingDurationMs : duration;
      pendingDurationMs = -1;
      lastStartedDurationMs = effectiveDuration;
      super.startScroll(startX, startY, dx, dy, effectiveDuration);
    }
  }
}
