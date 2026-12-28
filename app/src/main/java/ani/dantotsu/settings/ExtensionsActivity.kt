package ani.dantotsu.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.AutoCompleteTextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.PopupMenu
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityExtensionsBinding
import ani.dantotsu.initActivity
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.setDropdownText
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.markSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.tabs.TabLayout
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.cloudstream.ExtensionPlatform
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import kotlinx.coroutines.launch
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.abs

class ExtensionsActivity : AppCompatActivity() {
    lateinit var binding: ActivityExtensionsBinding

    // Predictive back needs the callback disabled unless it will clear an active search query.
    private lateinit var clearSearchBackCallback: OnBackPressedCallback
    private var currentType: MediaType = MediaType.ANIME
    private var platform: ExtensionPlatform = ExtensionPlatform.ANIYOMI
    private lateinit var statusPagerAdapter: StatusPagerAdapter
    private var cloudstreamAdapter: CloudstreamPagerAdapter? = null

    private var swipeAxis = ExtensionPages.SwipeAxis.NONE
    private var swipePointerId = MotionEvent.INVALID_POINTER_ID
    private var swipeDownX = 0f
    private var swipeDownY = 0f
    private var reorderDragging = false
    private var verticalSwipeLocked = false
    private val swipeTouchSlop by lazy { ViewConfiguration.get(this).scaledTouchSlop.toFloat() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityExtensionsBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initActivity(this)

        // Cloudstream plugins load their sources through the official plugin API.
        CloudstreamExtensionManager.init(this)
        platform = ExtensionPlatform.fromId(
            PrefManager.getVal<String>(PrefName.ExtensionPlatform),
        )

        supportFragmentManager.addOnBackStackChangedListener {
            val hasPrefFragment = supportFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null
            if (!hasPrefFragment) showSourcePreferences(false, null)
        }

        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        val rawStartPage = savedInstanceState?.getInt(KEY_PAGE) ?: 0
        val initialType = ExtensionPages.typeOf(rawStartPage).let {
            if (mangaDisabled && it == MediaType.MANGA) MediaType.ANIME else it
        }
        val startInstalled = ExtensionPages.isInstalled(rawStartPage)
        val startPage = ExtensionPages.pageOf(initialType, startInstalled)
        currentType = initialType
        val startStatus = ExtensionPages.statusIndexOf(startInstalled)

        // Single 2-page pager scoped to the active MediaType (Installed / Available) using
        // stable 0..5 page ids. Chosen over: (a) 6-page boundary clamping, which visibly leaks
        // the next type before snapping back; (b) nested 2-page pagers, which break Installed*
        // fragments' parentFragmentManager transaction onto R.id.fragmentExtensionsContainer;
        // (c) a GestureDetector fling, which lacks live finger-tracking and fights list touches.
        val viewPager = binding.viewPager
        statusPagerAdapter = StatusPagerAdapter(this, currentType)
        val pagerAdapter = statusPagerAdapter
        viewPager.offscreenPageLimit = 1
        viewPager.isUserInputEnabled = true
        viewPager.adapter = pagerAdapter

        val searchView: AutoCompleteTextView = binding.searchViewText

        // Primary tabs: Anime / Manga / Novel
        val tabs = binding.extensionsTypeTabs
        ExtensionPages.TYPES.forEach { type ->
            val tab = tabs.newTab().setText(typeLabel(type))
            tabs.addTab(tab, false)
            if (mangaDisabled && type == MediaType.MANGA) {
                tab.view.isVisible = false
            }
        }

        tabs.getTabAt(ExtensionPages.tabIndexOf(currentType))?.select()
        binding.extensionsStatusToggle.check(
            if (startInstalled) R.id.extensionsStatusInstalled else R.id.extensionsStatusAvailable
        )
        listOf(binding.extensionsStatusInstalled, binding.extensionsStatusAvailable).forEach { button ->
            markSegment(button, null)
        }

        var lastDisplayedPage = startPage

        fun applyPageChrome(type: MediaType, installed: Boolean) {
            searchView.hint = getString(searchHint(type))
            binding.extensionsLanguageChip.isVisible = !installed
            if (!installed) updateLanguageChip()
            updateInstalledBar(type, installed)
        }

        fun selectPage(smoothStatusSwitch: Boolean) {
            if (platform == ExtensionPlatform.CLOUDSTREAM) {
                val installed = binding.extensionsStatusToggle.checkedButtonId !=
                    R.id.extensionsStatusAvailable
                val target = if (installed) 0 else 1
                if (viewPager.currentItem != target) {
                    viewPager.setCurrentItem(target, smoothStatusSwitch)
                }
                return
            }
            val type = ExtensionPages.typeForTab(tabs.selectedTabPosition)
            val installed = binding.extensionsStatusToggle.checkedButtonId != R.id.extensionsStatusAvailable
            val statusIndex = ExtensionPages.statusIndexOf(installed)
            val page = ExtensionPages.pageOf(type, installed)
            val previousPage = lastDisplayedPage

            val typeChanged = pagerAdapter.setType(type)
            if (typeChanged) {
                installedStates.clear()
            }
            currentType = type

            if (page != previousPage) {
                lastDisplayedPage = page
                if (searchView.text.isNotEmpty()) {
                    // During a swipe ViewPager2 has already moved to the new page, so reset
                    // the outgoing page's filter too before clearing the search box.
                    (supportFragmentManager.findFragmentByTag("f$previousPage") as? SearchQueryHandler)
                        ?.updateContentBasedOnQuery("")
                    searchView.setText("")
                }
                searchView.clearFocus()
            }

            if (typeChanged) {
                viewPager.setCurrentItem(statusIndex, false)
            } else if (viewPager.currentItem != statusIndex) {
                viewPager.setCurrentItem(statusIndex, smoothStatusSwitch)
            }
            applyPageChrome(type, installed)
        }

        viewPager.setCurrentItem(startStatus, false)
        applyPageChrome(currentType, startInstalled)

        viewPager.registerOnPageChangeCallback(object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                if (platform == ExtensionPlatform.CLOUDSTREAM) {
                    val installed = position == 0
                    val targetButton = if (installed) {
                        R.id.extensionsStatusInstalled
                    } else {
                        R.id.extensionsStatusAvailable
                    }
                    if (binding.extensionsStatusToggle.checkedButtonId != targetButton) {
                        binding.extensionsStatusToggle.check(targetButton)
                    }
                    return
                }
                val installed = ExtensionPages.isInstalledStatusIndex(position)
                val targetButton = if (installed) {
                    R.id.extensionsStatusInstalled
                } else {
                    R.id.extensionsStatusAvailable
                }
                if (binding.extensionsStatusToggle.checkedButtonId != targetButton) {
                    binding.extensionsStatusToggle.check(targetButton)
                } else {
                    selectPage(smoothStatusSwitch = false)
                }
            }
        })

        tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                selectPage(smoothStatusSwitch = false)
            }

            override fun onTabUnselected(tab: TabLayout.Tab?) = Unit
            override fun onTabReselected(tab: TabLayout.Tab?) = Unit
        })

        binding.extensionsStatusToggle.addOnButtonCheckedListener { group, id, isChecked ->
            markSegment(group.findViewById(id), null)
            if (isChecked) selectPage(smoothStatusSwitch = true)
        }

        binding.extensionsLanguageChip.setOnClickListener {
            // The chip toggles itself on tap; keep its checked state tied to the active filter.
            updateLanguageChip()
            chooseLanguage()
        }

        binding.extensionsReposButton.setOnClickListener {
            openRepositories(currentType)
        }
        binding.extensionsMenuButton.setOnClickListener { showMenu(it) }
        binding.extensionsPlatformLogo.setOnClickListener {
            ExtensionPlatformPicker.show(this, platform) { picked -> switchPlatform(picked) }
        }

        clearSearchBackCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                searchView.setText("")
                searchView.clearFocus()
            }
        }
        onBackPressedDispatcher.addCallback(this, clearSearchBackCallback)

        binding.searchClear.setOnClickListener {
            searchView.setText("")
        }

        searchView.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = Unit
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                val hasText = !s.isNullOrEmpty()
                binding.searchClear.isVisible = hasText
                updateBackCallback()
                (currentPageFragment() as? SearchQueryHandler)
                    ?.updateContentBasedOnQuery(s?.toString()?.trim())
            }
        })

        binding.settingsContainer.setPadding(0, statusBarHeight, 0, navBarHeight)
        // Read real insets too (when this screen is opened directly or when the IME shows).
        ViewCompat.setOnApplyWindowInsetsListener(binding.settingsContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime())
            v.setPadding(
                bars.left,
                if (bars.top > 0) bars.top else statusBarHeight,
                bars.right,
                maxOf(bars.bottom, ime.bottom, navBarHeight),
            )
            insets
        }
        ViewCompat.requestApplyInsets(binding.settingsContainer)

        binding.extensionsBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        observeUpdateBadges()
        if (platform == ExtensionPlatform.CLOUDSTREAM) {
            showPlatformChrome(startInstalled)
        }

        // A source's settings open before a recreate are restored by the fragment manager; show them.
        if (supportFragmentManager.findFragmentById(R.id.fragmentExtensionsContainer) != null) {
            showSourcePreferences(true, savedInstanceState?.getString(KEY_TITLE))
        }
    }

    private fun observeUpdateBadges() {
        val animeManager: AnimeExtensionManager = Injekt.get()
        val mangaManager: MangaExtensionManager = Injekt.get()
        val novelManager: NovelExtensionManager = Injekt.get()

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    animeManager.installedExtensionsFlow.collect { list ->
                        updateTabBadge(MediaType.ANIME, list.count { it.hasUpdate })
                    }
                }
                launch {
                    mangaManager.installedExtensionsFlow.collect { list ->
                        updateTabBadge(MediaType.MANGA, list.count { it.hasUpdate })
                    }
                }
                launch {
                    novelManager.allInstalledExtensionsFlow.collect { list ->
                        updateTabBadge(MediaType.NOVEL, list.count(ExtensionUpdateAll::novelHasUpdate))
                    }
                }
                launch {
                    ExtensionUpdateAll.activePackages.collect {
                        updateInstalledBar(currentType, ExtensionPages.isInstalledStatusIndex(binding.viewPager.currentItem))
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        if (::binding.isInitialized) {
            ExtensionUpdateAll.setButtonIconSpinning(binding.extensionsUpdateAll, false)
        }
    }

    private fun updateTabBadge(type: MediaType, count: Int) {
        val tab = binding.extensionsTypeTabs.getTabAt(ExtensionPages.tabIndexOf(type)) ?: return
        if (count > 0) {
            tab.orCreateBadge.apply {
                isVisible = true
                number = count
                maxCharacterCount = 3
                // an update is not an error: the accent, not the library's red
                backgroundColor = MaterialColors.getColor(binding.root, androidx.appcompat.R.attr.colorPrimary)
                badgeTextColor = MaterialColors.getColor(binding.root, com.google.android.material.R.attr.colorOnPrimary)
                // Default anchoring puts the badge over the label's last letters; move it past the text.
                horizontalOffsetWithText = -(8 * resources.displayMetrics.density).toInt()
            }
        } else {
            tab.removeBadge()
        }
    }

    private fun updateBackCallback() {
        clearSearchBackCallback.isEnabled =
            !binding.searchViewText.text.isNullOrEmpty() && !binding.fragmentExtensionsContainer.isVisible
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PAGE, currentPage())
        outState.putString(KEY_TITLE, binding.extensions.text.toString())
    }

    private fun currentPage(): Int =
        ExtensionPages.pageOfStatus(currentType, binding.viewPager.currentItem)

    private fun currentPageFragment(): Fragment? =
        if (platform == ExtensionPlatform.CLOUDSTREAM) {
            supportFragmentManager.findFragmentByTag(
                "f${CloudstreamPagerAdapter.ID_BASE + binding.viewPager.currentItem}",
            )
        } else {
            supportFragmentManager.findFragmentByTag("f${currentPage()}")
        }

    /** Switches between the Aniyomi and the Cloudstream ecosystem; the choice is kept. */
    private fun switchPlatform(picked: ExtensionPlatform) {
        if (picked == platform) return
        platform = picked
        PrefManager.setVal(PrefName.ExtensionPlatform, picked.id)
        val installed = binding.extensionsStatusToggle.checkedButtonId !=
            R.id.extensionsStatusAvailable
        binding.searchViewText.setText("")
        binding.searchViewText.clearFocus()
        showPlatformChrome(installed)
    }

    /** Applies the chrome of the selected platform: tabs, hint, logo and pager. */
    private fun showPlatformChrome(installed: Boolean) {
        val cloud = platform == ExtensionPlatform.CLOUDSTREAM
        binding.extensionsPlatformLogo.setIconResource(
            if (cloud) R.drawable.ic_platform_cloudstream else R.drawable.ic_platform_aniyomi,
        )
        binding.extensionsTypeTabs.isVisible = !cloud
        binding.extensionsTabsDivider.isVisible = !cloud
        binding.extensionsLanguageChip.isVisible = !cloud && !installed
        binding.extensionsCount.isVisible = false
        binding.extensionsUpdateAll.isVisible = false
        binding.searchViewText.hint = if (cloud) {
            getString(R.string.cloudstream_search)
        } else {
            getString(searchHint(currentType))
        }
        if (cloud) {
            val adapter = cloudstreamAdapter
                ?: CloudstreamPagerAdapter(this).also { cloudstreamAdapter = it }
            if (binding.viewPager.adapter !== adapter) binding.viewPager.adapter = adapter
            binding.viewPager.setCurrentItem(if (installed) 0 else 1, false)
        } else {
            if (binding.viewPager.adapter !== statusPagerAdapter) {
                binding.viewPager.adapter = statusPagerAdapter
            }
            binding.viewPager.setCurrentItem(ExtensionPages.statusIndexOf(installed), false)
            binding.extensionsLanguageChip.isVisible = !installed
            if (!installed) updateLanguageChip()
            updateInstalledBar(currentType, installed)
        }
    }

    /** The Installed Cloudstream page reports its count here. */
    internal fun showCloudstreamInstalled(count: Int) {
        if (platform != ExtensionPlatform.CLOUDSTREAM) return
        val installedPage = binding.viewPager.currentItem == 0
        binding.extensionsCount.isVisible = installedPage && count > 0
        binding.extensionsUpdateAll.isVisible = false
        if (count > 0) {
            binding.extensionsCount.text = resources.getQuantityString(
                R.plurals.cloudstream_installed_count, count, count,
            )
        }
    }

    private fun updatePagerUserInput() {
        binding.viewPager.isUserInputEnabled = !reorderDragging && !verticalSwipeLocked
    }

    internal fun setReorderDragging(dragging: Boolean) {
        if (reorderDragging == dragging) return
        reorderDragging = dragging
        if (::binding.isInitialized) updatePagerUserInput()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (::binding.isInitialized && binding.viewPager.isVisible) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    swipePointerId = ev.getPointerId(0)
                    swipeDownX = ev.getX(0)
                    swipeDownY = ev.getY(0)
                    swipeAxis = if (binding.viewPager.scrollState != ViewPager2.SCROLL_STATE_IDLE) {
                        ExtensionPages.SwipeAxis.HORIZONTAL
                    } else {
                        ExtensionPages.SwipeAxis.NONE
                    }
                    if (verticalSwipeLocked) {
                        verticalSwipeLocked = false
                        updatePagerUserInput()
                    }
                }
                MotionEvent.ACTION_MOVE -> {
                    if (swipeAxis == ExtensionPages.SwipeAxis.NONE && swipePointerId != MotionEvent.INVALID_POINTER_ID) {
                        val idx = ev.findPointerIndex(swipePointerId)
                        if (idx >= 0) {
                            val dx = abs(ev.getX(idx) - swipeDownX)
                            val dy = abs(ev.getY(idx) - swipeDownY)
                            val axis = ExtensionPages.classifySwipeAxis(dx, dy, swipeTouchSlop)
                            if (axis != ExtensionPages.SwipeAxis.NONE) {
                                swipeAxis = axis
                                if (axis == ExtensionPages.SwipeAxis.VERTICAL) {
                                    verticalSwipeLocked = true
                                    updatePagerUserInput()
                                }
                            }
                        }
                    }
                }
                MotionEvent.ACTION_POINTER_UP -> {
                    val liftedIndex = ev.actionIndex
                    if (ev.getPointerId(liftedIndex) == swipePointerId) {
                        val replacementIndex = if (liftedIndex == 0) 1 else 0
                        if (replacementIndex < ev.pointerCount) {
                            swipePointerId = ev.getPointerId(replacementIndex)
                            swipeDownX = ev.getX(replacementIndex)
                            swipeDownY = ev.getY(replacementIndex)
                        } else {
                            swipePointerId = MotionEvent.INVALID_POINTER_ID
                        }
                    }
                }
            }
        }
        val shouldReset =
            ev.actionMasked == MotionEvent.ACTION_UP || ev.actionMasked == MotionEvent.ACTION_CANCEL
        return try {
            super.dispatchTouchEvent(ev)
        } finally {
            if (shouldReset) {
                swipeAxis = ExtensionPages.SwipeAxis.NONE
                swipePointerId = MotionEvent.INVALID_POINTER_ID
                if (verticalSwipeLocked) {
                    verticalSwipeLocked = false
                    if (::binding.isInitialized) updatePagerUserInput()
                }
            }
        }
    }

    private fun showMenu(anchor: View) {
        val page = currentPage()
        val type = ExtensionPages.typeOf(page)
        val cloud = platform == ExtensionPlatform.CLOUDSTREAM
        PopupMenu(this, anchor).apply {
            menu.add(0, MENU_REFRESH, 0, R.string.extensions_menu_refresh)
            if (!cloud && !ExtensionPages.isInstalled(page)) {
                menu.add(0, MENU_LANGUAGE, 1, R.string.extensions_menu_language)
            }
            if (!cloud) menu.add(0, MENU_TEST, 2, R.string.extensions_menu_test)
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    MENU_REFRESH -> if (cloud) {
                        CloudstreamExtensionManager.requestRefresh()
                        (currentPageFragment() as? SearchQueryHandler)?.notifyDataChanged()
                    } else {
                        ExtensionRefresh.refresh(this@ExtensionsActivity, this@ExtensionsActivity, type)
                    }
                    MENU_LANGUAGE -> chooseLanguage()
                    MENU_TEST -> ContextCompat.startActivity(
                        this@ExtensionsActivity,
                        Intent(this@ExtensionsActivity, ParserTestActivity::class.java),
                        null
                    )
                }
                true
            }
            show()
        }
    }

    private fun languageLabel(entry: LanguageMapper.Companion.Language): String =
        if (entry == LanguageMapper.Companion.Language.ALL) getString(R.string.extensions_language_all)
        else LanguageMapper.getLanguageName(entry.code)

    private class InstalledState(val count: Int, val pending: Int, val bind: (MaterialButton) -> Unit)

    private val installedStates = HashMap<MediaType, InstalledState>()

    /** Called by the Installed pages: how many are installed and what "Update all" does. */
    internal fun <T> showInstalled(
        type: MediaType, count: Int, pending: List<T>,
        refresh: (suspend () -> Unit)? = null, toItem: (T) -> ExtensionUpdateAll.Item,
    ) {
        installedStates[type] = InstalledState(count, pending.size) { button ->
            ExtensionUpdateAll.bind(button, pending, refresh, toItem)
        }
        if (type == currentType) {
            updateInstalledBar(type, ExtensionPages.isInstalledStatusIndex(binding.viewPager.currentItem))
        }
    }

    /** The row under the segments: count and "Update all" on Installed, the language on Available. */
    private fun updateInstalledBar(type: MediaType, installed: Boolean) {
        val state = installedStates[type]
        binding.extensionsCount.isVisible = installed && state != null && state.count > 0
        if (installed && state != null) {
            binding.extensionsCount.text = resources.getQuantityString(
                R.plurals.extensions_installed_count, state.count, state.count,
            )
            state.bind(binding.extensionsUpdateAll)
        } else {
            binding.extensionsUpdateAll.isVisible = false
            ExtensionUpdateAll.setButtonIconSpinning(binding.extensionsUpdateAll, false)
        }
    }

    private fun updateLanguageChip() {
        val code: String = PrefManager.getVal(PrefName.LangSort)
        val entry = LanguageMapper.Companion.Language.entries.firstOrNull { it.code == code }
            ?: LanguageMapper.Companion.Language.ALL
        binding.extensionsLanguageChip.setDropdownText(languageLabel(entry))
        binding.extensionsLanguageChip.isChecked = entry != LanguageMapper.Companion.Language.ALL
    }

    private fun chooseLanguage() {
        val entries = LanguageMapper.Companion.Language.entries
        val options = entries.map { ChoiceOption(languageLabel(it)) }
        val current: String = PrefManager.getVal(PrefName.LangSort)
        val index = entries.indexOfFirst { it.code == current }.coerceAtLeast(0)
        ChoiceSheet.single(
            this, getString(R.string.extensions_menu_language), options, index,
        ) { selected ->
            PrefManager.setVal(PrefName.LangSort, entries[selected].code)
            updateLanguageChip()
            (currentPageFragment() as? SearchQueryHandler)?.notifyDataChanged()
        }
    }

    fun showAvailable() {
        binding.extensionsStatusToggle.check(R.id.extensionsStatusAvailable)
    }

    fun openRepositories(type: MediaType) {
        if (platform == ExtensionPlatform.CLOUDSTREAM) {
            CloudstreamRepositoriesBottomSheet().show(supportFragmentManager, "cloudstream_repos")
            return
        }
        AddRepositoryBottomSheet.newInstance(
            type,
            ExtensionEmptyState.repositories(type).toList(),
            AddRepositoryBottomSheet::addRepo,
            AddRepositoryBottomSheet::removeRepo
        ).show(supportFragmentManager, "add_repo")
    }

    /**
     * Shows a source's preference screen in place of the lists (or restores
     * the lists). Called by the installed-extension fragments.
     */
    fun showSourcePreferences(show: Boolean, title: String?) {
        if (isFinishing || isDestroyed) return
        binding.viewPager.isVisible = !show
        binding.extensionsTypeTabs.isVisible = !show
        binding.extensionsTabsDivider.isVisible = !show
        binding.extensionsFilterBar.isVisible = !show
        binding.extensionsReposButton.isVisible = !show
        binding.extensionsPlatformLogo.isVisible = !show
        binding.extensionsMenuButton.isVisible = !show
        binding.fragmentExtensionsContainer.isGone = !show
        binding.extensions.text = if (show && title != null) title else getString(R.string.extensions)
        if (show) {
            binding.searchViewText.clearFocus()
            swipeAxis = ExtensionPages.SwipeAxis.NONE
            swipePointerId = MotionEvent.INVALID_POINTER_ID
            verticalSwipeLocked = false
            reorderDragging = false
            updatePagerUserInput()
        }
        updateBackCallback()
    }

    private fun typeLabel(type: MediaType): Int = when (type) {
        MediaType.ANIME -> R.string.extensions_type_anime
        MediaType.MANGA -> R.string.extensions_type_manga
        MediaType.NOVEL -> R.string.extensions_type_novel
    }

    private fun searchHint(type: MediaType): Int = when (type) {
        MediaType.ANIME -> R.string.extensions_search_anime
        MediaType.MANGA -> R.string.extensions_search_manga
        MediaType.NOVEL -> R.string.extensions_search_novel
    }

    private class StatusPagerAdapter(
        activity: AppCompatActivity,
        private var type: MediaType,
    ) : FragmentStateAdapter(activity) {
        @SuppressLint("NotifyDataSetChanged")
        fun setType(newType: MediaType): Boolean {
            if (type == newType) return false
            type = newType
            notifyDataSetChanged()
            return true
        }

        override fun getItemCount(): Int = ExtensionPages.STATUS_PAGE_COUNT

        override fun getItemId(position: Int): Long =
            ExtensionPages.pageOfStatus(type, position).toLong()

        override fun containsItem(itemId: Long): Boolean =
            ExtensionPages.belongsToType(itemId, type)

        override fun createFragment(position: Int): Fragment =
            when (ExtensionPages.pageOfStatus(type, position)) {
                0 -> InstalledAnimeExtensionsFragment()
                1 -> AnimeExtensionsFragment()
                2 -> InstalledMangaExtensionsFragment()
                3 -> MangaExtensionsFragment()
                4 -> InstalledNovelExtensionsFragment()
                5 -> NovelExtensionsFragment()
                else -> AnimeExtensionsFragment()
            }
    }

    private companion object {
        const val KEY_PAGE = "extensions_page"
        const val KEY_TITLE = "extensions_title"
        const val MENU_REFRESH = 1
        const val MENU_LANGUAGE = 2
        const val MENU_TEST = 3
    }
}

/**
 * The two Cloudstream pages (Installed, Available). Their item ids are out of the Aniyomi range,
 * so both pager adapters can share the activity's fragment manager without tag clashes.
 */
private class CloudstreamPagerAdapter(activity: AppCompatActivity) : FragmentStateAdapter(activity) {

    override fun getItemCount(): Int = 2

    override fun getItemId(position: Int): Long = (ID_BASE + position).toLong()

    override fun containsItem(itemId: Long): Boolean =
        itemId == ID_BASE.toLong() || itemId == (ID_BASE + 1).toLong()

    override fun createFragment(position: Int): Fragment =
        if (position == 0) CloudstreamInstalledFragment() else CloudstreamExtensionsFragment()

    companion object {
        const val ID_BASE = 100
    }
}

interface SearchQueryHandler {
    fun updateContentBasedOnQuery(query: String?)
    fun notifyDataChanged()
}
