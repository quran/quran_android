package com.quran.labs.androidquran.hybrid

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import com.quran.data.core.QuranInfo
import com.quran.labs.androidquran.base.TestApplication
import com.quran.labs.androidquran.common.ui.core.AppThemeStyle
import com.quran.labs.androidquran.common.ui.core.BitmapPoolTrimRegistry
import com.quran.labs.androidquran.data.QuranDataProvider
import com.quran.labs.androidquran.data.QuranDisplayData
import com.quran.labs.androidquran.fakes.FakeBookmarksDao
import com.quran.labs.androidquran.fakes.FakeQuranFileUtils
import com.quran.labs.androidquran.fakes.FakeTranslationsDBAdapter
import com.quran.labs.androidquran.hybrid.contract.RecentSearchRepository
import com.quran.labs.androidquran.hybrid.hub.HubIndexSegment
import com.quran.labs.androidquran.hybrid.hub.HybridIndexAdapter
import com.quran.labs.androidquran.hybrid.hub.HybridIndexRow
import com.quran.labs.androidquran.hybrid.hub.SuraIndexItem
import com.quran.labs.androidquran.hybrid.search.AyahSearchHit
import com.quran.labs.androidquran.hybrid.search.HighlightSpanRange
import com.quran.labs.androidquran.hybrid.search.HybridBookmarkToggler
import com.quran.labs.androidquran.hybrid.search.HybridSearchAdapter
import com.quran.labs.androidquran.hybrid.search.HybridSearchEngine
import com.quran.labs.androidquran.hybrid.search.HybridSearchHighlighter
import com.quran.labs.androidquran.hybrid.search.HybridSearchRow
import com.quran.labs.androidquran.hybrid.search.HybridSearchScope
import com.quran.labs.androidquran.hybrid.search.NativeHybridSearchView
import com.quran.labs.androidquran.hybrid.search.SuraSearchIndex
import com.quran.labs.androidquran.hybrid.ui.HybridViewPalette
import com.quran.labs.androidquran.hybrid.ui.RubElHizbView
import com.quran.labs.androidquran.hybrid.ui.VectorPathDrawable
import com.quran.labs.androidquran.pages.data.madani.MadaniDataSource
import com.quran.labs.androidquran.ui.QuranActivity
import com.quran.mobile.translation.model.LocalTranslation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = TestApplication::class, sdk = [33])
class HubAndSearchPerfOptimizationTest {

  private lateinit var context: Context

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    RubElHizbView.clearMedallionFrameCache()
    FakeTafsirProvider.reset()
  }

  @After
  fun tearDown() {
    RubElHizbView.clearMedallionFrameCache()
    FakeTafsirProvider.reset()
  }

  @Test
  fun `RubElHizbView caches shared medallion frame bitmap across instances and clears on BitmapPoolTrimRegistry trim`() {
    val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    val palette = HybridViewPalette.from(AppThemeStyle.BEIGE, isDark = false)

    val viewA = RubElHizbView(activity).apply {
      setSizeDp(38f)
      applyPalette(palette)
      setNumber(1)
    }
    val viewB = RubElHizbView(activity).apply {
      setSizeDp(38f)
      applyPalette(palette)
      setNumber(114)
    }

    val spec = View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.AT_MOST)
    viewA.measure(spec, spec)
    viewA.layout(0, 0, viewA.measuredWidth, viewA.measuredHeight)
    viewB.measure(spec, spec)
    viewB.layout(0, 0, viewB.measuredWidth, viewB.measuredHeight)

    val outBmp = Bitmap.createBitmap(viewA.measuredWidth, viewA.measuredHeight, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(outBmp)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(0)

    viewA.draw(canvas)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(1)

    // Second instance with same size & palette reuses the exact single cached frame entry
    viewB.draw(canvas)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(1)

    // Switching palette creates a distinct cache entry
    viewB.applyPalette(HybridViewPalette.from(AppThemeStyle.BLUE, isDark = true))
    viewB.draw(canvas)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(2)

    // Memory trim clears the cache cleanly
    BitmapPoolTrimRegistry.clearAll()
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(0)
    outBmp.recycle()
  }

  @Test
  fun `StaticLayoutVerseView caches highlight rects across draws and invalidates on range change`() {
    val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    val palette = HybridViewPalette.from(AppThemeStyle.BEIGE, isDark = false)
    val view = HybridSearchAdapter.StaticLayoutVerseView(activity)

    val text = "بسم الله الرحمن الرحيم"
    val ranges1 = listOf(HighlightSpanRange(4, 8))
    val ranges2 = listOf(HighlightSpanRange(9, 15))
    val spanned1 = HybridSearchHighlighter.buildForegroundHighlightedSpan(text, ranges1, palette.searchHighlight)
    val paint = TextPaint().apply { textSize = 36f }
    val layout = StaticLayout.Builder.obtain(spanned1, 0, spanned1.length, paint, 400)
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setMaxLines(Int.MAX_VALUE)
      .build()

    view.setPrebuiltContent(spanned1, layout, ranges1, palette.searchHighlightBg)
    val rectsFirst = view.computeHighlightRectsForTest(layout)
    val rectsSecond = view.computeHighlightRectsForTest(layout)
    assertThat(rectsSecond).isEqualTo(rectsFirst)
    assertThat(view.highlightRectBuildCountForTest()).isEqualTo(1)

    // Changing ranges invalidates cache and recomputes once
    val spanned2 = HybridSearchHighlighter.buildForegroundHighlightedSpan(text, ranges2, palette.searchHighlight)
    view.setPrebuiltContent(spanned2, layout, ranges2, palette.searchHighlightBg)
    view.computeHighlightRectsForTest(layout)
    assertThat(view.highlightRectBuildCountForTest()).isEqualTo(2)
  }

  @Test
  fun `HybridSearchEngine prebuilds Tafsir StaticLayouts and evicts them on width change and clear`() = runTest {
    val dispatcher = UnconfinedTestDispatcher(testScheduler)
    val engineScope = CoroutineScope(dispatcher + SupervisorJob())
    val quranInfo = QuranInfo(MadaniDataSource())
    val quranDisplayData = QuranDisplayData(quranInfo)
    val translationsAdapter = FakeTranslationsDBAdapter().apply {
      setTranslations(
        listOf(
          LocalTranslation(
            id = 1L,
            filename = "quran.ar.muyassar.db",
            name = "التفسير الميسر",
            translator = "الميسر",
            languageCode = "ar"
          )
        )
      )
    }
    val prefs = context.getSharedPreferences("perf_opt_tafsir_test", Context.MODE_PRIVATE)
    prefs.edit().clear().commit()

    FakeTafsirProvider.cursorFactory = {
      MatrixCursor(arrayOf("_id", "sura", "ayah", "text", "translator_name", "translation_id", "language_code")).apply {
        for (ayah in 1..15) {
          addRow(
            arrayOf<Any>(
              ayah.toLong(),
              2,
              ayah,
              "تفسير <font color=\"-13388315\">الله</font> الآية رقم $ayah",
              "التفسير الميسر",
              1L,
              "ar"
            )
          )
        }
      }
    }
    Robolectric.buildContentProvider(FakeTafsirProvider::class.java)
      .create(QuranDataProvider.SEARCH_URI.authority!!)

    try {
      val engine = HybridSearchEngine(
        context = context,
        quranInfo = quranInfo,
        quranDisplayData = quranDisplayData,
        quranFileUtils = FakeQuranFileUtils.create(context),
        translationsDBAdapter = translationsAdapter,
        recentSearchRepository = RecentSearchRepository(prefs),
        hybridBookmarkToggler = HybridBookmarkToggler(FakeBookmarksDao()),
        scope = engineScope,
        ioDispatcher = dispatcher,
        computeDispatcher = dispatcher
      )
      engine.updateExpectedVerseAvailWidthPx(640)
      engine.submitQuery("الله", scopeOverride = HybridSearchScope.TAFSIR)

      val state = engine.uiState.value
      assertThat(state.tafsirHits).hasSize(15)
      assertThat(state.tafsirHits.first().ayahRefLabel).isNotEmpty()
      assertThat(state.tafsirHits.first().pageLabel).isNotEmpty()
      assertThat(state.tafsirHits.first().precomputedNativeText).isNotNull()
      assertThat(engine.tafsirLayoutCacheCountForTest()).isEqualTo(15)
      assertThat(engine.tafsirHighlightRectsCacheCountForTest()).isEqualTo(15)
      assertThat(engine.getCachedTafsirStaticLayout(state.tafsirHits.first().stableKey)).isNotNull()
      assertThat(engine.getCachedTafsirHighlightRects(state.tafsirHits.first().stableKey)).isNotNull()

      engine.updateExpectedVerseAvailWidthPx(720)
      assertThat(engine.tafsirLayoutCacheCountForTest()).isEqualTo(0)
      assertThat(engine.tafsirHighlightRectsCacheCountForTest()).isEqualTo(0)

      engine.submitQuery("الله", scopeOverride = HybridSearchScope.TAFSIR)
      assertThat(engine.tafsirLayoutCacheCountForTest()).isEqualTo(15)
      assertThat(engine.tafsirHighlightRectsCacheCountForTest()).isEqualTo(15)

      engine.clearStaticLayoutCache()
      assertThat(engine.tafsirLayoutCacheCountForTest()).isEqualTo(0)
      assertThat(engine.tafsirHighlightRectsCacheCountForTest()).isEqualTo(0)
    } finally {
      engineScope.cancel()
    }
  }

  @Test
  fun `NativeHybridSearchView supports initialPalette constructor and keeps searchBar at LAYER_TYPE_NONE at rest and after unbind`() {
    val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    val palette = HybridViewPalette.from(AppThemeStyle.GREEN, isDark = true, oled = true)
    val searchView = NativeHybridSearchView(activity, initialPalette = palette)
    val searchBar = searchView.getChildAt(0)

    assertThat(searchBar.layerType).isEqualTo(View.LAYER_TYPE_NONE)
    searchView.setStaticSearchBarLayerEnabled(true)
    assertThat(searchBar.layerType).isEqualTo(View.LAYER_TYPE_HARDWARE)

    searchView.unbind()
    assertThat(searchBar.layerType).isEqualTo(View.LAYER_TYPE_NONE)
  }

  @Test
  fun `SuraSearchIndex normalizeLatin without regex matches diacritics, punctuation, and ASCII fast path`() {
    assertThat(SuraSearchIndex.normalizeLatin("Al-Fātiḥah")).isEqualTo("al fatihah")
    assertThat(SuraSearchIndex.normalizeLatin("Āl ‘Imrān")).isEqualTo("al imran")
    assertThat(SuraSearchIndex.normalizeLatin("Al-Kahf")).isEqualTo("al kahf")
    assertThat(SuraSearchIndex.normalizeLatin("Ya_Sin  36")).isEqualTo("ya sin 36")
  }

  @Test
  fun `HybridIndexAdapter SegmentBarViewHolder keeps background callback attached across segment transitions`() {
    val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    val palette = HybridViewPalette.from(AppThemeStyle.BEIGE, isDark = false)
    val adapter = HybridIndexAdapter(
      onContinueReading = {},
      onOpenWirdGoal = {},
      onSegmentSelected = {},
      onOpenPage = {}
    )
    adapter.updatePalette(palette)
    adapter.submitRows(
      listOf(
        HybridIndexRow.SegmentBar(HubIndexSegment.JUZ),
        HybridIndexRow.SurahRow(
          SuraIndexItem(
            sura = 1,
            name = "الفاتحة",
            metaText = "مكية  ٧ آيات",
            startPage = 1,
            juz = 1,
            isMakki = true,
            ayahCount = 7
          )
        )
      ),
      HubIndexSegment.JUZ
    )

    val rv = RecyclerView(activity)
    val segHolder = adapter.onCreateViewHolder(rv, adapter.getItemViewType(0))
    adapter.onBindViewHolder(segHolder, 0)
    val segContainer = segHolder.itemView as LinearLayout
    val surasTab = segContainer.getChildAt(0) as TextView
    val juzTab = segContainer.getChildAt(1) as TextView
    assertThat(juzTab.isSelected).isTrue()
    assertThat(juzTab.background.callback).isSameInstanceAs(juzTab)

    // Switch backwards from JUZ (index 1) -> SURAS (index 0); SURAS background callback must stay attached!
    adapter.submitRows(listOf(HybridIndexRow.SegmentBar(HubIndexSegment.SURAS)), HubIndexSegment.SURAS)
    adapter.onBindViewHolder(segHolder, 0)
    assertThat(surasTab.isSelected).isTrue()
    assertThat(juzTab.isSelected).isFalse()
    assertThat(surasTab.background.callback).isSameInstanceAs(surasTab)
  }

  @Test
  fun `cold-start Hub bitmap and medallion prewarm populates caches and clears on trim`() {
    BitmapPoolTrimRegistry.clearAll()
    val palette = HybridViewPalette.from(AppThemeStyle.BEIGE, isDark = false)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(0)

    VectorPathDrawable.prewarmHubBitmaps(context, palette)
    RubElHizbView.prewarmMedallionFrame(context, palette)
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(1)

    BitmapPoolTrimRegistry.clearAll()
    assertThat(RubElHizbView.medallionFrameCacheSizeForTest()).isEqualTo(0)
  }

  @Test
  fun `StaticLayoutVerseView uses prebuilt highlight rects without UI build and never mutates shared array`() {
    val activity = Robolectric.buildActivity(FragmentActivity::class.java).setup().get()
    val palette = HybridViewPalette.from(AppThemeStyle.BEIGE, isDark = false)
    val view = HybridSearchAdapter.StaticLayoutVerseView(activity)

    val text = "بسم الله الرحمن الرحيم"
    val ranges1 = listOf(HighlightSpanRange(4, 8))
    val ranges2 = listOf(HighlightSpanRange(9, 15))
    val spanned1 = HybridSearchHighlighter.buildForegroundHighlightedSpan(text, ranges1, palette.searchHighlight)
    val paint = TextPaint().apply { textSize = 36f }
    val layout = StaticLayout.Builder.obtain(spanned1, 0, spanned1.length, paint, 400)
      .setAlignment(Layout.Alignment.ALIGN_NORMAL)
      .setMaxLines(Int.MAX_VALUE)
      .build()

    val prebuilt = floatArrayOf(10f, 2f, 50f, 22f)
    val expectedPrebuiltCopy = prebuilt.copyOf()
    view.setPrebuiltContent(
      newText = spanned1,
      layout = layout,
      ranges = ranges1,
      highlightBg = palette.searchHighlightBg,
      prebuiltHighlightRects = prebuilt
    )

    val rects = view.computeHighlightRectsForTest(layout)
    assertThat(view.highlightRectBuildCountForTest()).isEqualTo(0)
    assertThat(rects).containsExactly(RectF(10f, 2f, 50f, 22f))

    // Rebinding the recycled view without prebuilt rects computes into private scratch storage
    // and must never mutate the shared cached FloatArray from the previous card.
    val spanned2 = HybridSearchHighlighter.buildForegroundHighlightedSpan(text, ranges2, palette.searchHighlight)
    view.setPrebuiltContent(
      newText = spanned2,
      layout = layout,
      ranges = ranges2,
      highlightBg = palette.searchHighlightBg,
      prebuiltHighlightRects = null
    )
    view.computeHighlightRectsForTest(layout)
    assertThat(view.highlightRectBuildCountForTest()).isEqualTo(1)
    assertThat(prebuilt).isEqualTo(expectedPrebuiltCopy)
  }

  @Test
  fun `v7 Search responsiveness constants, disjoint adapter replacement, and Hub housekeeping delay stay within budget`() {
    assertThat(HybridSearchEngine.INITIAL_SYNC_PREBUILD_COUNT).isEqualTo(6)
    assertThat(HybridSearchEngine.TYPING_DEBOUNCE_MS).isEqualTo(110L)
    assertThat(QuranActivity.POST_START_HOUSEKEEPING_DELAY_MS).isAtLeast(5000L)

    val adapter = HybridSearchAdapter(
      onOpenPage = { _, _, _ -> },
      onPlayAyah = { _, _ -> },
      onToggleBookmark = { _, _, _ -> },
      onDownloadArabicDb = {},
      onOpenTranslationManager = {}
    )
    fun row(id: Long, sura: Int, ayah: Int, bookmarked: Boolean = false): HybridSearchRow.AyahCard {
      return HybridSearchRow.AyahCard(
        hit = AyahSearchHit(
          id = id,
          sura = sura,
          ayah = ayah,
          page = 1,
          suraName = "الفاتحة",
          text = "بسم الله الرحمن الرحيم",
          highlightRanges = emptyList(),
          isArabic = true
        ),
        isBookmarked = bookmarked
      )
    }

    val queryARows = (1..5).map { idx -> row(idx.toLong(), 1, idx) }
    val queryBRows = (10..14).map { idx -> row(idx.toLong(), 2, idx) }

    adapter.submitList(queryARows)
    assertThat(adapter.itemCount).isEqualTo(5)
    assertThat(adapter.getItemId(0)).isEqualTo(queryARows[0].stableId)

    // Disjoint query replacement skips O(N*M) DiffUtil while updating list cleanly
    adapter.submitList(queryBRows)
    assertThat(adapter.itemCount).isEqualTo(5)
    assertThat(adapter.getItemId(0)).isEqualTo(queryBRows[0].stableId)

    // Single-item bookmark update still flows through DiffUtil cleanly
    val toggled = queryBRows.mapIndexed { idx, card ->
      if (idx == 1) card.copy(isBookmarked = true) else card
    }
    adapter.submitList(toggled)
    assertThat((adapter.getItem(1) as HybridSearchRow.AyahCard).isBookmarked).isTrue()
  }

  class FakeTafsirProvider : ContentProvider() {
    override fun onCreate(): Boolean = true
    override fun query(
      uri: Uri,
      projection: Array<out String>?,
      selection: String?,
      selectionArgs: Array<out String>?,
      sortOrder: String?
    ): Cursor? = cursorFactory?.invoke()

    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
      @Volatile
      var cursorFactory: (() -> Cursor?)? = null

      fun reset() {
        cursorFactory = null
      }
    }
  }
}
