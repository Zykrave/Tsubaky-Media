package ani.dantotsu

import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnticipateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.activity.addCallback
import androidx.activity.viewModels
import androidx.annotation.OptIn
import androidx.appcompat.app.AppCompatActivity
import androidx.core.animation.doOnEnd
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updateMargins
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.documentfile.provider.DocumentFile
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.viewpager2.adapter.FragmentStateAdapter
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistHomeViewModel
import ani.dantotsu.connections.anilist.SpecialUsers
import ani.dantotsu.databinding.ActivityMainBinding
import ani.dantotsu.databinding.DialogUserAgentBinding
import ani.dantotsu.databinding.SplashScreenBinding
import ani.dantotsu.home.AnimeFragment
import ani.dantotsu.home.HomeFragment
import ani.dantotsu.home.LoginFragment
import ani.dantotsu.home.MangaFragment
import ani.dantotsu.download.anime.OfflineAnimeFragment
import ani.dantotsu.download.manga.OfflineMangaFragment
import ani.dantotsu.home.NoInternet
import ani.dantotsu.offline.LocalFragment
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.SearchFragment
import ani.dantotsu.notifications.TaskScheduler
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.others.TabScrollable
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.others.calc.CalcActivity
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.ExtensionsActivity
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import eu.kanade.domain.source.service.SourcePreferences
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.Serializable


class MainActivity : AppCompatActivity() {
    // what each tab (anime, home, manga, search) has under the status bar right now: artwork or plain background
    private val artworkUnderStatusBar = booleanArrayOf(true, false, true, false)

    fun setArtworkUnderStatusBar(tab: Int, artwork: Boolean) {
        if (tab !in artworkUnderStatusBar.indices || artworkUnderStatusBar[tab] == artwork) return
        artworkUnderStatusBar[tab] = artwork
        if (tab == selectedOption) statusBarOverArtwork(artwork)
    }
    private lateinit var binding: ActivityMainBinding
    private val scope = lifecycleScope
    private var load = false
    private var seenAccountVersion = accountVersion
    private var navbarHiddenForIme = false


    @kotlin.OptIn(DelicateCoroutinesApi::class)
    @SuppressLint("InternalInsetResource", "DiscouragedApi")
    @OptIn(UnstableApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // a change not applied yet when this page was made again is still to be applied
        savedInstanceState?.let {
            seenAccountVersion = it.getInt(STATE_ACCOUNT, accountVersion).coerceAtMost(accountVersion)
        }
        if (!isTaskRoot && intent.hasCategory(Intent.CATEGORY_LAUNCHER) && intent.action == Intent.ACTION_MAIN) {
            finish()
            return
        }

        ThemeManager(this).applyTheme()

        //get FRAGMENT_CLASS_NAME from intent
        val fragment = intent.getStringExtra("FRAGMENT_CLASS_NAME")

        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        if (!CalcActivity.hasPermission) {
            val pin: String = PrefManager.getVal(PrefName.AppPassword)
            if (pin.isNotEmpty()) {
                ContextCompat.startActivity(
                    this@MainActivity,
                    CalcActivity.lockIntent(this@MainActivity, intent)
                        .putExtra("code", pin),
                    null
                )
                finish()
                return
            }
        }
        maybeShowDevToast()
        lifecycleScope.launch(Dispatchers.IO) {
            TaskScheduler.scheduleSingleWork(applicationContext)
        }

        // made again (theme change, rotation): the intent was already followed
        val fresh = savedInstanceState == null
        if (fresh && Intent.ACTION_VIEW == intent.action) {
            handleViewIntent(intent)
        }

        incognitoNotification(this)

        // Back on the Search tab unwinds Search first, then returns to Home.
        // Otherwise first back shows "back again to exit" and turns this off so the second back
        // gets the system's predictive back-to-home preview.
        onBackPressedDispatcher.addCallback(this) {
            if (selectedOption == 3) {
                val searchFrag = supportFragmentManager.findFragmentByTag("f3") as? SearchFragment
                if (searchFrag?.handleTabBack() == true) return@addCallback
                if (::binding.isInitialized) binding.includedNavbar.navbar.selectTabAt(1)
                return@addCallback
            }
            isEnabled = false
            val callback = this
            val snack = snackString(this@MainActivity.getString(R.string.back_to_exit))
            if (snack != null) {
                snack.addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                    override fun onDismissed(transientBottomBar: Snackbar?, event: Int) {
                        super.onDismissed(transientBottomBar, event)
                        callback.isEnabled = true
                    }
                })
            } else {
                Handler(Looper.getMainLooper()).postDelayed({ callback.isEnabled = true }, 2000)
            }
        }

        binding.root.isMotionEventSplittingEnabled = false

        lifecycleScope.launch {
            if (fresh && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
                val splash = SplashScreenBinding.inflate(layoutInflater)
                binding.root.addView(splash.root)
                (splash.splashImage.drawable as Animatable).start()

                delay(200)

                ObjectAnimator.ofFloat(
                    splash.root,
                    View.TRANSLATION_Y,
                    0f,
                    -splash.root.height.toFloat()
                ).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd { binding.root.removeView(splash.root) }
                    start()
                }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                ObjectAnimator.ofFloat(
                    splashScreenView,
                    View.TRANSLATION_Y,
                    0f,
                    -splashScreenView.height.toFloat()
                ).apply {
                    interpolator = AnticipateInterpolator()
                    duration = 200L
                    doOnEnd { splashScreenView.remove() }
                    start()
                }
            }
        }


        binding.root.doOnAttach {
            initActivity(this)
            val preferences: SourcePreferences = Injekt.get()
            val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
            val pendingExtUpdates =
                preferences.animeExtensionUpdatesCount().get() +
                    if (mangaDisabled) 0 else preferences.mangaExtensionUpdatesCount().get()
            if (fresh && pendingExtUpdates > 0) {
                showExtensionUpdateBanner(pendingExtUpdates)
            }
            window.navigationBarColor = ContextCompat.getColor(this, android.R.color.transparent)
            selectedOption = if (savedInstanceState?.containsKey(STATE_TAB) == true) {
                savedInstanceState.getInt(STATE_TAB)
            } else if (intent.getBooleanExtra("goToHome", false)) {
                1
            } else if (fragment != null) {
                when (fragment) {
                    AnimeFragment::class.java.name -> 0
                    HomeFragment::class.java.name -> 1
                    MangaFragment::class.java.name -> 2
                    else -> 1
                }
            } else {
                PrefManager.getVal(PrefName.DefaultStartUpTab)
            }
            val navbar = binding.includedNavbar.navbar
            bottomBar = navbar
            navbar.visibility = View.VISIBLE
            binding.mainProgressBar.visibility = View.GONE
            val mainViewPager = binding.viewpager
            mainViewPager.isUserInputEnabled = false
            mainViewPager.adapter =
                ViewPagerAdapter(supportFragmentManager, lifecycle)
            mainViewPager.setPageTransformer(null)
            if (seenAccountVersion != accountVersion) whenShown(::reloadTabs)
            val offlineNow: Boolean = PrefManager.getVal(PrefName.OfflineMode)
            val showMangaTab: Boolean = isMangaTabVisible()
            selectedOption = ani.dantotsu.others.ExpressiveNavPill.resolveVisiblePagerIndex(
                selectedOption, showMangaTab, offlineNow
            )
            // Warm up sibling tabs after startup so switching tabs is instant.
            mainViewPager.postDelayed({
                mainViewPager.offscreenPageLimit = 1
            }, 1500)
            navbar.setOffline(offlineNow)
            navbar.setShowMangaTab(showMangaTab)
            navbar.setIncognito(PrefManager.getVal(PrefName.Incognito))
            navbar.setSelectedPagerIndex(selectedOption, animate = false)
            statusBarOverArtwork(if (offlineNow) false else artworkUnderStatusBar.getOrElse(selectedOption) { false })
            navbar.onTabSelected = { newIndex ->
                switchToTab(newIndex)
            }
            navbar.onTabReselected = { pagerIndex ->
                if (pagerIndex == 3) {
                    val frag = supportFragmentManager.findFragmentByTag("f3") as? SearchFragment
                    if (frag != null) frag.focusSearchInput()
                    else mainViewPager.post {
                        (supportFragmentManager.findFragmentByTag("f3") as? SearchFragment)?.focusSearchInput()
                    }
                } else {
                    (supportFragmentManager.findFragmentByTag("f$pagerIndex") as? TabScrollable)?.scrollToTop()
                }
            }
            navbar.onProfileClicked = { openAccountSheet() }
            navbar.onProfileLongClicked = {
                startActivity(Intent(this, ani.dantotsu.settings.SettingsActivity::class.java))
                true
            }
            PrefManager.getLiveVal(PrefName.Incognito, false).observe(this) {
                navbar.setIncognito(it == true)
            }
            val updateMangaTabVisibility = {
                val visible = isMangaTabVisible()
                navbar.setShowMangaTab(visible)
                if (!visible && selectedOption == 2) {
                    switchToTab(1)
                    navbar.setSelectedPagerIndex(1, animate = false)
                }
            }
            PrefManager.getLiveVal(PrefName.ShowMangaTab, true).observe(this) {
                updateMangaTabVisibility()
            }
            PrefManager.getLiveVal(PrefName.DisableAllManga, false).observe(this) {
                updateMangaTabVisibility()
            }
            if (mainViewPager.currentItem != selectedOption) {
                mainViewPager.post {
                    mainViewPager.setCurrentItem(
                        selectedOption,
                        false
                    )
                }
            }
            var lastEffectiveBottom = navBarHeight
            var miniBarVisible = false
            fun updateFloatingBottomMargins() {
                binding.themeMiniBar.root.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = lastEffectiveBottom + 92f.px
                }
                binding.extensionUpdateBanner.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = lastEffectiveBottom + (if (miniBarVisible) 172f.px else 96f.px)
                }
            }
            binding.includedNavbar.navbarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = navBarHeight
            }
            updateFloatingBottomMargins()
            ani.dantotsu.animethemes.ThemeMiniPlayerBar.bind(this, binding.themeMiniBar) { visible ->
                miniBarVisible = visible
                updateFloatingBottomMargins()
            }
            ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
                val imeVisible = insets.isVisible(WindowInsetsCompat.Type.ime())
                val navBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
                val effectiveBottom = if (navBottom > 0) navBottom else navBarHeight
                lastEffectiveBottom = effectiveBottom
                binding.includedNavbar.navbarContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    bottomMargin = effectiveBottom
                }
                updateFloatingBottomMargins()
                updateNavbarForIme(imeVisible)
                insets
            }
            ViewCompat.requestApplyInsets(binding.root)
        }

        val launched = fresh && handleIncomingExtras(intent)
        val offlineMode: Boolean = PrefManager.getVal(PrefName.OfflineMode)
        if (!isOnline(this)) {
            val goOffline = {
                snackString(this@MainActivity.getString(R.string.no_internet_connection))
                startActivity(Intent(this, NoInternet::class.java))
                // The online shell has loaded nothing; don't leave it under the offline one.
                // A VIEW intent (file restore, repo link) keeps its dialog here, so that case stays.
                if (Intent.ACTION_VIEW != intent.action) finish()
            }
            if (fresh) goOffline() else whenShown(goOffline)
        } else if (!offlineMode) {
            val model: AnilistHomeViewModel by viewModels()

            //Load Data
            if (!load && !launched) {
                scope.launch(Dispatchers.IO) {
                    model.loadMain(this@MainActivity)
                    withContext(Dispatchers.Main) {
                        if (::binding.isInitialized) binding.includedNavbar.navbar.refreshAccount()
                        maybeShowDevToast()
                    }
                    if (!fresh) return@launch
                    launchMediaFromExtras(intent)
                    val username = intent.extras?.getString("username")
                    if (username != null) {
                        val nameInt = username.toIntOrNull()
                        if (nameInt != null) {
                            startActivity(
                                Intent(this@MainActivity, ProfileActivity::class.java)
                                    .putExtra("userId", nameInt)
                            )
                        } else {
                            startActivity(
                                Intent(this@MainActivity, ProfileActivity::class.java)
                                    .putExtra("username", username)
                            )
                        }
                    }
                }
                load = true
            }

            var otherStartupDialogShown = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (!(PrefManager.getVal(PrefName.AllowOpeningLinks) as Boolean)) {
                    otherStartupDialogShown = true
                    CustomBottomDialog.newInstance().apply {
                        title = this@MainActivity.getString(R.string.allow_opening_links_title)
                        val md = this@MainActivity.getString(R.string.allow_opening_links_steps)
                        addView(TextView(this@MainActivity).apply {
                            val markWon =
                                Markwon.builder(this@MainActivity)
                                    .usePlugin(SoftBreakAddsNewLinePlugin.create()).build()
                            markWon.setMarkdown(this, md)
                        })

                        setNegativeButton(this@MainActivity.getString(R.string.no)) {
                            PrefManager.setVal(PrefName.AllowOpeningLinks, true)
                            dismiss()
                        }

                        setPositiveButton(this@MainActivity.getString(R.string.yes)) {
                            PrefManager.setVal(PrefName.AllowOpeningLinks, true)
                            tryWith(true) {
                                startActivity(
                                    Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS)
                                        .setData(Uri.parse("package:$packageName"))
                                )
                            }
                            dismiss()
                        }
                    }.show(supportFragmentManager, "dialog")
                }
            }

            if (fresh) {
                lifecycleScope.launch {
                    delay(1_500L)
                    ani.dantotsu.settings.FeedbackHelper.maybeShowStartupPrompt(
                        this@MainActivity,
                        otherStartupDialogShown,
                    )
                }
            }
        }
    }

    override fun onRestart() {
        super.onRestart()
        window.navigationBarColor = ContextCompat.getColor(this, android.R.color.transparent)
    }

    override fun onStart() {
        // After super: fragments can only be swapped once the activity has started again.
        super.onStart()
        if (::binding.isInitialized) {
            val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
            val showManga = isMangaTabVisible()
            binding.includedNavbar.navbar.setOffline(offline)
            binding.includedNavbar.navbar.setShowMangaTab(showManga)
            binding.includedNavbar.navbar.setIncognito(PrefManager.getVal(PrefName.Incognito))
            binding.includedNavbar.navbar.refreshAccount()
            if (!showManga && selectedOption == 2) {
                switchToTab(1)
                binding.includedNavbar.navbar.setSelectedPagerIndex(1, animate = false)
            }
        }
        if (seenAccountVersion != accountVersion) reloadTabs()
    }

    private fun isMangaTabVisible(): Boolean =
        PrefManager.getVal<Boolean>(PrefName.ShowMangaTab) &&
            !PrefManager.getVal<Boolean>(PrefName.DisableAllManga)

    private fun switchToTab(newIndex: Int) {
        val navbar = binding.includedNavbar.navbar
        val mainViewPager = binding.viewpager
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        val showManga = isMangaTabVisible()
        val target = ani.dantotsu.others.ExpressiveNavPill.resolveVisiblePagerIndex(
            newIndex, showManga, offline
        )
        navbar.animate().translationZ(12f).setDuration(200).start()
        selectedOption = target
        mainViewPager.setCurrentItem(target, false)
        if (animatorsEnabled(this)) {
            mainViewPager.animate().cancel()
            mainViewPager.alpha = 0.86f
            mainViewPager.translationY = 6f * resources.displayMetrics.density
            mainViewPager.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(160L)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }
        statusBarOverArtwork(if (offline) false else artworkUnderStatusBar.getOrElse(target) { false })
    }

    private var extensionUpdateDismissRunnable: Runnable? = null

    private fun showExtensionUpdateBanner(count: Int) {
        if (!::binding.isInitialized) return
        val banner = binding.extensionUpdateBanner
        binding.extensionUpdateText.text = resources.getQuantityString(
            R.plurals.extensions_refresh_updates, count, count
        )
        val openExtensions = {
            dismissExtensionUpdateBanner(immediate = true)
            startActivity(Intent(this, ExtensionsActivity::class.java))
        }
        banner.setOnClickListener { openExtensions() }
        binding.extensionUpdateReview.setOnClickListener { openExtensions() }
        binding.extensionUpdateDismiss.setOnClickListener { dismissExtensionUpdateBanner() }

        extensionUpdateDismissRunnable?.let { banner.removeCallbacks(it) }
        banner.animate().cancel()
        banner.isVisible = true
        if (animatorsEnabled(this)) {
            banner.alpha = 0f
            banner.translationY = 16f * resources.displayMetrics.density
            banner.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(220L)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        } else {
            banner.alpha = 1f
            banner.translationY = 0f
        }
        val autoDismiss = Runnable { dismissExtensionUpdateBanner() }
        extensionUpdateDismissRunnable = autoDismiss
        banner.postDelayed(autoDismiss, 8_000L)
    }

    private fun dismissExtensionUpdateBanner(immediate: Boolean = false) {
        if (!::binding.isInitialized) return
        val banner = binding.extensionUpdateBanner
        extensionUpdateDismissRunnable?.let { banner.removeCallbacks(it) }
        extensionUpdateDismissRunnable = null
        if (!banner.isVisible) return
        banner.animate().cancel()
        if (immediate || !animatorsEnabled(this)) {
            banner.isVisible = false
            return
        }
        banner.animate()
            .alpha(0f)
            .translationY(12f * resources.displayMetrics.density)
            .setDuration(150L)
            .setInterpolator(FastOutSlowInInterpolator())
            .withEndAction { banner.isVisible = false }
            .start()
    }

    private fun updateNavbarForIme(imeVisible: Boolean) {
        if (!::binding.isInitialized || navbarHiddenForIme == imeVisible) return
        navbarHiddenForIme = imeVisible
        if (imeVisible) dismissExtensionUpdateBanner(immediate = true)
        val container = binding.includedNavbar.navbarContainer
        container.animate().cancel()
        if (imeVisible) {
            if (animatorsEnabled(this)) {
                container.animate()
                    .alpha(0f)
                    .translationY(24f * resources.displayMetrics.density)
                    .setDuration(120L)
                    .withEndAction { container.isVisible = false }
                    .start()
            } else {
                container.alpha = 0f
                container.isVisible = false
            }
        } else {
            container.isVisible = true
            if (animatorsEnabled(this)) {
                container.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(160L)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            } else {
                container.alpha = 1f
                container.translationY = 0f
            }
        }
    }

    private fun openAccountSheet() {
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        val pageType = when (selectedOption) {
            0 -> if (offline) SettingsDialogFragment.Companion.PageType.OfflineANIME
            else SettingsDialogFragment.Companion.PageType.ANIME
            2 -> if (offline) SettingsDialogFragment.Companion.PageType.OfflineMANGA
            else SettingsDialogFragment.Companion.PageType.MANGA
            else -> if (offline) SettingsDialogFragment.Companion.PageType.OfflineHOME
            else SettingsDialogFragment.Companion.PageType.HOME
        }
        SettingsDialogFragment.newInstance(pageType).show(supportFragmentManager, "dialog")
    }

    /** Not for a page made again under another one (a theme change): it starts and stops at once. */
    private fun whenShown(run: () -> Unit) {
        window.decorView.post {
            if (!isFinishing && lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) run()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedOption)
        outState.putInt(STATE_ACCOUNT, seenAccountVersion)
    }

    /** The tracking service changed (AniList / MyAnimeList): rebuild the tabs in place. */
    fun serviceChanged() {
        accountChanged()
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) reloadTabs()
    }

    /** Swaps the three tabs for fresh ones after a login or logout, without restarting the app. */
    private fun reloadTabs() {
        if (!::binding.isInitialized || binding.viewpager.adapter == null) return
        seenAccountVersion = accountVersion
        val pager = binding.viewpager
        val current = pager.currentItem
        pager.adapter = null
        val tabs = supportFragmentManager.fragments.filter { it.tag?.matches(Regex("f\\d+")) == true }
        if (tabs.isNotEmpty()) {
            supportFragmentManager.beginTransaction().apply { tabs.forEach { remove(it) } }.commitNow()
        }
        // The tabs keep their lists in activity-scoped models; drop them so the new tabs load again.
        viewModelStore.clear()
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)
        val showManga = isMangaTabVisible()
        val target = ani.dantotsu.others.ExpressiveNavPill.resolveVisiblePagerIndex(
            current, showManga, offline
        )
        selectedOption = target
        binding.includedNavbar.navbar.setOffline(offline)
        binding.includedNavbar.navbar.setShowMangaTab(showManga)
        binding.includedNavbar.navbar.setSelectedPagerIndex(target, animate = false)
        binding.includedNavbar.navbar.refreshAccount()
        statusBarOverArtwork(if (offline) false else artworkUnderStatusBar.getOrElse(target) { false })
        pager.adapter = ViewPagerAdapter(supportFragmentManager, lifecycle)
        pager.setCurrentItem(target, false)
        if (!offline && !load && isOnline(this)) {
            val model: AnilistHomeViewModel by viewModels()
            lifecycleScope.launch(Dispatchers.IO) {
                model.loadMain(this@MainActivity)
                withContext(Dispatchers.Main) {
                    if (::binding.isInitialized) binding.includedNavbar.navbar.refreshAccount()
                }
            }
        }
    }

    private fun currentAnilistUserId(): Int? =
        Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()

    private fun maybeShowDevToast() {
        if (hasShownDevToast) return
        if (SpecialUsers.isDeveloper(currentAnilistUserId())) {
            hasShownDevToast = true
            Toast.makeText(applicationContext, "Q4 goals met, Lord Dev.", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val STATE_TAB = "tab"
        private const val STATE_ACCOUNT = "account"

        @Volatile
        private var hasShownDevToast = false

        /** Back to the online app; the offline task is replaced, so toggling doesn't stack pages. */
        fun switchTo(activity: Activity, page: Class<out Fragment>) = activity.startActivity(
            Intent(activity, MainActivity::class.java)
                .putExtra("FRAGMENT_CLASS_NAME", page.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )

        @Volatile
        private var accountVersion = 0

        /** The account, or what its lists include, changed; the main screen reloads its tabs when it is shown again. */
        fun accountChanged() {
            accountVersion++
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        val margin = if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) 8 else 32
        val params: ViewGroup.MarginLayoutParams =
            binding.includedNavbar.navbar.layoutParams as ViewGroup.MarginLayoutParams
        params.updateMargins(bottom = margin.toPx)
    }

    /**
     * MAX MERGE M6: shared deep-link extras dispatcher (upstream 56d67930
     * `handleIncomingExtras` slice). Called from onCreate and onNewIntent so
     * a second tap while alive is routed instead of dropped.
     * @return true when a detail/feed/notification activity was launched.
     */
    private fun handleIncomingExtras(targetIntent: Intent): Boolean {
        val route = IncomingRoute(
            fragmentToLoad = targetIntent.extras?.getString("FRAGMENT_TO_LOAD"),
            mediaId = targetIntent.extras?.getInt("mediaId", -1) ?: -1,
            commentId = targetIntent.extras?.getInt("commentId", -1) ?: -1,
            activityId = targetIntent.extras?.getInt("activityId", -1) ?: -1,
        )
        return when (decideRoute(route)) {
            RouteDecision.CommentThread -> {
                val detailIntent = Intent(this, MediaDetailsActivity::class.java).apply {
                    putExtra("FRAGMENT_TO_LOAD", route.fragmentToLoad)
                    putExtra("mediaId", route.mediaId)
                    putExtra("commentId", route.commentId)
                }
                startActivity(detailIntent)
                true
            }
            RouteDecision.Feed -> {
                if (!PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                    val feedIntent = Intent(this, FeedActivity::class.java).apply {
                        putExtra("FRAGMENT_TO_LOAD", "NOTIFICATIONS")
                        putExtra("activityId", route.activityId)
                    }
                    startActivity(feedIntent)
                    true
                } else {
                    false
                }
            }
            RouteDecision.Notifications -> {
                Logger.log("MainActivity, incoming: ${route.activityId}")
                if (!PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                    val notificationIntent = Intent(this, NotificationActivity::class.java).apply {
                        putExtra("activityId", route.activityId)
                    }
                    startActivity(notificationIntent)
                    true
                } else {
                    false
                }
            }
            else -> false
        }
    }

    private suspend fun launchMediaFromExtras(targetIntent: Intent) {
        // Upstream ac76c79e: notifications may carry either key.
        val id = targetIntent.extras?.getInt("mediaId", 0)?.takeIf { it != 0 }
            ?: targetIntent.extras?.getInt("media", 0) ?: 0
        val isMAL = targetIntent.extras?.getBoolean("mal") ?: false
        val cont = targetIntent.extras?.getBoolean("continue") ?: false
        val mediaType = targetIntent.extras?.getString("mediaType")
        if (id != 0) {
            val media = withContext(Dispatchers.IO) {
                Anilist.query.getMedia(id, isMAL, mediaType)
            }
            if (media != null) {
                media.cameFromContinue = cont
                startActivity(
                    Intent(this@MainActivity, MediaDetailsActivity::class.java)
                        .putExtra("media", media as Serializable)
                )
            } else {
                snackString(this@MainActivity.getString(R.string.anilist_not_found))
            }
        }
    }

    private fun handleViewIntent(intent: Intent) {
        val uri: Uri? = intent.data
        try {
            if (uri == null) {
                throw Exception("Uri is null")
            }
            // Custom-scheme media/user links route through the UrlMedia router;
            // repo imports fall through to the alias branch below.
            if ((uri.scheme.equals("editotsu", ignoreCase = true) ||
                    uri.scheme.equals("dantotsu", ignoreCase = true)) &&
                uri.host != "add-repo" && uri.host != "extension-store"
            ) {
                // Custom-scheme links route through the UrlMedia router,
                // which understands editotsu:// (primary) + dantotsu:// (compat).
                startActivity(Intent(this, ani.dantotsu.connections.anilist.UrlMedia::class.java).setData(uri))
                return
            }
            if ((uri.scheme == "tachiyomi" || uri.scheme == "aniyomi" || uri.scheme == "novelyomi" ||
                        uri.scheme == "editotsu" || uri.scheme == "dantotsu") &&
                (uri.host == "add-repo" || uri.host == "extension-store")
            ) {
                val url = uri.getQueryParameter("url") ?: throw Exception("No url for repo import")
                val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
                val (prefName, name) = when (uri.scheme) {
                    "tachiyomi" -> {
                        if (mangaDisabled) {
                            toast(getString(R.string.disable_all_manga))
                            return
                        }
                        PrefName.MangaExtensionRepos to "Manga"
                    }
                    "aniyomi" -> PrefName.AnimeExtensionRepos to "Anime"
                    "novelyomi" -> PrefName.NovelExtensionRepos to "Novel"
                    "editotsu", "dantotsu" -> when (uri.getQueryParameter("type")?.lowercase()) {
                        "anime" -> PrefName.AnimeExtensionRepos to "Anime"
                        "manga" -> {
                            if (mangaDisabled) {
                                toast(getString(R.string.disable_all_manga))
                                return
                            }
                            PrefName.MangaExtensionRepos to "Manga"
                        }
                        "novel" -> PrefName.NovelExtensionRepos to "Novel"
                        else -> throw Exception("Repo import needs type=anime|manga|novel")
                    }
                    else -> throw Exception("Invalid scheme")
                }
                val savedRepos: Set<String> = PrefManager.getVal(prefName)
                val newRepos = savedRepos.toMutableSet()
                AddRepositoryBottomSheet.addRepoWarning(this) {
                    newRepos.add(url)
                    PrefManager.setVal(prefName, newRepos)
                    toast(getString(R.string.extension_repo_added, name))
                }
                return
            }
            if (intent.type == null) return
            val jsonString =
                contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    ?: throw Exception("Error reading file")
            val name =
                DocumentFile.fromSingleUri(this, uri)?.name ?: "settings"
            ani.dantotsu.settings.data.BackupRestore.restore(this, jsonString, name, confirm = true)
        } catch (e: Exception) {
            e.printStackTrace()
            toast(R.string.error_importing_settings)
        }
    }

    //ViewPager
    private class ViewPagerAdapter(fragmentManager: FragmentManager, lifecycle: Lifecycle) :
        FragmentStateAdapter(fragmentManager, lifecycle) {

        private val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode)

        override fun getItemCount(): Int = if (offline) 3 else 4

        override fun createFragment(position: Int): Fragment {
            if (offline) {
                return when (position) {
                    0 -> OfflineAnimeFragment()
                    1 -> LocalFragment()
                    else -> OfflineMangaFragment()
                }
            }
            val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
            return when (position) {
                0 -> AnimeFragment()
                1 -> if (rescueMode) {
                    val hasMalLogin = PrefManager.getVal(PrefName.MALUserName, null as String?).let { !it.isNullOrBlank() }
                    if (hasMalLogin) HomeFragment() else LoginFragment()
                } else {
                    if (Anilist.token != null) HomeFragment() else LoginFragment()
                }
                2 -> MangaFragment()
                3 -> SearchFragment.newInstance(embedded = true)
                else -> LoginFragment()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra("goToHome", false)) {
            selectedOption = 1
            binding.includedNavbar.navbar.selectTabAt(1)
            binding.viewpager.setCurrentItem(1, false)
        }
        // M6: route deep links/notifications arriving while alive.
        if (Intent.ACTION_VIEW == intent.action) {
            handleViewIntent(intent)
        }
        // M6 HOLD Blocker 1: a dedicated destination consumes the intent;
        // the generic media/profile fallback must not double-route.
        if (::binding.isInitialized) {
            val launched = handleIncomingExtras(intent)
            if (!launched) {
                scope.launch(Dispatchers.IO) {
                    launchMediaFromExtras(intent)
                    intent.extras?.getString("username")?.let { username ->
                        val nameInt = username.toIntOrNull()
                        if (nameInt != null) {
                            startActivity(
                                Intent(this@MainActivity, ProfileActivity::class.java)
                                    .putExtra("userId", nameInt)
                            )
                        } else {
                            startActivity(
                                Intent(this@MainActivity, ProfileActivity::class.java)
                                    .putExtra("username", username)
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::binding.isInitialized) {
            extensionUpdateDismissRunnable?.let { binding.extensionUpdateBanner.removeCallbacks(it) }
            extensionUpdateDismissRunnable = null
            binding.viewpager.adapter = null
            clearBottomBar(binding.includedNavbar.navbar)
        }
    }
}
