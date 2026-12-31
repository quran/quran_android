package com.quran.labs.androidquran.view;

import android.content.Context;
import android.view.View;

import androidx.annotation.NonNull;

import com.quran.labs.androidquran.ui.translation.TranslationView;
import com.quran.labs.androidquran.ui.util.PageController;
import com.quran.labs.androidquran.util.QuranSettings;
import com.quran.page.common.ribbon.PageRibbonSpace;

public class QuranTranslationPageLayout extends QuranPageLayout {
  // the least the sura's name takes at the top
  private static final int HEADER_HEIGHT_DP = 40;

  private TranslationView translationView;

  public QuranTranslationPageLayout(Context context) {
    super(context);
    isFullWidth = true;
    initialize();
  }

  @Override
  protected View generateContentView(@NonNull Context context, boolean isLandscape) {
    translationView = new TranslationView(context);
    translationView.setOnTopMovedListener(this::scrollRibbon);
    return translationView;
  }

  @Override
  public void setPageController(PageController controller, int pageNumber, int skips) {
    super.setPageController(controller, pageNumber, skips);
    translationView.setPageController(controller);
  }

  @Override
  public void updateView(@NonNull QuranSettings quranSettings) {
    super.updateView(quranSettings);
    translationView.refresh(quranSettings);
  }

  @Override
  protected void updateBackground(boolean nightMode, QuranSettings quranSettings) {
    setBackgroundColor(quranSettings.getPageThemeBackgroundColor());
  }

  @Override
  protected boolean shouldWrapWithScrollView() {
    return false;
  }

  @NonNull
  @Override
  protected PageRibbonSpace getRibbonSpace() {
    final int top = translationView.getTopSafeOffset();
    final int headerHeight =
        Math.round(HEADER_HEIGHT_DP * getResources().getDisplayMetrics().density);
    // the sura's name is centered, so it's never in the way
    return new PageRibbonSpace(isFoldOnLeft(), hasFacingPage, 0, null, top, top + headerHeight);
  }

  public TranslationView getTranslationView() {
    return translationView;
  }
}
