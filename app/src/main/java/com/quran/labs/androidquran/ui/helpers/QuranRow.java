package com.quran.labs.androidquran.ui.helpers;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;

import com.quran.data.model.bookmark.Bookmark;
import com.quran.data.model.bookmark.ReadingBookmarkType;
import com.quran.data.model.highlight.HighlightColor;

public class QuranRow {

  // Row Types
  public static final int NONE = 0;
  public static final int HEADER = 1;
  public static final int PAGE_BOOKMARK = 2;
  public static final int AYAH_BOOKMARK = 3;
  public static final int BOOKMARK_HEADER = 4;
  public static final int PAGE_READING_BOOKMARK = 5;
  public static final int AYAH_READING_BOOKMARK = 6;
  public static final int HIGHLIGHT_COLOR = 7;
  public static final int HIGHLIGHTED_AYAH = 8;
  public static final int HIGHLIGHTS_HEADER = 9;
  public static final int NOTES_HEADER = 10;

  public int sura;
  public int ayah;
  public int page;
  public String text;
  public boolean isUthmaniText;
  public String metadata;
  public int rowType;
  public Integer imageResource;
  public Integer imageFilterColorResource;
  public String imageContentDescription;
  public Integer juzType;
  public String juzOverlayText;
  public long dateAddedInMillis;

  // For Bookmarks
  public String tagId;
  public String bookmarkId;
  public Bookmark bookmark;

  public Integer itemCount;
  public boolean isCollapsible;
  public boolean isCollapsed;
  // a collection users can't rename or delete: the system collections (Favorites) and the color
  // collections older Quran.com apps created
  public boolean isReadOnlyCollection;

  public HighlightColor highlightColor;
  public ReadingBookmarkType readingBookmarkType;

  public static class Builder {
    private String text;
    private boolean isUthmaniText;
    private String metadata;
    private int sura;
    private int ayah;
    private int page;
    private int rowType = NONE;
    private Integer imageResource;
    private Integer juzType;
    private String tagId;
    private String bookmarkId;
    private String juzOverlayText;
    private long dateAddedInMillis;
    private Integer imageFilterColorResource;
    private String imageContentDescription;
    private Bookmark bookmark;
    private Integer itemCount;
    private boolean isCollapsible;
    private boolean isCollapsed;
    private boolean isReadOnlyCollection;
    private HighlightColor highlightColor;
    private ReadingBookmarkType readingBookmarkType;

    public Builder withType(int type) {
      rowType = type;
      return this;
    }

    public Builder withText(String text) {
      this.text = text;
      this.isUthmaniText = false;
      return this;
    }

    public Builder withUthmaniText(String text) {
      this.text = text;
      this.isUthmaniText = true;
      return this;
    }

    public Builder withMetadata(String metadata) {
      this.metadata = metadata;
      return this;
    }

    public Builder withBookmark(Bookmark bookmark) {
      if (!bookmark.isPageBookmark()) {
        sura = bookmark.getSura();
        ayah = bookmark.getAyah();
      }
      page = bookmark.getPage();
      this.bookmark = bookmark;
      bookmarkId = bookmark.getId();
      return this;
    }

    public Builder withSura(int sura) {
      this.sura = sura;
      return this;
    }

    /**
     * Sets the ayah number for rows that navigate to a specific ayah without owning a Bookmark.
     */
    public Builder withAyah(int ayah) {
      this.ayah = ayah;
      return this;
    }

    public Builder withPage(int page) {
      this.page = page;
      return this;
    }

    public Builder withImageResource(@DrawableRes int resId) {
      imageResource = resId;
      return this;
    }

    public Builder withImageOverlayColorResource(@ColorRes int colorResource) {
      imageFilterColorResource = colorResource;
      return this;
    }

    public Builder withImageContentDescription(String contentDescription) {
      imageContentDescription = contentDescription;
      return this;
    }

    public Builder withJuzType(int juzType) {
      this.juzType = juzType;
      return this;
    }

    public Builder withJuzOverlayText(String text) {
      juzOverlayText = text;
      return this;
    }

    public Builder withTagId(String id) {
      tagId = id;
      return this;
    }

    public Builder withDate(long timeStamp) {
      dateAddedInMillis = timeStamp * 1000;
      return this;
    }

    public Builder withItemCount(int itemCount) {
      this.itemCount = itemCount;
      return this;
    }

    public Builder withCollapsedState(boolean isCollapsed) {
      this.isCollapsible = true;
      this.isCollapsed = isCollapsed;
      return this;
    }

    public Builder withReadOnlyCollection(boolean isReadOnlyCollection) {
      this.isReadOnlyCollection = isReadOnlyCollection;
      return this;
    }

    public Builder withHighlightColor(HighlightColor highlightColor) {
      this.highlightColor = highlightColor;
      return this;
    }

    public Builder withReadingBookmarkType(ReadingBookmarkType readingBookmarkType) {
      this.readingBookmarkType = readingBookmarkType;
      return this;
    }

    public QuranRow build() {
      return new QuranRow(text, isUthmaniText, metadata, rowType, sura,
          ayah, page, imageResource, imageFilterColorResource, imageContentDescription, juzType,
          juzOverlayText, bookmarkId, tagId, bookmark, dateAddedInMillis, itemCount,
          isCollapsible, isCollapsed, isReadOnlyCollection, highlightColor, readingBookmarkType);
    }
  }

  private QuranRow(String text, boolean isUthmaniText, String metadata, int rowType,
      int sura, int ayah, int page, Integer imageResource, Integer filterColorResource,
      String imageContentDescription, Integer juzType, String juzOverlayText, String bookmarkId,
      String tagId, Bookmark bookmark,
                   long dateAddedInMillis, Integer itemCount, boolean isCollapsible,
                   boolean isCollapsed, boolean isReadOnlyCollection,
                   HighlightColor highlightColor, ReadingBookmarkType readingBookmarkType) {
    this.text = text;
    this.isUthmaniText = isUthmaniText;
    this.rowType = rowType;
    this.sura = sura;
    this.ayah = ayah;
    this.page = page;
    this.metadata = metadata;
    this.imageResource = imageResource;
    this.imageFilterColorResource = filterColorResource;
    this.imageContentDescription = imageContentDescription;
    this.juzType = juzType;
    this.juzOverlayText = juzOverlayText;
    this.tagId = tagId;
    this.bookmarkId = bookmarkId;
    this.bookmark = bookmark;
    this.dateAddedInMillis = dateAddedInMillis;
    this.itemCount = itemCount;
    this.isCollapsible = isCollapsible;
    this.isCollapsed = isCollapsed;
    this.isReadOnlyCollection = isReadOnlyCollection;
    this.highlightColor = highlightColor;
    this.readingBookmarkType = readingBookmarkType;
  }

  public boolean isHeader() {
    return rowType == HEADER || isBookmarkHeader() || isHighlightsHeader() || isNotesHeader();
  }

  public boolean isNotesHeader() {
    return rowType == NOTES_HEADER;
  }

  public boolean isHighlightsHeader() {
    return rowType == HIGHLIGHTS_HEADER;
  }

  public boolean isBookmarkHeader() {
    return rowType == BOOKMARK_HEADER;
  }

  public boolean isEditableCollectionHeader() {
    return isBookmarkHeader() && tagId != null && !isReadOnlyCollection;
  }

  public boolean isBookmark() {
    return rowType == PAGE_BOOKMARK || rowType == AYAH_BOOKMARK;
  }

  public boolean isReadingBookmark() {
    return rowType == PAGE_READING_BOOKMARK || rowType == AYAH_READING_BOOKMARK;
  }

  public boolean isPlacedReadingBookmark() {
    return isReadingBookmark() && readingBookmarkType != null;
  }

  public boolean isAyahBookmark() {
    return rowType == AYAH_BOOKMARK || rowType == AYAH_READING_BOOKMARK;
  }

  public boolean isHighlightColor() {
    return rowType == HIGHLIGHT_COLOR;
  }

  public boolean isHighlightedAyah() {
    return rowType == HIGHLIGHTED_AYAH;
  }
}
