package com.quran.labs.androidquran.ui.translation;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.DisplayCutoutCompat;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.quran.data.model.SuraAyah;
import com.quran.data.model.highlight.HighlightType;
import com.quran.data.model.selection.SelectionIndicator;
import com.quran.labs.androidquran.data.QuranDisplayData;
import com.quran.labs.androidquran.QuranApplication;
import com.quran.labs.androidquran.ui.helpers.HighlightTypes;
import com.quran.labs.androidquran.ui.util.PageController;
import com.quran.labs.androidquran.util.QuranSettings;
import com.quran.mobile.translation.model.LocalTranslation;
import com.quran.mobile.translation.verse.AyahTranslation;
import com.quran.mobile.translation.verse.QuranAyahInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import dev.chrisbanes.insetter.Insetter;

public class TranslationView extends FrameLayout implements View.OnClickListener,
    TranslationAdapter.OnVerseSelectedListener, TranslationAdapter.OnJumpToAyahListener {
  // where jumps and audio scroll an ayah to
  private static final int PLACE_TOP = 64;

  private final RecyclerView translationRecycler;
  private final TranslationAdapter translationAdapter;

  private SuraAyah selectedAyah;
  private int selectedAyahId = -1;
  private SuraAyah pressedAyah;
  private OnClickListener onClickListener;
  private final LinearLayoutManager layoutManager;
  private PageController pageController;
  private SpacerDecoration spacerDecoration;
  @Nullable private OnTopMovedListener onTopMovedListener;
  private int topSafeOffset;

  // the row to keep still while the verses reload, until the new rows are laid out
  @Nullable private TranslationViewRow anchorRow;
  private int anchorTop;

  // where to go once the verses load
  @Nullable private TranslationPlace restoredPlace;

  public TranslationView(Context context) {
    this(context, null);
  }

  public TranslationView(Context context, AttributeSet attrs) {
    this(context, attrs, 0);
  }

  public TranslationView(Context context, AttributeSet attrs, int defStyleAttr) {
    super(context, attrs, defStyleAttr);
    translationRecycler = new RecyclerView(context);
    layoutManager = new LinearLayoutManager(context);
    translationRecycler.setLayoutManager(layoutManager);
    translationRecycler.setItemAnimator(new DefaultItemAnimator());
    translationAdapter = new TranslationAdapter(context, translationRecycler, this, this, this);
    translationRecycler.setAdapter(translationAdapter);
    addView(translationRecycler, LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT);
    translationRecycler.addOnScrollListener(new RecyclerView.OnScrollListener() {
      @Override
      public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
        super.onScrollStateChanged(recyclerView, newState);
        if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
          pressedAyah = null;
          pageController.onScrollChanged(0);
        } else if (newState == RecyclerView.SCROLL_STATE_IDLE && pressedAyah != null) {
          if (pressedAyah.equals(selectedAyah)) {
            pageController.handleLongPress(pressedAyah);
          }
          pressedAyah = null;
        }
      }

      @Override
      public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
        super.onScrolled(recyclerView, dx, dy);
        reportTop();
      }
    });
    // a jump can move the rows without a scroll event
    translationRecycler.addOnLayoutChangeListener(
        (v, l, t, r, b, oldL, oldT, oldR, oldB) -> reportTop());

    Insetter.builder()
        .setOnApplyInsetsListener((view, insets, initialState) -> {
          final DisplayCutoutCompat cutout = insets.getDisplayCutout();
          if (cutout != null) {
            if (topSafeOffset != cutout.getSafeInsetTop()) {
              topSafeOffset = cutout.getSafeInsetTop();
              requestLayout();
            }
            final int bottomSafeOffset = cutout.getSafeInsetBottom();
            final int horizontalSafeOffset =
                Math.max(cutout.getSafeInsetLeft(), cutout.getSafeInsetRight());

            if (spacerDecoration == null) {
              spacerDecoration = new SpacerDecoration(topSafeOffset, bottomSafeOffset);
              translationRecycler.addItemDecoration(spacerDecoration);
            } else {
              if (spacerDecoration.setOffsets(topSafeOffset, bottomSafeOffset)) {
                translationRecycler.invalidateItemDecorations();
              }
            }

            setPadding(horizontalSafeOffset, 0, horizontalSafeOffset, 0);
          }
        })
        .applyToView(this);
  }

  private void reportTop() {
    if (onTopMovedListener != null) {
      final View first = layoutManager.findViewByPosition(0);
      onTopMovedListener.onTopMoved(first == null ? getHeight() : -layoutManager.getDecoratedTop(first));
    }
  }

  public interface OnTopMovedListener {
    /** {@code distance} is how far the page's top is scrolled out of view. */
    void onTopMoved(int distance);
  }

  public void setOnTopMovedListener(@Nullable OnTopMovedListener listener) {
    onTopMovedListener = listener;
  }

  public int getTopSafeOffset() {
    return topSafeOffset;
  }

  public void setPageController(PageController controller) {
    this.pageController = controller;
  }

  public void setVerses(@NonNull QuranDisplayData quranDisplayData,
                        @NonNull List<LocalTranslation> translations,
                        @NonNull List<QuranAyahInfo> verses) {

    List<TranslationViewRow> rows = new ArrayList<>();
    int currentSura = -1;
    boolean wantTranslationHeaders = translations.size() > 1;
    for (int i = 0, size = verses.size(); i < size; i++) {
      QuranAyahInfo verse = verses.get(i);
      int sura = verse.getSura();
      if (sura != currentSura) {
        rows.add(new TranslationViewRow(TranslationViewRow.Type.SURA_HEADER, verse,
            quranDisplayData.getSuraName(getContext(), sura, true)));
        currentSura = sura;
      }

      if (verse.getAyah() == 1 && sura != 1 && sura != 9) {
        rows.add(new TranslationViewRow(TranslationViewRow.Type.BASMALLAH, verse));
      }

      rows.add(new TranslationViewRow(TranslationViewRow.Type.VERSE_NUMBER, verse));

      if (verse.getArabicText() != null) {
        rows.add(new TranslationViewRow(TranslationViewRow.Type.QURAN_TEXT, verse));
      }

      List<AyahTranslation> ayahTranslations = verse.getTranslations();
      for (int j = 0; j < ayahTranslations.size(); j++) {
        final AyahTranslation ayahTranslation = ayahTranslations.get(j);
        final LocalTranslation translation = ayahTranslation.getTranslation();
        if (wantTranslationHeaders) {
          rows.add(new TranslationViewRow(TranslationViewRow.Type.TRANSLATOR,
              verse,
              translation.resolveTranslatorName(), j));
        }
        rows.add(new TranslationViewRow(
            TranslationViewRow.Type.TRANSLATION_TEXT, verse, ayahTranslation.getText(), j,
            ayahTranslation.getLink(),
            ayahTranslation.getLinkPageNumber(),
            "ar".equals(translation.getLanguageCode()),
            ayahTranslation.getAyat(),
            ayahTranslation.getFootnotes()
        ));
      }

      rows.add(new TranslationViewRow(TranslationViewRow.Type.SPACER, verse));
    }

    // keep the reader's place by ayah, since changing translations changes the number of rows
    if (anchorRow == null) {
      final int anchor = translationAdapter.anchorPosition(
          layoutManager.findFirstVisibleItemPosition(), layoutManager.findLastVisibleItemPosition());
      final View anchorView = layoutManager.findViewByPosition(anchor);
      if (anchorView != null) {
        anchorRow = translationAdapter.rowAt(anchor);
        anchorTop = layoutManager.getDecoratedTop(anchorView);
      }
    }
    translationAdapter.setData(rows);
    translationAdapter.notifyDataSetChanged();
    if (anchorRow == null && restoredPlace != null) {
      anchorRow = translationAdapter.rowAt(restoredPlace);
      anchorTop = PLACE_TOP;
    }
    if (anchorRow != null) {
      scrollToAnchor();
      // setData also posts a scroll to the highlighted ayah
      post(() -> {
        scrollToAnchor();
        anchorRow = null;
      });
    }
  }

  private void scrollToAnchor() {
    if (anchorRow != null) {
      layoutManager.scrollToPositionWithOffset(translationAdapter.positionOf(anchorRow), anchorTop);
    }
  }

  public void refresh(@NonNull QuranSettings quranSettings) {
    translationAdapter.refresh(quranSettings);
  }

  public void setAyahIndicators(@NonNull Map<SuraAyah, AyahIndicators> indicators) {
    translationAdapter.setAyahIndicators(indicators);
  }

  public void setTranslationClickedListener(OnClickListener listener) {
    onClickListener = listener;
  }

  @Override
  public void onJumpToAyah(@NonNull SuraAyah target, int page) {
    final Context context = getContext();
    ((QuranApplication) context.getApplicationContext()).getApplicationComponent()
        .quranNavigatorFactory().create(context).jumpTo(target);
  }

  public void highlightAyah(SuraAyah suraAyah, int ayahId, HighlightType highlightType) {
    if (highlightType.equals(HighlightTypes.SELECTION)) {
      selectedAyah = suraAyah;
      selectedAyahId = ayahId;
    } else if (selectedAyah != null) {
      hideMenu();
    }

    if (shouldHandleHighlightType(highlightType)) {
      translationAdapter.setHighlightedAyah(ayahId, highlightType);
    }
  }

  private boolean shouldHandleHighlightType(HighlightType highlightType) {
    return highlightType.equals(HighlightTypes.AUDIO) || highlightType.equals(HighlightTypes.SELECTION);
  }

  private void hideMenu() {
    pageController.endAyahMode();
  }

  public void unhighlightAyah(HighlightType highlightType) {
    if (highlightType.equals(HighlightTypes.SELECTION)) {
      selectedAyah = null;
      selectedAyahId = -1;
    }

    if (shouldHandleHighlightType(highlightType)) {
      translationAdapter.unhighlight();
      if (selectedAyah != null) {
        // imples that it's not selection, so let's reselect the selected ayah
        translationAdapter.setHighlightedAyah(selectedAyahId, HighlightTypes.SELECTION);
      }
    }
  }

  public void unhighlightAyat(HighlightType highlightType) {
    if (selectedAyah != null && highlightType.equals(HighlightTypes.SELECTION)) {
      selectedAyah = null;
      selectedAyahId = -1;
    }

    if (shouldHandleHighlightType(highlightType)) {
      translationAdapter.unhighlight();
      if (selectedAyah != null) {
        // imples that it's not selection, so let's reselect the selected ayah
        translationAdapter.setHighlightedAyah(selectedAyahId, HighlightTypes.SELECTION);
      }
    }
  }

  public boolean showJump(int ayahId) {
    return translationAdapter.showJump(ayahId);
  }

  public void hideJump() {
    translationAdapter.hideJump();
  }

  @Override
  public void onClick(View v) {
    if (selectedAyah != null) {
      hideMenu();
      selectedAyah = null;
      selectedAyahId = -1;
      return;
    }

    if (onClickListener != null) {
      onClickListener.onClick(v);
    }
  }

  @Nullable
  public QuranAyahInfo getQuranAyahInfo(int sura, int ayah) {
    if (selectedAyah != null && selectedAyah.sura == sura && selectedAyah.ayah == ayah) {
      return translationAdapter.highlightedAyahInfo();
    } else {
      return null;
    }
  }

  public SelectionIndicator getToolbarPosition(int sura, int ayah) {
    int[] versePopupPosition = translationAdapter.getSelectedVersePopupPosition(sura, ayah);
    if (versePopupPosition != null) {
      return getToolbarPosition(versePopupPosition);
    }
    return SelectionIndicator.None.INSTANCE;
  }

  private SelectionIndicator getToolbarPosition(int[] versePopupPosition) {
    final int[] location = new int[2];
    getLocationInWindow(location);
    return new SelectionIndicator.SelectedPointPosition(
        location[0] + getPaddingLeft() + versePopupPosition[0],
        location[1] + versePopupPosition[1],
        0f,
        0f
    );
  }

  @Override
  public void onVerseSelected(@NonNull QuranAyahInfo ayahInfo) {
    final SuraAyah suraAyah = ayahInfo.asSuraAyah();
    if (selectedAyah != null) {
      final boolean isUnselectingSelectedVerse = selectedAyah.equals(suraAyah);
      hideMenu();
      if (isUnselectingSelectedVerse) {
        return;
      }
    } else {
      // hide the menu because the previous page might have had
      // something selected here (which would break selection).
      hideMenu();
    }

    pressedAyah = suraAyah;
    pageController.handleLongPress(suraAyah);
  }

  /** Where the reader is, or will be once the verses load. Null at the top of the page. */
  @Nullable
  public TranslationPlace getPlace() {
    if (translationRecycler.getChildCount() == 0) {
      return restoredPlace;
    }
    final View row = translationRecycler.findChildViewUnder(translationRecycler.getWidth() / 2f, PLACE_TOP);
    if (row == null || !translationRecycler.canScrollVertically(-1)) {
      return null;
    }
    return translationAdapter.placeAt(translationRecycler.getChildLayoutPosition(row));
  }

  public void restorePlace(@Nullable TranslationPlace place) {
    restoredPlace = place;
  }
}
