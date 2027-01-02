package ani.dantotsu.settings

import android.content.Intent
import android.graphics.drawable.Animatable
import androidx.core.net.toUri
import android.os.Build.BRAND
import android.os.Build.DEVICE
import android.os.Build.SUPPORTED_ABIS
import android.os.Build.VERSION.CODENAME
import android.os.Build.VERSION.RELEASE
import android.os.Build.VERSION.SDK_INT
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.activity.addCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BuildConfig
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.SpecialUsers
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ActivitySettingsBinding
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.AppUpdater
import ani.dantotsu.others.CustomBottomDialog
import ani.dantotsu.pop
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.data.DataScreen
import ani.dantotsu.settings.rows.RowAdapter
import ani.dantotsu.settings.rows.ScreenItems
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.screens.NotificationsScreen
import ani.dantotsu.settings.screens.PlayerScreen
import ani.dantotsu.settings.screens.ReaderScreen
import ani.dantotsu.settings.screens.SearchScreen
import ani.dantotsu.settings.screens.SourcesScreen
import ani.dantotsu.settings.screens.TrackingScreen
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.startMainActivity
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.followThemeStatusBarIcons
import ani.dantotsu.toast
import ani.dantotsu.util.AudioHelper
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random


class SettingsActivity : AppCompatActivity(), SettingsHost {
    override val activity: AppCompatActivity get() = this

    /** The home list has no state of its own to re-read. */
    override fun refresh() {}

    lateinit var binding: ActivitySettingsBinding
    private var adultTapCount = 0
    private var adultLastTapAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)

        binding = ActivitySettingsBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val context = this
        binding.apply {
            settingsTitle.setOnClickListener {
                val now = System.currentTimeMillis()
                adultTapCount = if (now - adultLastTapAt <= 1500L) adultTapCount + 1 else 1
                adultLastTapAt = now
                if (adultTapCount >= 4) {
                    adultTapCount = 0
                    val enabled = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
                    val messageRes = if (enabled) R.string.turn_off_adult_content else R.string.turn_on_adult_content
                    customAlertDialog().apply {
                        setTitle(R.string.hentai_and_others)
                        setMessage(messageRes)
                        setPosButton(R.string.yes) {
                            val next = !enabled
                            PrefManager.setVal(PrefName.AdultOnly, next)
                            Anilist.adult = next
                            Anilist.responseCache.clearAll()
                            Anilist.query.invalidateUserStatusCache()
                            Anilist.query.invalidateBannerCache()
                            MainActivity.accountChanged()
                            if (next) {
                                AudioHelper.run(this@SettingsActivity, R.raw.audio)
                            }
                            toast(if (next) R.string.adult_content_turned_on else R.string.adult_content_turned_off)
                        }
                        setNegButton(R.string.no) {}
                        show()
                    }
                }
            }
            settingsVersion.apply {
                text = getString(R.string.version_current, BuildConfig.VERSION_NAME.substringBefore('+'))

                setOnLongClickListener {
                    copyToClipboard(getDeviceInfo(), false)
                    toast(getString(R.string.copied_device_info))
                    return@setOnLongClickListener true
                }

                // MAX MERGE M3 (upstream e1476cc7 badge, own pipeline):
                // read-only outdated indicator. Quiet on failure, no
                // pipeline mutation, no new cache, fdroid always null.
                lifecycleScope.launch(Dispatchers.IO) {
                    val latest = AppUpdater.latestVersionIfNewer(this@SettingsActivity)
                    if (latest != null) {
                        withContext(Dispatchers.Main) {
                            if (isDestroyed) return@withContext
                            text = getString(R.string.version_current_outdated, BuildConfig.VERSION_NAME.substringBefore('+'))
                            setOnClickListener {
                                openLinkInBrowser("https://github.com/${getString(R.string.repo)}/releases/latest")
                            }
                        }
                    }
                }
            }
            settingsContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                topMargin = statusBarHeight
                bottomMargin = navBarHeight
            }

            watchSearchKeyboard()
            backCallback = onBackPressedDispatcher.addCallback(context) { backFromSearch() }
            settingsBack.setOnClickListener { backFromSearch() }

            // Grouped into Account, Media & sources, and App; matches SettingsScreens.all.
            val mainAdapter = RowAdapter(this@SettingsActivity) {}
            mainAdapter.submitList(ScreenItems.build(homeSections(), emptySet()))

            val searchAdapter = ani.dantotsu.settings.search.SettingsSearchAdapter(emptyList())

            settingsRecyclerView.apply {
                adapter = mainAdapter
                layoutManager = LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
            }

            var searchJob: kotlinx.coroutines.Job? = null
            settingsSearchClear.setOnClickListener { settingsSearchBarText.setText("") }

            settingsSearchBarText.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                    updateBackCallback()
                    searchJob?.cancel()
                    val query = s?.toString()?.trim() ?: ""
                    if (query.isNotEmpty()) {
                        settingsFooterLayout.visibility = View.GONE
                        settingsSearchClear.visibility = View.VISIBLE
                        searchJob = lifecycleScope.launch {
                            delay(150L)
                            val results = withContext(Dispatchers.Default) {
                                ani.dantotsu.settings.rows.SettingsIndex.search(context, query).map {
                                    ani.dantotsu.settings.search.SearchableSetting(
                                        title = it.title,
                                        desc = it.summary,
                                        icon = it.icon,
                                        breadcrumbs = it.breadcrumbs,
                                        targetActivity = it.entry.screen.activity,
                                        rowId = it.entry.row.id,
                                    )
                                }
                            }
                            if (results.isNotEmpty()) {
                                searchAdapter.updateResults(results)
                                settingsRecyclerView.adapter = searchAdapter
                                settingsRecyclerView.visibility = View.VISIBLE
                                settingsEmptyLayout.visibility = View.GONE
                            } else {
                                settingsRecyclerView.visibility = View.GONE
                                settingsEmptyLayout.visibility = View.VISIBLE
                            }
                        }
                    } else {
                        settingsRecyclerView.adapter = mainAdapter
                        settingsRecyclerView.visibility = View.VISIBLE
                        settingsEmptyLayout.visibility = View.GONE
                        settingsFooterLayout.visibility = View.VISIBLE
                        settingsSearchClear.visibility = View.GONE
                    }
                }
                override fun afterTextChanged(s: android.text.Editable?) {}
            })

            if (!BuildConfig.FLAVOR.contains("fdroid")) {
                settingsLogo.setOnLongClickListener {
                    lifecycleScope.launch(Dispatchers.IO) {
                        AppUpdater.check(this@SettingsActivity, true)
                    }
                    true
                }
            }

            val currentUserId =
                Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
            val isDeveloper = SpecialUsers.isDeveloper(currentUserId)

            settingBuyMeCoffee.setOnClickListener {
                lifecycleScope.launch {
                    it.pop()
                }
                openLinkInBrowser(getString(R.string.coffee))
            }
            lifecycleScope.launch {
                settingBuyMeCoffee.pop()
            }

            settingsDiscord.setOnClickListener {
                openLinkInBrowser(getString(R.string.discord_invite))
            }

            settingsTelegram.setOnClickListener {
                openLinkInBrowser(getString(R.string.telegram_link))
            }

            loginGithub.setOnClickListener {
                openLinkInBrowser(getString(R.string.github))
            }


            (settingsLogo.drawable as Animatable).start()
            val array = resources.getStringArray(R.array.tips)

            settingsLogo.setSafeOnClickListener {
                (settingsLogo.drawable as Animatable).start()
                snackString(array[(Math.random() * array.size).toInt()], context)
            }

            // Main scope: cancelled with the activity, and show() never runs after it stopped.
            val recreated = savedInstanceState != null
            if (!isDeveloper) {
                val coldStarts = PrefManager.getVal<Int>(PrefName.AppColdStartCount)
                val lastShownAtColdStart = PrefManager.getVal<Int>(PrefName.PcVersionPromptLastColdStart)
                if (PcVersionPrompt.shouldShow(coldStarts, lastShownAtColdStart, isDeveloper, recreated)) {
                    PcVersionPrompt.markShown(coldStarts)
                    customAlertDialog().apply {
                        setTitle(getString(R.string.pc_version_popup_title))
                        setMessage(getString(R.string.pc_version_popup_message))
                        setNegButton(getString(R.string.pc_version_popup_later)) {}
                        setPosButton(getString(R.string.pc_version_popup_download)) {
                            try {
                                startActivity(Intent(Intent.ACTION_VIEW, PcVersionPrompt.RELEASES_URL.toUri()))
                            } catch (_: Exception) {
                                openLinkInBrowser(PcVersionPrompt.RELEASES_URL)
                            }
                        }
                        show()
                    }
                } else {
                    lifecycleScope.launch {
                        delay(2000)
                        if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return@launch
                        run {
                            val now = System.currentTimeMillis()
                            val last = PrefManager.getVal<Long>(PrefName.DonatePromptShownAt)
                            if (DonatePrompt.shouldShow(now, last, Random.nextInt(0, 100), recreated)) {
                                PrefManager.setVal(PrefName.DonatePromptShownAt, now)
                                CustomBottomDialog.newInstance().apply {
                                    title = this@SettingsActivity.getString(R.string.enjoying_app)
                                    addView(TextView(this@SettingsActivity).apply {
                                        text = context.getString(R.string.consider_donating)
                                    })

                                    setNegativeButton(this@SettingsActivity.getString(R.string.no_moners)) {
                                        snackString(R.string.you_be_rich)
                                        dismiss()
                                    }

                                    setPositiveButton(this@SettingsActivity.getString(R.string.donate)) {
                                        settingBuyMeCoffee.performClick()
                                        dismiss()
                                    }
                                    show(supportFragmentManager, "dialog")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    companion object {
        fun getDeviceInfo(): String {
            return """
                Tsubaky Version: ${BuildConfig.VERSION_NAME}
                Device: $BRAND $DEVICE
                Architecture: ${getArch()}
                OS Version: $CODENAME $RELEASE ($SDK_INT)
            """.trimIndent()
        }

        private fun getArch(): String {
            SUPPORTED_ABIS.forEach {
                when (it) {
                    "arm64-v8a" -> return "aarch64"
                    "armeabi-v7a" -> return "arm"
                    "x86_64" -> return "x86_64"
                    "x86" -> return "i686"
                }
            }
            return System.getProperty("os.arch") ?: System.getProperty("os.product.cpu.abi")
            ?: "Unknown Architecture"
        }
    }

    private fun screenRow(screen: SettingsScreen) =
        actionRow(screen.id, screen.title, screen.summary, screen.icon, opensScreen = true) { host, _ ->
            host.activity.startActivity(SettingsScreenActivity.intent(host.activity, screen))
        }

    private fun homeSections() = listOf(
        Section(R.string.settings_section_account, listOf(TrackingScreen, NotificationsScreen).map(::screenRow)),
        Section(R.string.settings_section_media_sources, listOf(PlayerScreen, ReaderScreen, SourcesScreen, SearchScreen).map(::screenRow)),
        Section(
            R.string.app,
            listOf(AppearanceScreen, DataScreen, AboutScreen).map(::screenRow) +
                actionRow(
                    id = "feedback",
                    title = R.string.feedback_and_ideas,
                    summary = R.string.feedback_and_ideas_desc,
                    icon = R.drawable.ic_round_comment_24,
                    opensScreen = true,
                    onClick = { host, _ -> FeedbackHelper.openFeedback(host.activity) },
                ),
        ),
    )

    override fun onResume() {
        super.onResume()
        followThemeStatusBarIcons()
        updateBackCallback()
    }

    private fun backFromSearch() {
        if (binding.settingsSearchBarText.text?.isNotBlank() == true) {
            binding.settingsSearchBarText.setText("")
        } else {
            finish()
        }
    }

    // Predictive back needs the callback off when back would just close the screen. While
    // the keyboard is up it stays off too, so the keyboard takes the first back itself.
    private var backCallback: androidx.activity.OnBackPressedCallback? = null

    private fun keyboardUp() = androidx.core.view.ViewCompat.getRootWindowInsets(binding.settingsSearchBarText)
        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true

    private fun updateBackCallback() {
        backCallback?.isEnabled = !keyboardUp() &&
            binding.settingsSearchBarText.text?.isNotBlank() == true
    }

    /**
     * A tap or a scroll outside the search bar closes the keyboard. Nothing happens on touch
     * down: a back swipe from the edge also starts with one, and the system cancels it.
     */
    private var dismissOnUp = false
    private var downX = 0f
    private var downY = 0f
    private val touchSlop by lazy { android.view.ViewConfiguration.get(this).scaledTouchSlop }

    override fun dispatchTouchEvent(ev: android.view.MotionEvent): Boolean {
        if (this::binding.isInitialized) when (ev.actionMasked) {
            android.view.MotionEvent.ACTION_DOWN -> {
                val field = binding.settingsSearchBarText
                val bar = (field.parent as? android.view.View) ?: field
                val r = android.graphics.Rect()
                bar.getGlobalVisibleRect(r)
                dismissOnUp = field.hasFocus() && !r.contains(ev.rawX.toInt(), ev.rawY.toInt())
                downX = ev.rawX
                downY = ev.rawY
            }
            android.view.MotionEvent.ACTION_MOVE -> if (dismissOnUp) {
                val dy = kotlin.math.abs(ev.rawY - downY)
                if (dy > touchSlop && dy > kotlin.math.abs(ev.rawX - downX)) {
                    dismissOnUp = false
                    hideSearchKeyboard()
                }
            }
            android.view.MotionEvent.ACTION_UP -> if (dismissOnUp) {
                dismissOnUp = false
                hideSearchKeyboard()
            }
            android.view.MotionEvent.ACTION_CANCEL -> dismissOnUp = false
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hideSearchKeyboard() {
        val field = binding.settingsSearchBarText
        (getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
            .hideSoftInputFromWindow(field.windowToken, 0)
        field.clearFocus()
    }

    // Tracks the keyboard so back goes to it first, then clears the search, then leaves.
    // Insets, not the keyboard animation: with animations off there is no animation.
    private fun watchSearchKeyboard() {
        val field = binding.settingsSearchBarText
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(field) { _, insets ->
            if (!insets.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) && field.hasFocus()) {
                field.clearFocus()
            }
            field.post { updateBackCallback() }
            insets
        }
    }

}
