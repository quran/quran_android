package com.quran.labs.androidquran.ui.helpers;

import androidx.annotation.ColorRes;
import androidx.annotation.DrawableRes;

import com.quran.data.model.bookmark.Bookmark;
import com.quran.data.model.bookmark.ReadingBookmarkType;
import com.quran.data.model.bookmark.Tag;
import com.quran.data.model.highlight.HighlightColor;

import java.util.Map;
import kotlin.time.Instant;

public class QuranRow {

  // Row Types
  public static final int NONE = 0;
  public static final int HEADER = 1;
  public static final int PAGE_BOOKMARK = 2;
  public static final int AYAH_BOOKMARK = 3;
  public static final int COLLECTION = 4;
  public static final int PAGE_READING_BOOKMARK = 5;
  public static final int AYAH_READING_BOOKMARK = 6;
  public static final int HIGHLIGHTS = 7;
  public static final int HIGHLIGHTED_AYAH = 8;
  public static final int HIGHLIGHTS_HEADER = 9;
  public static final int ALL_SAVED_AYAHS = 10;
  public static final int SAVED_AYAHS_HEADER = 11;
  public static final int READING_BOOKMARKS_HEADER = 12;
  public static final int SECTION_HEADER = 13;

  public int sura;
  public int ayah;
  public int page;
  public String text;
  public boolean isUthmaniText;
  public boolean isSuraList;
  public String metadata;
  public Instant time;
  public int rowType;
  public Integer imageResource;
  public Integer imageFilterColorResource;
  public String imageContentDescription;
  public Integer juzType;
  public String juzOverlayText;

  // For Bookmarks
  public Tag collection;
  public String bookmarkId;
  public Bookmark bookmark;

  public Integer itemCount;
  public Map<HighlightColor, Integer> highlightCounts;
  public ReadingBookmarkType readingBookmarkType;

  public static class Builder {
    private String text;
    private boolean isUthmaniText;
    private boolean isSuraList;
    private String metadata;
    private Instant time;
    private int sura;
    private int ayah;
    private int page;
    private int rowType = NONE;
    private Integer imageResource;
    private Integer juzType;
    private Tag collection;
    private String bookmarkId;
    private String juzOverlayText;
    private Integer imageFilterColorResource;
    private String imageContentDescription;
    private Bookmark bookmark;
    private Integer itemCount;
    private Map<HighlightColor, Integer> highlightCounts;
    private ReadingBookmarkType readingBookmarkType;

    public Builder withType(int type) {
      rowType = type;
      return this;
    }

    public Builder withText(String text) {
      this.text = text;
      this.isUthmaniText = false;
      this.isSuraList = false;
      return this;
    }

    public Builder withSuraList(String text) {
      withText(text);
      this.isSuraList = true;
      return this;
    }

    public Builder withUthmaniText(String text) {
      withText(text);
      this.isUthmaniText = true;
      return this;
    }

    public Builder withMetadata(String metadata) {
      this.metadata = metadata;
      return this;
    }

    public Builder withTime(Instant time) {
      this.time = time;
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

    public Builder withCollection(Tag collection) {
      this.collection = collection;
      return this;
    }

    public Builder withItemCount(int itemCount) {
      this.itemCount = itemCount;
      return this;
    }

    public Builder withHighlightCounts(Map<HighlightColor, Integer> highlightCounts) {
      this.highlightCounts = highlightCounts;
      return this;
    }

    public Builder withReadingBookmarkType(ReadingBookmarkType readingBookmarkType) {
      this.readingBookmarkType = readingBookmarkType;
      return this;
    }

    public QuranRow build() {
      return new QuranRow(text, isUthmaniText, isSuraList, metadata, time, rowType, sura,
          ayah, page, imageResource, imageFilterColorResource, imageContentDescription, juzType,
          juzOverlayText, bookmarkId, collection, bookmark, itemCount,
          highlightCounts, readingBookmarkType);
    }
  }

  private QuranRow(String text, boolean isUthmaniText, boolean isSuraList, String metadata, Instant time, int rowType,
      int sura, int ayah, int page, Integer imageResource, Integer filterColorResource,
      String imageContentDescription, Integer juzType, String juzOverlayText, String bookmarkId,
      Tag collection, Bookmark bookmark, Integer itemCount,
      Map<HighlightColor, Integer> highlightCounts, ReadingBookmarkType readingBookmarkType) {
    this.text = text;
    this.isUthmaniText = isUthmaniText;
    this.isSuraList = isSuraList;
    this.rowType = rowType;
    this.sura = sura;
    this.ayah = ayah;
    this.page = page;
    this.metadata = metadata;
    this.time = time;
    this.imageResource = imageResource;
    this.imageFilterColorResource = filterColorResource;
    this.imageContentDescription = imageContentDescription;
    this.juzType = juzType;
    this.juzOverlayText = juzOverlayText;
    this.collection = collection;
    this.bookmarkId = bookmarkId;
    this.bookmark = bookmark;
    this.itemCount = itemCount;
    this.highlightCounts = highlightCounts;
    this.readingBookmarkType = readingBookmarkType;
  }

  public boolean isHeader() {
    return rowType == HEADER || rowType == HIGHLIGHTS_HEADER || rowType == SAVED_AYAHS_HEADER
        || rowType == READING_BOOKMARKS_HEADER || rowType == SECTION_HEADER;
  }

  public boolean isEditableCollection() {
    return collection != null && !collection.isDefault() && !collection.isReadOnly();
  }

  public boolean isBookmark() {
    return rowType == PAGE_BOOKMARK || rowType == AYAH_BOOKMARK;
  }

  public boolean isReadingBookmark() {
    return rowType == PAGE_READING_BOOKMARK || rowType == AYAH_READING_BOOKMARK;
  }

  public boolean isHighlightedAyah() {
    return rowType == HIGHLIGHTED_AYAH;
  }
}
