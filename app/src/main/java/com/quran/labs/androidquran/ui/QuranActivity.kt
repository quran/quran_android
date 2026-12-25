package com.quran.labs.androidquran.ui

import android.app.SearchManager
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AlertDialog.Builder
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.view.ActionMode
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.fragment.app.FragmentPagerAdapter
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.viewpager.widget.ViewPager
import com.quran.data.core.QuranInfo
import com.quran.data.model.Page
import com.quran.data.model.SuraAyah
import com.quran.labs.androidquran.AboutUsActivity
import com.quran.labs.androidquran.HelpActivity
import com.quran.labs.androidquran.QuranApplication
import com.quran.labs.androidquran.QuranPreferenceActivity
import com.quran.labs.androidquran.R
import com.quran.labs.androidquran.SearchActivity
import com.quran.labs.androidquran.ShortcutsActivity
import com.quran.labs.androidquran.data.Constants
import com.quran.labs.androidquran.feature.reading.model.LatestPageTracker
import com.quran.labs.androidquran.model.bookmark.LegacyBookmarksMigrator
import com.quran.labs.androidquran.presenter.data.QuranIndexEventLogger
import com.quran.labs.androidquran.presenter.translation.TranslationManagerPresenter
import com.quran.labs.androidquran.service.AudioService
import com.quran.labs.androidquran.ui.fragment.AddTagDialog
import com.quran.labs.androidquran.ui.fragment.AddTagDialog.Companion.newInstance
import com.quran.labs.androidquran.ui.fragment.BookmarksFragment
import com.quran.labs.androidquran.ui.fragment.JumpFragment
import com.quran.labs.androidquran.ui.fragment.JuzListFragment
import com.quran.labs.androidquran.ui.fragment.RandomAyahRangeDialogFragment
import com.quran.labs.androidquran.ui.fragment.SuraListFragment
import com.quran.labs.androidquran.ui.helpers.JumpDestination
import com.quran.labs.androidquran.ui.helpers.QuranNavigator
import com.quran.labs.androidquran.ui.helpers.QuranRow
import com.quran.labs.androidquran.util.AudioUtils
import com.quran.labs.androidquran.util.QuranSettings
import com.quran.labs.androidquran.util.QuranUtils
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.quran.mobile.di.ExtraScreenProvider
import com.quran.mobile.feature.notes.NotesFragment
import dev.zacsweers.metro.Inject
import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers
import io.reactivex.rxjava3.core.Completable
import io.reactivex.rxjava3.disposables.CompositeDisposable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit.MILLISECONDS
import com.quran.mobile.feature.notes.R as NotesR

/**
 * The home screen activity for the app. Displays a toolbar and 4 fragments:
 *
 *  * [SuraListFragment]
 *  * [JuzListFragment]
 *  * [BookmarksFragment]
 *  * [NotesFragment]
 *
 * When this activity is created, it may run a background check to see if updated translations
 * are available, and if so, show a dialog asking the user if they want to download them.
 *
 * This activity is called from several places:
 *  * [com.quran.labs.androidquran.QuranDataActivity]
 *  * [ShortcutsActivity]
 */
class QuranActivity : AppCompatActivity(),
    JumpDestination {
  @Inject lateinit var legacyBookmarksMigrator: LegacyBookmarksMigrator
  private var migrationDialog: AlertDialog? = null
  private var migrationToast: Toast? = null
  private var upgradeDialog: AlertDialog? = null
  private var showedTranslationUpgradeDialog = false
  private var isRtl = false
  private var isPaused = false
  private var searchItem: MenuItem? = null
  private lateinit var bottomNav: BottomNavigationView
  private var supportActionMode: ActionMode? = null
  private val compositeDisposable = CompositeDisposable()

  private val latestPageFlow: Flow<Int> get() = latestPageTracker.latestPage

  private var backStackListener: FragmentManager.OnBackStackChangedListener? = null
  private lateinit var searchItemCollapserCallback: OnBackPressedCallback
  private lateinit var supportActionModeClearingCallback: OnBackPressedCallback

  @Inject lateinit var quranNavigator: QuranNavigator

  @Inject
  lateinit var settings: QuranSettings
  @Inject
  lateinit var audioUtils: AudioUtils
  @Inject
  lateinit var latestPageTracker: LatestPageTracker
  @Inject
  lateinit var translationManagerPresenter: TranslationManagerPresenter
  @Inject
  lateinit var quranIndexEventLogger: QuranIndexEventLogger
  @Inject
  lateinit var extraScreens: Set<@JvmSuppressWildcards ExtraScreenProvider>
  @Inject
  lateinit var quranInfo: QuranInfo

  private var jumpToPageOnResume: Int? = null

  public override fun onCreate(savedInstanceState: Bundle?) {
    enableEdgeToEdge()
    super.onCreate(savedInstanceState)
    val quranApp = application as QuranApplication
    quranApp.applicationComponent
      .activityComponentFactory()
      .generate(this)
      .quranActivityComponentFactory()
      .generate()
      .inject(this)

    registerBackPressedCallbacks()
    setContentView(R.layout.quran_index)
    isRtl = isRtl()

    val root = findViewById<ViewGroup>(R.id.root)
    ViewCompat.setOnApplyWindowInsetsListener(root) { _, windowInsets ->
      val insets = windowInsets.getInsets(
        WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout()
      )
      root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
        topMargin = insets.top
        leftMargin = insets.left
        rightMargin = insets.right
        // the toolbar and bottom navigation live at the bottom of the screen,
        // so reserve space for the navigation/gesture bar as well.
        bottomMargin = insets.bottom
      }

      // if we return WindowInsetsCompat.CONSUMED, the SnackBar won't
      // be properly positioned on Android 29 and below (will be under
      // the navigation bar).
      windowInsets
    }

    val toolbarArea = findViewById<View>(R.id.toolbar_area)
    // lift only the search toolbar above the keyboard; the bottom nav stays hidden
    // while search is expanded (see onCreateOptionsMenu).
    ViewCompat.setOnApplyWindowInsetsListener(toolbarArea) { view, windowInsets ->
      val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
      val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
      val keyboardOverlap = (ime.bottom - systemBars.bottom).coerceAtLeast(0)
      view.updatePadding(0, 0, 0, keyboardOverlap)
      windowInsets
    }

    val tb = findViewById<Toolbar>(R.id.toolbar)
    setSupportActionBar(tb)
    val ab = supportActionBar
    ab?.setTitle(R.string.app_name)

    val pager = findViewById<ViewPager>(R.id.index_pager)
    pager.offscreenPageLimit = 3
    val pagerAdapter = PagerAdapter(supportFragmentManager)
    pager.adapter = pagerAdapter

    bottomNav = findViewById(R.id.bottom_nav)
    // Material BottomNavigationView applies a default elevation that casts a shadow onto
    // the action toolbar below; force a flat surface for both bottom chrome bars.
    listOf(
      findViewById<View>(R.id.bottom_chrome),
      bottomNav,
      findViewById(R.id.toolbar_area),
      findViewById<View>(R.id.toolbar),
    ).forEach { view ->
      ViewCompat.setElevation(view, 0f)
      ViewCompat.setTranslationZ(view, 0f)
    }
    // guards against the page-change -> nav-select -> page-change feedback loop
    var syncingNavSelection = false
    bottomNav.setOnItemSelectedListener { item ->
      if (!syncingNavSelection) {
        pager.currentItem = pagerPositionForMenuItem(item.itemId)
      }
      true
    }
    pager.addOnPageChangeListener(object : ViewPager.SimpleOnPageChangeListener() {
      override fun onPageSelected(position: Int) {
        syncingNavSelection = true
        bottomNav.selectedItemId = menuItemForPagerPosition(position)
        syncingNavSelection = false
      }
    })
    bottomNav.selectedItemId = menuItemForPagerPosition(pager.currentItem)

    val tab = savedInstanceState?.getInt(SI_SELECTED_TAB, SURA_LIST) ?: SURA_LIST
    jumpToPageOnResume = mirrorIfRtl(tab)

    if (savedInstanceState != null) {
      showedTranslationUpgradeDialog = savedInstanceState.getBoolean(
          SI_SHOWED_UPGRADE_DIALOG, false
      )
    }

    val intent = intent
    if (intent != null) {
      val extras = intent.extras
      if (extras != null) {
        if (extras.getBoolean(EXTRA_SHOW_TRANSLATION_UPGRADE, false)) {
          if (!showedTranslationUpgradeDialog && legacyBookmarksMigrator.failure.value == null) {
            showTranslationsUpgradeDialog()
          }
        }
      }
    }
    checkBookmarkMigration()
    updateTranslationsListAsNeeded()
    quranIndexEventLogger.logAnalytics()
  }

  // also covers a restore after process death, which skips QuranDataActivity
  private fun checkBookmarkMigration() {
    lifecycleScope.launch {
      legacyBookmarksMigrator.migrateIfNeeded()
      val action = intent?.action
      if (action != null) {
        // needs the imported reading history
        if (action == ShortcutsActivity.ACTION_JUMP_TO_LATEST) jumpToLastPage()
        return@launch
      }
      lifecycle.withResumed { showBookmarkMigrationDialog() }
    }
  }

  private fun showBookmarkMigrationDialog() {
    val failure = legacyBookmarksMigrator.failure.value ?: return
    if (failure.dismissed || isFinishing) return
    val dismiss = DialogInterface.OnClickListener { _, _ -> legacyBookmarksMigrator.dismiss(failure) }
    val dialog = Builder(this)
      .setTitle(failure.titleRes)
      .setMessage(failure.message(resources))
      .setOnCancelListener { legacyBookmarksMigrator.dismiss(failure) }
    if (failure.damaged) {
      dialog.setPositiveButton(android.R.string.ok, dismiss)
    } else {
      dialog.setNegativeButton(R.string.whats_new_continue, dismiss)
    }
    if (failure.canRetry) {
      dialog.setPositiveButton(R.string.download_retry) { _, _ -> retryBookmarkMigration(failure) }
    }
    migrationDialog = dialog.show()
  }

  internal fun retryBookmarkMigration(failure: LegacyBookmarksMigrator.Failure) {
    migrationToast?.cancel()
    // prompts again if recreation cancels this
    failure.dismissed = false
    lifecycleScope.launch {
      legacyBookmarksMigrator.migrateIfNeeded(failure)
      lifecycle.withResumed {
        // read now, since another screen may have retried meanwhile
        val next = legacyBookmarksMigrator.failure.value
        if (next != null && next.message(resources) != failure.message(resources)) {
          showBookmarkMigrationDialog()
        } else {
          next?.dismissed = true
          // an acknowledged damaged file also ends with nothing to warn about
          val loaded = next == null && !settings.sawDamagedLegacyBookmarksNotice()
          // not a snackbar, which would replace a pending deletion's Undo
          migrationToast = Toast.makeText(
            this@QuranActivity,
            if (loaded) R.string.bookmark_migration_done else R.string.bookmark_migration_still_failing,
            Toast.LENGTH_SHORT
          ).also { it.show() }
        }
      }
    }
  }

  public override fun onResume() {
    super.onResume()
    val isRtl = isRtl()
    if (isRtl != this.isRtl) {
      val i = intent
      finish()
      startActivity(i)
    } else {
      val pageToJumpTo = jumpToPageOnResume
      if (pageToJumpTo != null) {
        findViewById<ViewPager>(R.id.index_pager).currentItem = pageToJumpTo
        jumpToPageOnResume = null
      }

      compositeDisposable.add(
          Completable.timer(500, MILLISECONDS)
              .observeOn(AndroidSchedulers.mainThread())
              .subscribe {
                try {
                  startService(
                    audioUtils.getAudioIntent(this@QuranActivity, AudioService.ACTION_STOP)
                  )
                } catch (_: IllegalStateException) {
                  // do nothing, we might be in the background
                  // onPause should have stopped us from needing this, but it sometimes happens
                }
              }
      )
    }
    isPaused = false
  }

  override fun onPause() {
    compositeDisposable.clear()
    isPaused = true
    super.onPause()
  }

  override fun onDestroy() {
    migrationDialog?.dismiss()
    // only set to handle Android Q memory leaks
    backStackListener?.let {
      supportFragmentManager.removeOnBackStackChangedListener(it)
    }
    super.onDestroy()
  }

  // on back pressed, these are run in reverse order of registration
  private fun registerBackPressedCallbacks() {
    // this block works around a memory leak in Android Q
    // https://issuetracker.google.com/issues/139738913
    if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && isTaskRoot) {
      val enabled = (supportFragmentManager.primaryNavigationFragment?.childFragmentManager?.backStackEntryCount ?: 0) == 0 &&
          supportFragmentManager.backStackEntryCount == 0
      val callback = object : OnBackPressedCallback(enabled) {
        override fun handleOnBackPressed() {
          finishAfterTransition()
        }
      }
      onBackPressedDispatcher.addCallback(this, callback)

      val listener = FragmentManager.OnBackStackChangedListener {
        callback.isEnabled =
          (supportFragmentManager.primaryNavigationFragment?.childFragmentManager?.backStackEntryCount
            ?: 0) == 0 &&
              supportFragmentManager.backStackEntryCount == 0
      }
      backStackListener = listener
      supportFragmentManager.addOnBackStackChangedListener(listener)
    }

    // collapse the search view if it's expanded on back press
    val searchItemExpanded = searchItem?.isActionViewExpanded ?: false
    searchItemCollapserCallback = object : OnBackPressedCallback(searchItemExpanded) {
      override fun handleOnBackPressed() {
        val searchItem = searchItem
        if (searchItem != null && searchItem.isActionViewExpanded) {
          searchItem.collapseActionView()
        }
        // once it's collapsed, disable it
        isEnabled = false
      }
    }

    // clear the action mode if it's active on back press
    val supportActionModeEnabled = supportActionMode != null
    supportActionModeClearingCallback = object : OnBackPressedCallback(supportActionModeEnabled) {
      override fun handleOnBackPressed() {
        supportActionMode?.finish()
      }
    }
  }

  private fun isRtl(): Boolean {
    return QuranUtils.isRtl()
  }

  private fun mirrorIfRtl(index: Int): Int = if (isRtl) TITLES.lastIndex - index else index

  /** Maps a bottom navigation menu item to its ViewPager position (RTL reverses the order). */
  private fun pagerPositionForMenuItem(itemId: Int): Int {
    val logical = when (itemId) {
      R.id.nav_surahs -> SURA_LIST
      R.id.nav_juz -> JUZ2_LIST
      R.id.nav_bookmarks -> BOOKMARKS_LIST
      R.id.nav_notes -> NOTES_LIST
      else -> SURA_LIST
    }
    return mirrorIfRtl(logical)
  }

  /** Maps a ViewPager position to its bottom navigation menu item (RTL reverses the order). */
  private fun menuItemForPagerPosition(position: Int): Int {
    return when (mirrorIfRtl(position)) {
      SURA_LIST -> R.id.nav_surahs
      JUZ2_LIST -> R.id.nav_juz
      BOOKMARKS_LIST -> R.id.nav_bookmarks
      NOTES_LIST -> R.id.nav_notes
      else -> R.id.nav_surahs
    }
  }

  override fun onCreateOptionsMenu(menu: Menu): Boolean {
    super.onCreateOptionsMenu(menu)
    val inflater = menuInflater
    inflater.inflate(R.menu.home_menu, menu)
    searchItem = menu.findItem(R.id.search)
    searchItem?.setOnActionExpandListener(object : MenuItem.OnActionExpandListener {
      override fun onMenuItemActionExpand(item: MenuItem): Boolean {
        searchItemCollapserCallback.isEnabled = true
        bottomNav.visibility = View.GONE
        return true
      }

      override fun onMenuItemActionCollapse(item: MenuItem): Boolean {
        searchItemCollapserCallback.isEnabled = false
        bottomNav.visibility = View.VISIBLE
        return true
      }
    })
    val searchView = searchItem?.actionView as SearchView
    val searchManager = getSystemService(Context.SEARCH_SERVICE) as SearchManager
    searchView.queryHint = getString(R.string.search_hint)
    searchView.setSearchableInfo(
        searchManager.getSearchableInfo(
            ComponentName(this, SearchActivity::class.java)
        )
    )

    // Add additional injected screens (if any)
    extraScreens
      .sortedBy { it.order }
      .forEach { menu.add(Menu.NONE, it.id, Menu.NONE, it.titleResId) }

    return true
  }

  override fun onOptionsItemSelected(item: MenuItem): Boolean {
    when (val itemId = item.itemId) {
      R.id.settings -> {
        startActivity(Intent(this, QuranPreferenceActivity::class.java))
      }
      R.id.last_page -> {
        jumpToLastPage()
      }
      R.id.help -> {
        startActivity(Intent(this, HelpActivity::class.java))
      }
      R.id.about -> {
        startActivity(Intent(this, AboutUsActivity::class.java))
      }
      R.id.jump -> {
        gotoPageDialog()
      }
      R.id.random_ayah_whole -> {
        jumpToRandomAyah()
      }
      R.id.random_ayah_sura_range -> {
        showRandomAyahRangeDialog(RandomAyahRangeDialogFragment.Mode.SURA)
      }
      R.id.random_ayah_ayah_range -> {
        showRandomAyahRangeDialog(RandomAyahRangeDialogFragment.Mode.AYAH)
      }
      R.id.random_ayah_juz_range -> {
        showRandomAyahRangeDialog(RandomAyahRangeDialogFragment.Mode.JUZ)
      }
      R.id.other_apps -> {
        val intent = Intent(Intent.ACTION_VIEW)
        intent.data = "market://search?q=pub:quran.com".toUri()
        if (packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY) == null) {
          intent.data = "https://play.google.com/store/search?q=pub:quran.com".toUri()
        }
        startActivity(intent)
      }
      else -> {
        val handled = extraScreens.firstOrNull { it.id == itemId }?.onClick(this) ?: false
        return handled || super.onOptionsItemSelected(item)
      }
    }
    return true
  }

  override fun onSupportActionModeFinished(mode: ActionMode) {
    supportActionMode = null
    supportActionModeClearingCallback.isEnabled = false
    super.onSupportActionModeFinished(mode)
  }

  override fun onSupportActionModeStarted(mode: ActionMode) {
    supportActionMode = mode
    supportActionModeClearingCallback.isEnabled = true
    super.onSupportActionModeStarted(mode)

    /**
     * hack to fix the status bar color when action mode starts.
     * unfortunately, despite being edge to edge, switching to contextual action mode causes
     * [androidx.appcompat.app.AppCompatDelegate] and its implementation to set a status guard
     * under the status bar (white in light mode, black in dark mode). this breaks the edge to
     * edge look and feel, so we manually set the status guard's background color.
     */
    val abRoot = findViewById<ViewGroup>(androidx.appcompat.R.id.action_bar_root)
    // has to be .post otherwise the background is set to the default color overriding this
    abRoot.post {
      val statusGuard = abRoot.getChildAt(abRoot.childCount - 1)
      statusGuard?.let {
        // not using `is` here because i literally want a View, not a subclass of View.
        // checking top to be 0 is just a second just in case check.
        if (statusGuard::class == View::class && statusGuard.top == 0) {
          statusGuard.setBackgroundColor(ContextCompat.getColor(this, R.color.toolbar))
        }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putBoolean(
        SI_SHOWED_UPGRADE_DIALOG,
        showedTranslationUpgradeDialog
    )
    // the tab rather than its position, since rtl flips the order
    val position = jumpToPageOnResume ?: findViewById<ViewPager>(R.id.index_pager).currentItem
    outState.putInt(SI_SELECTED_TAB, mirrorIfRtl(position))
    super.onSaveInstanceState(outState)
  }

  private fun jumpToLastPage() {
    lifecycleScope.launch {
      val recentPage = latestPageFlow.first()
      jumpTo(
        if (recentPage == Constants.NO_PAGE) 1 else recentPage
      )
    }
  }

  private fun updateTranslationsListAsNeeded() {
    if (!updatedTranslations) {
      translationManagerPresenter.checkForUpdates()
      updatedTranslations = true
    }
  }

  private fun showTranslationsUpgradeDialog() {
    showedTranslationUpgradeDialog = true

    val builder = Builder(this)
    builder.setMessage(R.string.translation_updates_available)
    builder.setCancelable(false)
    builder.setPositiveButton(R.string.translation_dialog_yes) { dialog: DialogInterface, _: Int ->
      dialog.dismiss()
      upgradeDialog = null
      launchTranslationActivity()
    }

    builder.setNegativeButton(R.string.translation_dialog_later) { dialog: DialogInterface, _: Int ->
      dialog.dismiss()
      upgradeDialog = null
      // pretend we don't have updated translations.  we'll
      // check again after 10 days.
      settings.setHaveUpdatedTranslations(false)
    }

    val dialog = builder.create()
    dialog.show()
    upgradeDialog = dialog
  }

  private fun launchTranslationActivity() {
    val i = Intent(this, TranslationManagerActivity::class.java)
    startActivity(i)
  }

  override fun jumpTo(page: Int) {
    quranNavigator.jumpTo(Page(page), showTranslation = settings.wasShowingTranslation)
  }

  override fun jumpToAndHighlight(page: Int, sura: Int, ayah: Int) {
    quranNavigator.jumpTo(SuraAyah(sura, ayah), showTranslation = settings.wasShowingTranslation)
  }

  fun jumpTo(row: QuranRow) {
    val location = if (row.rowType == QuranRow.AYAH_READING_BOOKMARK) {
      SuraAyah(row.sura, row.ayah)
    } else {
      Page(row.page)
    }
    quranNavigator.jumpTo(location, row.readingBookmarkType, settings.wasShowingTranslation)
  }

  private fun jumpToRandomAyah() {
    val randomAyah = quranInfo.getRandomAyah()
    val page = quranInfo.getPageFromSuraAyah(randomAyah.sura, randomAyah.ayah)
    jumpToAndHighlight(page, randomAyah.sura, randomAyah.ayah)
  }

  private fun showRandomAyahRangeDialog(mode: RandomAyahRangeDialogFragment.Mode) {
    if (!isPaused) {
      RandomAyahRangeDialogFragment.newInstance(mode)
          .show(supportFragmentManager, RandomAyahRangeDialogFragment.TAG)
    }
  }

  private fun gotoPageDialog() {
    if (!isPaused) {
      val fm = supportFragmentManager
      val jumpDialog = JumpFragment()
      jumpDialog.show(fm, JumpFragment.TAG)
    }
  }

  fun addTag() {
    if (!isPaused) {
      val fm = supportFragmentManager
      val addTagDialog = AddTagDialog()
      addTagDialog.show(fm, AddTagDialog.TAG)
    }
  }

  fun editTag(id: String, name: String?) {
    if (!isPaused) {
      val fm = supportFragmentManager
      val addTagDialog = newInstance(id, name!!)
      addTagDialog.show(fm, AddTagDialog.TAG)
    }
  }

  private inner class PagerAdapter(fm: FragmentManager) :
      FragmentPagerAdapter(fm) {

    override fun getCount() = TITLES.size

    override fun getItem(position: Int): Fragment {
      return when (mirrorIfRtl(position)) {
        SURA_LIST -> SuraListFragment.newInstance()
        JUZ2_LIST -> JuzListFragment.newInstance()
        BOOKMARKS_LIST -> BookmarksFragment.newInstance()
        else -> NotesFragment()
      }
    }

    override fun getItemId(position: Int): Long = mirrorIfRtl(position).toLong()

    override fun getPageTitle(position: Int): CharSequence = getString(TITLES[mirrorIfRtl(position)])
  }

  companion object {
    private val TITLES = intArrayOf(
        R.string.quran_sura,
        R.string.quran_juz2,
        R.string.menu_bookmarks,
        NotesR.string.notes_title
    )
    const val EXTRA_SHOW_TRANSLATION_UPGRADE = "transUp"
    private const val SI_SHOWED_UPGRADE_DIALOG = "si_showed_dialog"
    private const val SI_SELECTED_TAB = "si_selected_tab"
    private const val SURA_LIST = 0
    private const val JUZ2_LIST = 1
    private const val BOOKMARKS_LIST = 2
    private const val NOTES_LIST = 3
    private var updatedTranslations = false
  }
}
