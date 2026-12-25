package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.ImageButton
import android.widget.LinearLayout
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.C
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.media.anime.player.SubtitleLanguageMatch
import ani.dantotsu.connections.subtitles.OpenSubRestItem
import ani.dantotsu.connections.subtitles.OpenSubtitlesRestApi
import ani.dantotsu.connections.subtitles.StremioSub
import ani.dantotsu.connections.subtitles.StremioSubtitles
import ani.dantotsu.connections.subtitles.SubSourceSub
import ani.dantotsu.connections.subtitles.SubSourceSubtitles
import ani.dantotsu.connections.subtitles.WyzieSub
import ani.dantotsu.connections.subtitles.WyzieSubtitles
import ani.dantotsu.databinding.BottomSheetSubtitlesBinding
import ani.dantotsu.databinding.ItemSubtitleCardBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.EpisodeMapper
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.others.IdMappers
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@OptIn(UnstableApi::class)
class SubtitleDialogFragment : BottomSheetDialogFragment() {

    // Models for subtitle list items
    object NoneSubtitleOption
    data class ActiveOnlineSubtitle(val title: String, val provider: String, val idOrUrl: String, val format: String? = null)
    data class OtherServerSubtitle(val serverName: String, val subtitle: Subtitle)
    data class EmbeddedSubtitleTrack(val track: ani.dantotsu.media.anime.player.PlayerTrack, val language: String?, val label: String?)
    enum class TabType { SERVER, ONLINE, LOCAL }

    private var _binding: BottomSheetSubtitlesBinding? = null
    private val binding get() = _binding!!
    val model: MediaDetailsViewModel by activityViewModels()

    private lateinit var episode: Episode
    private var currentSeasonEpisode: EpisodeMapper.SeasonEpisode? = null
    private var searchJob: Job? = null

    // Tab state: 0 = Subtitles, 1 = Online, 2 = Local, 3 = Sync
    private var currentTab = 0
    private var restoredTab: Int? = null

    // Filter states for online tab
    private var selectedProviderFilter = "All"
    private var selectedLanguageFilter = "All"
    private var currentOnlineResults: List<Any> = emptyList()
    private var pendingSelectedKey: String? = null
    private var headerTabButtons: List<Pair<Int, ImageButton>> = emptyList()

    private fun isInSidePanel(): Boolean =
        id == R.id.sidePanelContent || (view?.parent as? View)?.id == R.id.sidePanelContent

    private fun isInPortraitTab(): Boolean =
        id == R.id.portraitSubtitlesContainer || (view?.parent as? View)?.id == R.id.portraitSubtitlesContainer

    private fun isEmbeddedInline(): Boolean = isInSidePanel() || isInPortraitTab()

    fun refreshTracks(currentEp: Episode? = null) {
        if (_binding == null || !isAdded) return
        val prevEpNum = if (::episode.isInitialized) episode.number else null
        if (currentEp != null) episode = currentEp
        if (!::episode.isInitialized) return
        val epChanged = prevEpNum != null && prevEpNum != episode.number
        val media = model.getMedia().value
        val episodeId = "${media?.id ?: 0}-${episode.number}"
        if (epChanged) {
            pendingSelectedKey = null
            currentOnlineResults = model.getFetchedSubtitles(episodeId).orEmpty()
            val actualEpNum = MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt()
                ?: episode.number.filter { it.isDigit() }.toIntOrNull()
                ?: 1
            binding.onlineSearchEditText.setText("${media?.userPreferredName.orEmpty()} Episode $actualEpNum")
        }
        updateActiveSubtitleBadge()
        loadSubtitlesTab(episodeId)
        filterAndDisplayOnlineResults()
        if (epChanged && currentOnlineResults.isEmpty()) {
            performOnlineSearch()
        }
    }

    private fun mapLanguageCode(isoCode: String): String = when (isoCode.lowercase(Locale.ROOT)) {
        "eng", "en", "en-us", "en-gb" -> "English"
        "spa", "es", "es-es", "es-419", "es-la" -> "Spanish"
        "fra", "fr", "fr-fr" -> "French"
        "deu", "de", "de-de" -> "German"
        "ita", "it", "it-it" -> "Italian"
        "por", "pt", "pt-br", "pt-pt" -> "Portuguese"
        "rus", "ru", "ru-ru" -> "Russian"
        "jpn", "ja", "ja-jp" -> "Japanese"
        "zho", "chi", "zh", "zh-cn", "zh-tw" -> "Chinese"
        "ara", "ar", "ar-me", "ar-sa" -> "Arabic"
        "hin", "hi" -> "Hindi"
        "kor", "ko", "ko-kr" -> "Korean"
        "pol", "pl", "pl-pl" -> "Polish"
        "tur", "tr", "tr-tr" -> "Turkish"
        "hun", "hu" -> "Hungarian"
        "ron", "ro", "ro-ro" -> "Romanian"
        "ell", "el", "el-gr" -> "Greek"
        "cze", "cs" -> "Czech"
        "swe", "sv", "sv-se" -> "Swedish"
        "dan", "da" -> "Danish"
        "fin", "fi" -> "Finnish"
        "nor", "no" -> "Norwegian"
        "nld", "nl" -> "Dutch"
        "tha", "th" -> "Thai"
        "vie", "vi" -> "Vietnamese"
        "ind", "id" -> "Indonesian"
        "ukr", "uk", "uk-uk" -> "Ukrainian"
        "heb", "he", "he-il" -> "Hebrew"
        "bul", "bg" -> "Bulgarian"
        "hrv", "hr" -> "Croatian"
        "slk", "sk" -> "Slovak"
        "slv", "sl" -> "Slovenian"
        "mon", "mn" -> "Mongolian"
        "srp", "sr" -> "Serbian"
        else -> isoCode
    }

    private fun matchesLanguage(langText: String, filterLanguage: String): Boolean {
        if (filterLanguage.equals("All", ignoreCase = true)) return true
        val mapped = mapLanguageCode(langText)
        if (mapped.contains(filterLanguage, ignoreCase = true)) return true
        if (langText.contains(filterLanguage, ignoreCase = true)) return true

        val matchCodes = when (filterLanguage.lowercase(Locale.ROOT)) {
            "english" -> listOf("eng", "en", "en-us", "en-gb")
            "spanish" -> listOf("spa", "es", "es-es", "es-419", "es-la")
            "french" -> listOf("fra", "fre", "fr", "fr-fr")
            "german" -> listOf("deu", "ger", "de", "de-de")
            "portuguese" -> listOf("por", "pt", "pt-br", "pt-pt")
            "arabic" -> listOf("ara", "ar", "ar-me", "ar-sa")
            "russian" -> listOf("rus", "ru", "ru-ru")
            "japanese" -> listOf("jpn", "ja", "ja-jp")
            "chinese" -> listOf("zho", "chi", "zh", "zh-cn", "zh-tw")
            "hindi" -> listOf("hin", "hi")
            "korean" -> listOf("kor", "ko", "ko-kr")
            "polish" -> listOf("pol", "pl")
            "turkish" -> listOf("tur", "tr")
            "indonesian" -> listOf("ind", "id")
            "vietnamese" -> listOf("vie", "vi")
            "thai" -> listOf("tha", "th")
            "italian" -> listOf("ita", "it")
            else -> listOf(filterLanguage.lowercase(Locale.ROOT))
        }
        val lower = langText.lowercase(Locale.ROOT)
        return matchCodes.any { lower.contains(it) }
    }

    override fun dismiss() {
        if (isInPortraitTab()) return
        val player = activity as? PlayerActivity
        if (player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismiss()
        }
    }

    override fun dismissAllowingStateLoss() {
        if (isInPortraitTab()) return
        val player = activity as? PlayerActivity
        if (player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismissAllowingStateLoss()
        }
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSubtitlesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStart() {
        super.onStart()
        dialog?.let { dlg ->
            val bottomSheet = dlg.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)
            if (bottomSheet != null) {
                val behavior = BottomSheetBehavior.from(bottomSheet)
                behavior.state = BottomSheetBehavior.STATE_EXPANDED
                behavior.skipCollapsed = true
            }
        }
    }

    private fun installSidePanelHeaderTabs() {
        val player = activity as? PlayerActivity ?: return
        val ctx = requireContext()
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val sizePx = 40f.px
        val tabs = listOf(
            Triple(0, R.drawable.ic_round_search_24, getString(R.string.tab_online)),
            Triple(1, R.drawable.ic_round_subtitles_24, getString(R.string.tab_server_extension)),
        )
        val buttons = mutableListOf<Pair<Int, ImageButton>>()
        val ripple = android.util.TypedValue()
        ctx.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
        tabs.forEach { (tabIndex, iconRes, desc) ->
            val btn = ImageButton(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
                setBackgroundResource(ripple.resourceId)
                setImageResource(iconRes)
                imageTintList = ColorStateList.valueOf(Color.WHITE)
                contentDescription = desc
                alpha = if (currentTab == tabIndex) 1f else 0.5f
                setOnClickListener { switchTab(tabIndex) }
            }
            row.addView(btn)
            buttons.add(tabIndex to btn)
        }
        headerTabButtons = buttons
        player.sidePanel.setHeaderTabs(row)
    }

    private fun updateHeaderTabAlphas() {
        headerTabButtons.forEach { (tabIndex, btn) ->
            btn.alpha = if (currentTab == tabIndex) 1f else 0.5f
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val inSidePanel = isInSidePanel()
        val inline = isEmbeddedInline()
        if (inSidePanel) {
            applySidePanelCompactLayout()
        } else if (isInPortraitTab()) {
            binding.root.background = null
            binding.root.backgroundTintList = null
            binding.subtitlesHandle.isVisible = false
            binding.subtitlesHeaderLayout.isVisible = false
        }

        setupRecyclerViews()
        setupTabNavigation()
        setupOnlineSearchControls()
        setupLocalControls()
        setupSyncControls()

        restoredTab = savedInstanceState?.getInt(STATE_TAB)?.takeIf { it == 0 || it == 1 }
        switchTab(restoredTab ?: 0)

        binding.closeSubtitlesSheet.setOnClickListener {
            dismiss()
        }

        binding.quickSearchOnlineBtn.setOnClickListener {
            switchTab(0)
        }

        binding.onlineSearchEditText.doAfterTextChanged {
            if (isEmbeddedInline() && ::episode.isInitialized) {
                filterAndDisplayOnlineResults()
            }
        }

        model.getMedia().observe(viewLifecycleOwner) { media ->
            val anime = media?.anime ?: return@observe
            val eps = anime.episodes ?: return@observe
            val selectedEpisode = anime.selectedEpisode ?: "1"
            val ep = eps.getEpisode(selectedEpisode) ?: return@observe
            episode = ep

            val actualEpisodeNum = MediaNameAdapter.findEpisodeNumber(ep.number)?.toInt()
                ?: ep.number.filter { it.isDigit() }.toIntOrNull()
                ?: selectedEpisode.toIntOrNull()
                ?: 1
            val episodeId = "${media.id}-${episode.number}"

            // Pre-fill search input
            val animeTitleText = media.userPreferredName
            if (binding.onlineSearchEditText.text.isNullOrBlank()) {
                binding.onlineSearchEditText.setText("$animeTitleText Episode $actualEpisodeNum")
            }

            updateActiveSubtitleBadge()
            loadSubtitlesTab(episodeId)
            loadLocalTab(episodeId)

            // Online cached results check
            val cachedOnline = model.getFetchedSubtitles(episodeId)
            if (cachedOnline != null && cachedOnline.isNotEmpty()) {
                currentOnlineResults = cachedOnline
            }
            if (cachedOnline != null && cachedOnline.isNotEmpty()) {
                filterAndDisplayOnlineResults()
            } else if (currentTab == 0 && currentOnlineResults.isEmpty()) {
                performOnlineSearch()
            }
            // After the episode and cached results, so the online tab does not search blind.
            restoredTab?.let { switchTab(it) }
            restoredTab = null

            // Background metadata & IMDB mapping
            viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                if (media.idIMDB == null) {
                    try {
                        val imdb = IdMappers.getImdbId(media.id)
                        if (imdb != null) {
                            media.idIMDB = imdb
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                    }
                }
                try {
                    currentSeasonEpisode = EpisodeMapper.mapEpisode(media, actualEpisodeNum, ep)
                } catch (e: Exception) {
                    e.printStackTrace()
                }
            }
        }
    }

    private fun setupRecyclerViews() {
        binding.serverSubtitlesRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.onlineSubtitlesRecycler.layoutManager = LinearLayoutManager(requireContext())
        binding.localSubtitlesRecycler.layoutManager = LinearLayoutManager(requireContext())
    }

    private fun setupTabNavigation() {
        // 2-tab layout: 0 = Online (default), 1 = Server / Extension.
        binding.tabOnlineBtn.setOnClickListener { switchTab(0) }
        binding.tabSubtitlesBtn.setOnClickListener { switchTab(1) }
        binding.tabLocalBtn.isVisible = false
        binding.tabSyncBtn.isVisible = false
        updateTabStyles()
    }

    private fun switchTab(tabIndex: Int) {
        currentTab = if (tabIndex == 1) 1 else 0
        updateTabStyles()
        updateHeaderTabAlphas()

        binding.tabOnlineLayout.isVisible = currentTab == 0
        binding.tabSubtitlesLayout.isVisible = currentTab == 1
        binding.tabLocalLayout.isVisible = false
        binding.tabSyncLayout.isVisible = false

        if (currentTab == 0 && ::episode.isInitialized) {
            filterAndDisplayOnlineResults()
            if (currentOnlineResults.isEmpty()) {
                performOnlineSearch()
            }
        } else if (currentTab == 1 && ::episode.isInitialized) {
            val media = model.getMedia().value
            if (media != null) {
                loadSubtitlesTab("${media.id}-${episode.number}")
            }
        }
    }

    private fun applySidePanelCompactLayout() {
        binding.root.background = null
        binding.root.backgroundTintList = null
        // sidePanelContent is a FrameLayout; keep FrameLayout.LayoutParams so measureChildWithMargins succeeds.
        binding.root.layoutParams = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT,
        )
        binding.root.setPadding(0, 0, 0, 0)
        binding.subtitlesHandle.isVisible = false
        binding.subtitlesHeaderLayout.isVisible = false
        (activity as? PlayerActivity)?.sidePanel?.setHeaderTabs(null)
        headerTabButtons = emptyList()

        // Fill remaining vertical space inside the parent LinearLayout and keep bottom rows clear of edge.
        (binding.subtitlesNestedScrollView.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
            lp.height = 0
            lp.weight = 1f
            binding.subtitlesNestedScrollView.layoutParams = lp
        }
        binding.subtitlesNestedScrollView.clipToPadding = false
        binding.subtitlesNestedScrollView.setPadding(0, 0, 0, 24f.px)
        binding.serverSubtitlesRecycler.clipToPadding = false
        binding.serverSubtitlesRecycler.setPadding(0, 2f.px, 0, 8f.px)
        binding.onlineSubtitlesRecycler.clipToPadding = false
        binding.onlineSubtitlesRecycler.setPadding(0, 2f.px, 0, 8f.px)

        // Comfortable 2-tab bar directly below the side panel header.
        val tabCard = binding.tabContainer.parent as? com.google.android.material.card.MaterialCardView
        tabCard?.isVisible = true
        tabCard?.radius = 22f.px.toFloat()
        tabCard?.setCardBackgroundColor(Color.parseColor("#26FFFFFF"))
        (tabCard?.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = 12f.px
            lp.marginEnd = 12f.px
            lp.topMargin = 10f.px
            lp.bottomMargin = 8f.px
            tabCard.layoutParams = lp
        }
        binding.tabContainer.setPadding(3f.px, 3f.px, 3f.px, 3f.px)
        listOf(binding.tabOnlineBtn, binding.tabSubtitlesBtn).forEach { btn ->
            btn.minHeight = 38f.px
            btn.textSize = 12f
            btn.maxLines = 1
            btn.ellipsize = android.text.TextUtils.TruncateAt.END
            btn.setPadding(10f.px, 0, 10f.px, 0)
        }

        // Balanced Tab 1 empty-state banner so icon, text, and action button breathe cleanly.
        val banner = binding.noServerSubsBanner
        banner.setCardBackgroundColor(Color.parseColor("#24FFFFFF"))
        (banner.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = 12f.px
            lp.marginEnd = 12f.px
            lp.topMargin = 6f.px
            lp.bottomMargin = 10f.px
            banner.layoutParams = lp
        }
        (banner.getChildAt(0) as? LinearLayout)?.let { inner ->
            inner.setPadding(14f.px, 12f.px, 14f.px, 12f.px)
            (inner.getChildAt(0) as? android.widget.ImageView)?.let { icon ->
                (icon.layoutParams as? LinearLayout.LayoutParams)?.let { lp ->
                    lp.width = 28f.px
                    lp.height = 28f.px
                    icon.layoutParams = lp
                }
            }
            (inner.getChildAt(1) as? android.widget.TextView)?.let { title ->
                title.setTextColor(Color.WHITE)
                title.textSize = 13.5f
                (title.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    lp.topMargin = 6f.px
                    title.layoutParams = lp
                }
            }
            (inner.getChildAt(2) as? android.widget.TextView)?.let { desc ->
                desc.setTextColor(Color.parseColor("#CCFFFFFF"))
                desc.textSize = 11.5f
                desc.maxLines = 3
                desc.ellipsize = android.text.TextUtils.TruncateAt.END
                (desc.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    lp.topMargin = 4f.px
                    desc.layoutParams = lp
                }
            }
        }
        binding.quickSearchOnlineBtn.apply {
            textSize = 12f
            minHeight = 0
            minimumHeight = 0
            insetTop = 0
            insetBottom = 0
            setPadding(14f.px, 0, 14f.px, 0)
            (layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.height = 38f.px
                lp.topMargin = 10f.px
                layoutParams = lp
            }
        }

        // Comfortable Tab 0 search bar with dark-panel contrast and matched button heights.
        val searchInputLayout = binding.onlineSearchEditText.parent?.parent as? com.google.android.material.textfield.TextInputLayout
        searchInputLayout?.apply {
            boxBackgroundColor = Color.parseColor("#1FFFFFFF")
            boxStrokeColor = Color.parseColor("#4DFFFFFF")
            setStartIconTintList(ColorStateList.valueOf(Color.parseColor("#CCFFFFFF")))
            setEndIconTintList(ColorStateList.valueOf(Color.parseColor("#CCFFFFFF")))
        }
        binding.onlineSearchEditText.apply {
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#99FFFFFF"))
            textSize = 12.5f
            gravity = Gravity.CENTER_VERTICAL
            minHeight = 42f.px
            setPadding(paddingLeft, 8f.px, paddingRight, 8f.px)
            layoutParams = layoutParams.apply { height = 42f.px }
        }
        val searchRow = binding.onlineSearchActionBtn.parent as? ViewGroup
        (searchRow?.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.marginStart = 12f.px
            lp.marginEnd = 12f.px
            lp.topMargin = 2f.px
            lp.bottomMargin = 8f.px
            searchRow.layoutParams = lp
        }
        binding.onlineSearchActionBtn.apply {
            textSize = 12f
            minHeight = 0
            minimumHeight = 0
            minWidth = 0
            minimumWidth = 0
            setPadding(12f.px, 0, 12f.px, 0)
            (layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.height = 42f.px
                lp.marginStart = 8f.px
                layoutParams = lp
            }
        }
        binding.onlineRefreshBtn.apply {
            iconSize = 20f.px
            (layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                lp.width = 42f.px
                lp.height = 42f.px
                lp.marginStart = 6f.px
                layoutParams = lp
            }
        }
        val chipScroll = binding.onlineFilterChipGroup.parent as? View
        chipScroll?.setPadding(12f.px, 0, 12f.px, 0)
        (chipScroll?.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
            lp.bottomMargin = 8f.px
            chipScroll.layoutParams = lp
        }
        for (i in 0 until binding.onlineFilterChipGroup.childCount) {
            val chip = binding.onlineFilterChipGroup.getChildAt(i) as? com.google.android.material.chip.Chip ?: continue
            chip.chipMinHeight = 34f.px.toFloat()
            chip.setEnsureMinTouchTargetSize(false)
            chip.textSize = 11.5f
            chip.chipStartPadding = 8f.px.toFloat()
            chip.chipEndPadding = 8f.px.toFloat()
        }
        binding.noOnlineSubsBanner.apply {
            setPadding(16f.px, 14f.px, 16f.px, 14f.px)
            (getChildAt(1) as? android.widget.TextView)?.setTextColor(Color.WHITE)
            (getChildAt(2) as? android.widget.TextView)?.setTextColor(Color.parseColor("#B3FFFFFF"))
        }
    }

    private fun updateTabStyles() {
        val inSidePanel = isInSidePanel()
        val selectedBgColor = if (inSidePanel) {
            ColorUtils.setAlphaComponent(PrefManager.getVal<Int>(PrefName.PrimaryColor), 235)
        } else {
            com.google.android.material.color.MaterialColors.getColor(
                binding.tabContainer,
                com.google.android.material.R.attr.colorSecondaryContainer
            )
        }
        val selectedTextColor = if (inSidePanel) {
            // Pick dark text on light/white accent pills and white text on dark pills for readability.
            if (ColorUtils.calculateLuminance(selectedBgColor) > 0.5) {
                Color.parseColor("#111111")
            } else {
                Color.WHITE
            }
        } else {
            com.google.android.material.color.MaterialColors.getColor(
                binding.tabContainer,
                com.google.android.material.R.attr.colorOnSecondaryContainer
            )
        }
        val unselectedTextColor = if (inSidePanel) {
            Color.parseColor("#CCFFFFFF")
        } else {
            com.google.android.material.color.MaterialColors.getColor(
                binding.tabContainer,
                com.google.android.material.R.attr.colorOnSurfaceVariant
            )
        }

        listOf(
            binding.tabOnlineBtn,
            binding.tabSubtitlesBtn,
        ).forEachIndexed { index, button ->
            if (currentTab == index) {
                if (inSidePanel) {
                    button.backgroundTintList = null
                    button.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = 18f.px.toFloat()
                        setColor(selectedBgColor)
                    }
                } else {
                    button.setBackgroundResource(R.drawable.badge_bg_rounded)
                    button.backgroundTintList = ColorStateList.valueOf(selectedBgColor)
                }
                button.setTextColor(selectedTextColor)
            } else {
                button.setBackgroundResource(android.R.color.transparent)
                button.backgroundTintList = null
                button.setTextColor(unselectedTextColor)
            }
        }
    }

    private fun setupOnlineSearchControls() {
        binding.onlineSearchActionBtn.setOnClickListener {
            performOnlineSearch()
        }

        binding.onlineRefreshBtn.setOnClickListener {
            val media = model.getMedia().value
            if (media != null && ::episode.isInitialized) {
                val episodeId = "${media.id}-${episode.number}"
                model.clearFetchedSubtitles(episodeId)
                val selectedEpisode = media.anime?.selectedEpisode ?: "1"
                val episodeNum = selectedEpisode.toIntOrNull() ?: 1
                model.clearFetchedSubtitles("${media.id}-$episodeNum")
                currentOnlineResults = emptyList()
                performOnlineSearch()
            }
        }

        binding.onlineSearchEditText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                performOnlineSearch()
                true
            } else false
        }

        // Provider chips
        binding.chipProviderAll.setOnClickListener {
            selectedProviderFilter = "All"
            uncheckOtherProviderChips(binding.chipProviderAll.id)
            filterAndDisplayOnlineResults()
        }
        binding.chipProviderWyzie.setOnClickListener {
            selectedProviderFilter = "Wyzie"
            uncheckOtherProviderChips(binding.chipProviderWyzie.id)
            filterAndDisplayOnlineResults()
        }
        binding.chipProviderStremio.setOnClickListener {
            selectedProviderFilter = "OpenSubtitles"
            uncheckOtherProviderChips(binding.chipProviderStremio.id)
            filterAndDisplayOnlineResults()
        }
        binding.chipProviderSubSource.setOnClickListener {
            selectedProviderFilter = "SubSource"
            uncheckOtherProviderChips(binding.chipProviderSubSource.id)
            filterAndDisplayOnlineResults()
        }

        // Language filter chips
        setupLanguageChips()
    }

    private fun uncheckOtherProviderChips(selectedId: Int) {
        binding.chipProviderAll.isChecked = selectedId == binding.chipProviderAll.id
        binding.chipProviderWyzie.isChecked = selectedId == binding.chipProviderWyzie.id
        binding.chipProviderStremio.isChecked = selectedId == binding.chipProviderStremio.id
        binding.chipProviderSubSource.isChecked = selectedId == binding.chipProviderSubSource.id
    }

    private fun setupLanguageChips() {
        val langChips = listOf(
            Pair(binding.chipLangEng, "English"),
            Pair(binding.chipLangSpa, "Spanish"),
            Pair(binding.chipLangFre, "French"),
            Pair(binding.chipLangGer, "German"),
            Pair(binding.chipLangPor, "Portuguese"),
            Pair(binding.chipLangAra, "Arabic")
        )

        for ((chip, lang) in langChips) {
            chip.setOnCheckedChangeListener { _, isChecked ->
                if (isChecked) {
                    langChips.filter { it.first.id != chip.id }.forEach { it.first.isChecked = false }
                    selectedLanguageFilter = lang
                } else {
                    selectedLanguageFilter = "All"
                }
                filterAndDisplayOnlineResults()
            }
        }
    }

    private fun setupLocalControls() {
        binding.importLocalSubCard.setOnClickListener {
            (requireActivity() as? PlayerActivity)?.requestLocalSubtitle()
            dismiss()
        }
    }

    private fun updateActiveSubtitleBadge() {
        val exoActivity = activity as? PlayerActivity
        val subManager = exoActivity?.subtitleManager
        val isOnlineActive = subManager?.activeSubtitleId != null &&
            subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
            subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
        val activeOnlineName = if (isOnlineActive) subManager?.activeSubtitleDisplayName else null

        val media = model.getMedia().value ?: return
        val savedEpSub = EpisodeSubtitleStore.getSavedSubtitle(media.id, episode.number)
        val onlineName = activeOnlineName ?: savedEpSub?.let { "${it.displayName} (${it.provider})" }
        val savedLang: String? = PrefManager.getNullableCustomVal(legacySubLangKey(media.id, episode.number), null, String::class.java)

        val badgeText = when {
            onlineName != null -> {
                getString(R.string.active_sub_prefix, onlineName)
            }
            savedLang == null || savedLang == "None" -> getString(R.string.status_sub_off)
            savedLang.startsWith("[Local]") -> {
                val clean = savedLang.removePrefix("[Local]").trim()
                getString(R.string.active_sub_prefix, "Local: $clean")
            }
            savedLang.startsWith("Embedded:") -> {
                val trackName = SubtitleLanguageMatch.embeddedLabel(savedLang)
                getString(R.string.active_sub_prefix, "Stream: $trackName")
            }
            savedLang.startsWith("Online:") -> {
                PrefManager.setCustomVal(legacySubLangKey(media.id, episode.number), null)
                getString(R.string.status_sub_off)
            }
            else -> getString(R.string.active_sub_prefix, "${mapLanguageCode(savedLang)} [Server]")
        }

        binding.activeSubBadge.text = badgeText
    }

    private fun buildEmbeddedAndServerItems(): MutableList<Any> {
        val media = model.getMedia().value ?: return mutableListOf()
        val items = mutableListOf<Any>()
        val savedLang: String? = PrefManager.getNullableCustomVal(legacySubLangKey(media.id, episode.number), null, String::class.java)

        // 1. None Option
        items.add(NoneSubtitleOption)

        // 2. Active External Subtitle (Online or Local)
        val exoActivity = activity as? PlayerActivity
        val subManager = exoActivity?.subtitleManager
        val isOnlineActive = subManager?.activeSubtitleId != null &&
            subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
            subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
        val savedEpSub = EpisodeSubtitleStore.getSavedSubtitle(media.id, episode.number)

        val hasActiveOnlineCard = isOnlineActive || savedEpSub != null
        if (isOnlineActive) {
            val displayName = subManager!!.activeSubtitleDisplayName ?: "Online Subtitle"
            val title = displayName.substringBefore(" (")
            val provider = displayName.substringAfter(" (", "Online").removeSuffix(")")
            val id = subManager.activeSubtitleId ?: ""
            items.add(ActiveOnlineSubtitle(title, provider, id))
        } else if (savedEpSub != null) {
            items.add(ActiveOnlineSubtitle(savedEpSub.displayName, savedEpSub.provider, savedEpSub.id))
        } else if (savedLang?.startsWith("[Local]") == true) {
            items.add(Subtitle(language = savedLang, url = ""))
        }

        fun normalizeSubUrl(url: String?): String =
            url.orEmpty().trim().substringBefore('#').lowercase(Locale.ROOT)

        fun normalizeSubLabel(value: String?): String =
            value.orEmpty().trim().lowercase(Locale.ROOT)

        val seenServerUrls = HashSet<String>()
        val seenServerLangs = HashSet<String>()

        // 3. Current Server's Extractor Subtitles (deduplicated by URL, or language if URL is blank)
        val currentExtractor = episode.extractors?.find { it.server.name == episode.selectedExtractor }
        if (currentExtractor != null && currentExtractor.subtitles.isNotEmpty()) {
            currentExtractor.subtitles.forEach { sub ->
                val urlKey = normalizeSubUrl(sub.file.url)
                val langKey = normalizeSubLabel(sub.language)
                val isDup = if (urlKey.isNotEmpty()) {
                    !seenServerUrls.add(urlKey)
                } else {
                    langKey.isNotEmpty() && !seenServerLangs.add(langKey)
                }
                if (!isDup) {
                    if (langKey.isNotEmpty()) seenServerLangs.add(langKey)
                    items.add(sub)
                }
            }
        }

        // 4. Embedded Player Tracks (synced with PlayerActivity.currentTracks from onSelectTrack)
        val liveSubTracks = exoActivity?.currentTracks
            ?.filter { it.type == ani.dantotsu.media.anime.player.TrackType.SUBTITLE }
            .orEmpty()
        val liveSelectedById = liveSubTracks.associate { it.id to it.selected }
        val engineTracks = exoActivity?.playerManager?.playbackEngine?.availableTracks
            ?.filter { it.type == ani.dantotsu.media.anime.player.TrackType.SUBTITLE }
            .orEmpty()
        val tracks = (if (engineTracks.isNotEmpty()) engineTracks else liveSubTracks).map { track ->
            if (liveSelectedById.isNotEmpty()) {
                track.copy(selected = liveSelectedById[track.id] ?: false)
            } else {
                track
            }
        }
        val seenEmbeddedLabels = HashSet<String>()
        if (tracks.isNotEmpty()) {
            tracks.forEach { track ->
                val lang = track.language
                val label = track.name
                if (lang.equals("none", ignoreCase = true) && label.isNullOrBlank()) return@forEach
                if (track.external) {
                    val fileKey = normalizeSubUrl(track.externalFilename)
                    val isOnlineSynth = label?.startsWith("Online:") == true ||
                        fileKey.contains("online_subtitle_")
                    if (isOnlineSynth && hasActiveOnlineCard) return@forEach
                    val isServerSynth = label?.startsWith("Server:") == true ||
                        fileKey.contains("server_sub_")
                    val normLang = normalizeSubLabel(lang)
                    val strippedServerLang = normalizeSubLabel(label?.removePrefix("Server:"))
                    if (isServerSynth && (normLang in seenServerLangs || strippedServerLang in seenServerLangs)) {
                        return@forEach
                    }
                    if (fileKey.isNotEmpty() && fileKey in seenServerUrls) return@forEach
                    if (isServerSynth && normLang.isNotEmpty()) seenServerLangs.add(normLang)
                    if (fileKey.isNotEmpty()) seenServerUrls.add(fileKey)
                }
                val dedupKey = "${normalizeSubLabel(lang)}|${normalizeSubLabel(label)}|${track.external}"
                if (seenEmbeddedLabels.add(dedupKey)) {
                    items.add(EmbeddedSubtitleTrack(track, lang, label))
                }
            }
        }

        // 5. Other Servers' Subtitles for this Episode (deduplicated against current server & each other)
        val seenOtherKeys = HashSet<String>()
        episode.extractors?.forEach { extractor ->
            if (extractor.server.name != episode.selectedExtractor && extractor.subtitles.isNotEmpty()) {
                extractor.subtitles.forEach { sub ->
                    val urlKey = normalizeSubUrl(sub.file.url)
                    if (urlKey.isNotEmpty() && urlKey in seenServerUrls) return@forEach
                    val otherKey = if (urlKey.isNotEmpty()) urlKey else {
                        "${normalizeSubLabel(extractor.server.name)}|${normalizeSubLabel(sub.language)}"
                    }
                    if (seenOtherKeys.add(otherKey)) {
                        items.add(OtherServerSubtitle(extractor.server.name, sub))
                    }
                }
            }
        }

        val subManagerRef = exoActivity?.subtitleManager
        val activeOnlineId = if (isOnlineActive) subManagerRef?.activeSubtitleId else null
        val reopenSource = resolveSubtitleSource(
            activeOnlineId,
            savedEpSub != null,
            savedLang,
            episode.selectedSubtitle
        )
        val engineSubTracks = exoActivity?.playerManager?.playbackEngine?.availableTracks
            ?.filter { it.type == ani.dantotsu.media.anime.player.TrackType.SUBTITLE }
            .orEmpty()
        android.util.Log.e(
            "SubsDebug",
            "Dialog reopen: mediaId=${media.id} ep=${episode.number} pendingKey=$pendingSelectedKey " +
                "activeSubId=${subManagerRef?.activeSubtitleId} activeName=${subManagerRef?.activeSubtitleDisplayName} " +
                "isOnlineActive=$isOnlineActive savedEpSubId=${savedEpSub?.id} savedLang=$savedLang " +
                "selectedSubtitle=${episode.selectedSubtitle} source=$reopenSource " +
                "engineSubCount=${engineSubTracks.size} selectedIds=${engineSubTracks.filter { it.selected }.map { it.id }}"
        )

        return items
    }

    private fun logSubTap(kind: String, id: String?, title: String?, urlOrPath: String?, isExternal: Boolean) {
        android.util.Log.e(
            "SubsDebug",
            "Dialog tap: kind=$kind id=$id title=$title urlOrPath=$urlOrPath isExternal=$isExternal"
        )
    }

    private fun clearLegacyNoneForOnline(mediaId: Int) {
        val key = legacySubLangKey(mediaId, episode.number)
        if (PrefManager.getNullableCustomVal(key, null, String::class.java) == "None") {
            PrefManager.setCustomVal(key, null)
        }
    }

    private fun loadSubtitlesTab(episodeId: String) {
        val items = buildEmbeddedAndServerItems()
        // Count actual server/embedded/other-server entries so an active online sub cannot hide the empty state.
        val hasAnySubtitles = items.any {
            (it is Subtitle && it.file.url.isNotBlank()) ||
                it is EmbeddedSubtitleTrack ||
                it is OtherServerSubtitle
        }
        binding.noServerSubsBanner.isVisible = !hasAnySubtitles
        binding.serverSubtitlesRecycler.adapter = SubtitleAdapter(items, TabType.SERVER)
    }

    private fun loadLocalTab(episodeId: String) {
        val localSubs = model.getLocalSubtitles(episodeId)
        binding.noLocalSubsBanner.isVisible = localSubs.isEmpty()
        binding.localSubtitlesRecycler.adapter = SubtitleAdapter(localSubs, TabType.LOCAL)
    }

    private fun performOnlineSearch() {
        searchJob?.cancel()
        val media = model.getMedia().value ?: return

        binding.onlineLoadingLayout.isVisible = true
        binding.noOnlineSubsBanner.isVisible = false
        binding.onlineSubtitlesRecycler.isVisible = false

        val queryText = binding.onlineSearchEditText.text?.toString()?.trim() ?: ""

        searchJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            try {
                val imdbId = media.idIMDB ?: IdMappers.getImdbId(media.id)
                if (imdbId != null) {
                    media.idIMDB = imdbId
                }

                val actualEpNum = if (this@SubtitleDialogFragment::episode.isInitialized) {
                    MediaNameAdapter.findEpisodeNumber(episode.number)?.toInt()
                        ?: episode.number.filter { it.isDigit() }.toIntOrNull()
                        ?: 1
                } else 1

                val parsedEpFromQuery = if (queryText.isNotBlank()) {
                    MediaNameAdapter.findEpisodeNumber(queryText)?.toInt()
                } else null
                val targetEpisodeNum = parsedEpFromQuery ?: actualEpNum

                val seasonEpisode = EpisodeMapper.mapEpisode(
                    media,
                    targetEpisodeNum,
                    if (this@SubtitleDialogFragment::episode.isInitialized) episode else null
                )
                currentSeasonEpisode = seasonEpisode

                val onlineSubs = mutableListOf<Any>()
                val onlineEnabled = PrefManager.getVal<Boolean>(PrefName.OnlineSubtitlesEnabled)
                val enabledProviders = PrefManager.getVal<Set<String>>(PrefName.OnlineSubtitleProviders)
                if (onlineEnabled && imdbId != null) {
                    // Query all enabled subtitle providers concurrently; isolate errors per provider.
                    val resultsByProvider = coroutineScope {
                        val tasks = mutableListOf<kotlinx.coroutines.Deferred<Pair<String, List<Any>>>>()
                        if ("Wyzie" in enabledProviders) {
                            tasks += async {
                                "Wyzie" to runCatching {
                                    WyzieSubtitles.getWyzieSubtitles(imdbId, seasonEpisode.season, seasonEpisode.episode)
                                }.onFailure { it.printStackTrace() }.getOrDefault(emptyList())
                            }
                        }
                        if ("SubSource" in enabledProviders) {
                            tasks += async {
                                "SubSource" to runCatching {
                                    SubSourceSubtitles.getSubtitles(imdbId, targetEpisodeNum, seasonEpisode.season)
                                }.onFailure { it.printStackTrace() }.getOrDefault(emptyList())
                            }
                        }
                        if ("OpenSubtitles" in enabledProviders) {
                            tasks += async {
                                "OpenSubtitles" to runCatching {
                                    OpenSubtitlesRestApi.search(imdbId, targetEpisodeNum, seasonEpisode.season, queryText)
                                }.onFailure { it.printStackTrace() }.getOrDefault(emptyList())
                            }
                        }
                        if ("Stremio" in enabledProviders) {
                            tasks += async {
                                "Stremio" to runCatching {
                                    StremioSubtitles.getSubtitles(media, seasonEpisode.season, seasonEpisode.episode)
                                }.onFailure { it.printStackTrace() }.getOrDefault(emptyList())
                            }
                        }
                        tasks.awaitAll()
                    }
                    // Preserve provider order and deduplicate Stremio entries after all fetches finish.
                    var stremioRaw: List<StremioSub> = emptyList()
                    resultsByProvider.forEach { (provider, items) ->
                        if (provider == "Stremio") {
                            stremioRaw = items.filterIsInstance<StremioSub>()
                        } else {
                            onlineSubs.addAll(items)
                        }
                    }
                    if (stremioRaw.isNotEmpty()) {
                        val existingUrls = onlineSubs.mapNotNull {
                            when (it) {
                                is WyzieSub -> it.url
                                is StremioSub -> it.url
                                else -> null
                            }
                        }.toSet()
                        val uniqueStremio = stremioRaw.filter { sub ->
                            sub.url !in existingUrls && (!sub.id.contains(":1:1") || targetEpisodeNum == 1)
                        }
                        onlineSubs.addAll(uniqueStremio)
                    }
                }

                withContext(Dispatchers.Main) {
                    if (_binding == null || !isAdded) return@withContext
                    binding.onlineLoadingLayout.isVisible = false
                    currentOnlineResults = onlineSubs
                    model.saveFetchedSubtitles("${media.id}-${targetEpisodeNum}", onlineSubs)
                    filterAndDisplayOnlineResults()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                withContext(Dispatchers.Main) {
                    if (_binding == null || !isAdded) return@withContext
                    binding.onlineLoadingLayout.isVisible = false
                    filterAndDisplayOnlineResults()
                }
            }
        }
    }

    private fun filterAndDisplayOnlineResults() {
        var filtered = currentOnlineResults

        // Provider Filter
        if (selectedProviderFilter == "Wyzie") {
            filtered = filtered.filterIsInstance<WyzieSub>()
        } else if (selectedProviderFilter == "OpenSubtitles" || selectedProviderFilter == "Stremio") {
            filtered = filtered.filter { it is StremioSub || it is OpenSubRestItem }
        } else if (selectedProviderFilter == "SubSource") {
            filtered = filtered.filterIsInstance<SubSourceSub>()
        }

        // Language Filter
        if (selectedLanguageFilter != "All") {
            filtered = filtered.filter { item ->
                when (item) {
                    is WyzieSub -> matchesLanguage(item.language, selectedLanguageFilter) ||
                            matchesLanguage(item.displayLabel, selectedLanguageFilter)
                    is StremioSub -> matchesLanguage(item.lang, selectedLanguageFilter)
                    is SubSourceSub -> matchesLanguage(item.lang, selectedLanguageFilter)
                    is OpenSubRestItem -> matchesLanguage(item.language, selectedLanguageFilter)
                    else -> true
                }
            }
        }

        // Text Search Filter if user entered custom text
        val queryText = binding.onlineSearchEditText.text?.toString()?.trim() ?: ""
        if (queryText.isNotEmpty() && !queryText.startsWith(model.getMedia().value?.userPreferredName ?: "", ignoreCase = true)) {
            filtered = filtered.filter { item ->
                when (item) {
                    is WyzieSub -> item.displayLabel.contains(queryText, ignoreCase = true) ||
                            item.language.contains(queryText, ignoreCase = true) ||
                            item.format.contains(queryText, ignoreCase = true)
                    is StremioSub -> item.lang.contains(queryText, ignoreCase = true) ||
                            mapLanguageCode(item.lang).contains(queryText, ignoreCase = true)
                    is SubSourceSub -> item.releaseName.contains(queryText, ignoreCase = true) ||
                            item.lang.contains(queryText, ignoreCase = true)
                    is OpenSubRestItem -> item.fileName.contains(queryText, ignoreCase = true) ||
                            item.language.contains(queryText, ignoreCase = true)
                    else -> true
                }
            }
        }

        // Keep Tab 0 strictly Online (portrait & landscape) with an explicit "Off" row pinned at the top.
        val onlineItems = ArrayList<Any>(filtered.size + 1)
        onlineItems.add(NoneSubtitleOption)
        onlineItems.addAll(filtered)
        binding.noOnlineSubsBanner.isVisible = filtered.isEmpty()
        binding.onlineSubtitlesRecycler.isVisible = true
        binding.onlineSubtitlesRecycler.adapter = SubtitleAdapter(onlineItems, TabType.ONLINE)
    }

    // ==========================================
    // TAB 4: SYNC CONTROLS
    // ==========================================
    private var audioCapturedTime: Long? = null
    private var subCapturedTime: Long? = null

    private fun setupSyncControls() {
        val subtitleManager = (activity as? PlayerActivity)?.subtitleManager

        fun updateSubDelayDisplay() {
            val delay = subtitleManager?.subtitleDelayMs ?: 0L
            val seconds = delay / 1000.0
            val formatted = if (delay >= 0) String.format(Locale.ROOT, "+%.1fs", seconds) else String.format(Locale.ROOT, "%.1fs", seconds)
            binding.subDelayValueText.text = formatted
            when {
                delay == 0L -> {
                    binding.subDelayStatusBadge.text = getString(R.string.sync_in_sync)
                    binding.subDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                }
                delay > 0 -> {
                    binding.subDelayStatusBadge.text = getString(R.string.sync_delayed)
                    binding.subDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(com.google.android.material.R.attr.colorTertiary))
                }
                else -> {
                    binding.subDelayStatusBadge.text = getString(R.string.sync_earlier)
                    binding.subDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(com.google.android.material.R.attr.colorSecondary))
                }
            }
        }

        fun updateAudioDelayDisplay() {
            val delay = subtitleManager?.audioDelayMs ?: 0L
            val seconds = delay / 1000.0
            val formatted = if (delay >= 0) String.format(Locale.ROOT, "+%.1fs", seconds) else String.format(Locale.ROOT, "%.1fs", seconds)
            binding.audioDelayValueText.text = formatted
            when {
                delay == 0L -> {
                    binding.audioDelayStatusBadge.text = getString(R.string.sync_in_sync)
                    binding.audioDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(androidx.appcompat.R.attr.colorPrimary))
                }
                delay > 0 -> {
                    binding.audioDelayStatusBadge.text = getString(R.string.sync_delayed)
                    binding.audioDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(com.google.android.material.R.attr.colorTertiary))
                }
                else -> {
                    binding.audioDelayStatusBadge.text = getString(R.string.sync_earlier)
                    binding.audioDelayStatusBadge.backgroundTintList = ColorStateList.valueOf(requireContext().getThemeColor(com.google.android.material.R.attr.colorSecondary))
                }
            }
        }

        // Subtitle Delay chips
        binding.subDelayMinus500.setOnClickListener {
            val current = subtitleManager?.subtitleDelayMs ?: 0L
            subtitleManager?.setSubtitleDelay(current - 500L)
            updateSubDelayDisplay()
        }
        binding.subDelayMinus100.setOnClickListener {
            val current = subtitleManager?.subtitleDelayMs ?: 0L
            subtitleManager?.setSubtitleDelay(current - 100L)
            updateSubDelayDisplay()
        }
        binding.subDelayReset.setOnClickListener {
            subtitleManager?.setSubtitleDelay(0L)
            updateSubDelayDisplay()
        }
        binding.subDelayPlus100.setOnClickListener {
            val current = subtitleManager?.subtitleDelayMs ?: 0L
            subtitleManager?.setSubtitleDelay(current + 100L)
            updateSubDelayDisplay()
        }
        binding.subDelayPlus500.setOnClickListener {
            val current = subtitleManager?.subtitleDelayMs ?: 0L
            subtitleManager?.setSubtitleDelay(current + 500L)
            updateSubDelayDisplay()
        }

        // Audio Delay chips
        binding.audioDelayMinus500.setOnClickListener {
            val current = subtitleManager?.audioDelayMs ?: 0L
            subtitleManager?.setAudioDelay(current - 500L)
            updateAudioDelayDisplay()
        }
        binding.audioDelayMinus100.setOnClickListener {
            val current = subtitleManager?.audioDelayMs ?: 0L
            subtitleManager?.setAudioDelay(current - 100L)
            updateAudioDelayDisplay()
        }
        binding.audioDelayReset.setOnClickListener {
            subtitleManager?.setAudioDelay(0L)
            updateAudioDelayDisplay()
        }
        binding.audioDelayPlus100.setOnClickListener {
            val current = subtitleManager?.audioDelayMs ?: 0L
            subtitleManager?.setAudioDelay(current + 100L)
            updateAudioDelayDisplay()
        }
        binding.audioDelayPlus500.setOnClickListener {
            val current = subtitleManager?.audioDelayMs ?: 0L
            subtitleManager?.setAudioDelay(current + 500L)
            updateAudioDelayDisplay()
        }

        // Live Sync Helper
        fun formatTime(ms: Long): String {
            val totalSec = ms / 1000
            val m = totalSec / 60
            val s = totalSec % 60
            val millis = (ms % 1000) / 100
            return String.format(Locale.ROOT, "%02d:%02d.%d", m, s, millis)
        }

        fun checkAndCalculateSync() {
            val a = audioCapturedTime
            val s = subCapturedTime
            if (a != null && s != null) {
                val offset = a - s
                subtitleManager?.setSubtitleDelay(offset)
                updateSubDelayDisplay()
                val offsetStr = if (offset >= 0) "+${offset}ms" else "${offset}ms"
                binding.syncHelperStatusText.text = "Audio: ${formatTime(a)} | Sub: ${formatTime(s)}\nCalculated offset: $offsetStr (Applied!)"
                toast(getString(R.string.sync_applied_toast, offsetStr))
                audioCapturedTime = null
                subCapturedTime = null
            }
        }

        binding.syncHearingAudioBtn.setOnClickListener {
            val currentPos = (activity as? PlayerActivity)?.playerManager?.playbackEngine?.positionMs ?: 0L
            audioCapturedTime = currentPos
            binding.syncHelperStatusText.text = getString(R.string.sync_audio_captured, formatTime(currentPos))
            checkAndCalculateSync()
        }

        binding.syncSeenSubtitleBtn.setOnClickListener {
            val currentPos = (activity as? PlayerActivity)?.playerManager?.playbackEngine?.positionMs ?: 0L
            subCapturedTime = currentPos
            binding.syncHelperStatusText.text = getString(R.string.sync_sub_captured, formatTime(currentPos))
            checkAndCalculateSync()
        }

        updateSubDelayDisplay()
        updateAudioDelayDisplay()
    }

    // ==========================================
    // RECYCLER VIEW ADAPTER
    // ==========================================
    inner class SubtitleAdapter(
        private val items: List<Any>,
        private val tabType: TabType
    ) : RecyclerView.Adapter<SubtitleAdapter.SubtitleViewHolder>() {

        inner class SubtitleViewHolder(val binding: ItemSubtitleCardBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): SubtitleViewHolder {
            val binding = ItemSubtitleCardBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
            return SubtitleViewHolder(binding)
        }

        private val selectedPositions = HashSet<Int>()

        private fun finishSelection(selectedKey: String, clickedPos: Int = RecyclerView.NO_POSITION) {
            pendingSelectedKey = selectedKey
            updateActiveSubtitleBadge()
            if (isEmbeddedInline()) {
                val toNotify = HashSet(selectedPositions)
                selectedPositions.clear()
                if (clickedPos != RecyclerView.NO_POSITION) {
                    selectedPositions.add(clickedPos)
                    toNotify.add(clickedPos)
                }
                toNotify.forEach { pos ->
                    if (pos in items.indices) notifyItemChanged(pos)
                }
            } else {
                dismiss()
            }
        }

        @SuppressLint("SetTextI18n")
        override fun onBindViewHolder(holder: SubtitleViewHolder, position: Int) {
            val itemBinding = holder.binding
            val item = items[position]
            val inSidePanel = isInSidePanel()

            val primaryColor = PrefManager.getVal<Int>(PrefName.PrimaryColor)
            val highlightColor = ColorUtils.setAlphaComponent(primaryColor, if (inSidePanel) 64 else 35)
            val borderSelectedColor = ColorUtils.setAlphaComponent(primaryColor, if (inSidePanel) 220 else 180)
            val normalBorderColor = if (inSidePanel) {
                Color.parseColor("#33FFFFFF")
            } else {
                try {
                    val themeColor = requireContext().getThemeColor(com.google.android.material.R.attr.colorSurfaceVariant)
                    if (themeColor != 0) themeColor else ContextCompat.getColor(requireContext(), R.color.grey_20)
                } catch (_: Exception) {
                    ContextCompat.getColor(requireContext(), R.color.grey_20)
                }
            }
            if (inSidePanel) {
                (itemBinding.subtitleCardRoot.layoutParams as? ViewGroup.MarginLayoutParams)?.let { lp ->
                    lp.marginStart = 12f.px
                    lp.marginEnd = 12f.px
                    lp.topMargin = 4f.px
                    lp.bottomMargin = 4f.px
                    itemBinding.subtitleCardRoot.layoutParams = lp
                }
                (itemBinding.subtitleCardRoot.getChildAt(0) as? ViewGroup)?.setPadding(
                    10f.px,
                    8f.px,
                    10f.px,
                    8f.px,
                )
                itemBinding.iconContainer.layoutParams = itemBinding.iconContainer.layoutParams.apply {
                    width = 36f.px
                    height = 36f.px
                }
                itemBinding.subtitleIcon.layoutParams = itemBinding.subtitleIcon.layoutParams.apply {
                    width = 20f.px
                    height = 20f.px
                }
                itemBinding.selectedCheckmark.layoutParams = itemBinding.selectedCheckmark.layoutParams.apply {
                    width = 20f.px
                    height = 20f.px
                }
                itemBinding.subtitleTitle.textSize = 13f
                itemBinding.subtitleDetails.textSize = 11f
                itemBinding.subtitleTitle.setTextColor(Color.WHITE)
                itemBinding.subtitleDetails.setTextColor(Color.parseColor("#B3FFFFFF"))
                itemBinding.selectedCheckmark.imageTintList = ColorStateList.valueOf(Color.WHITE)
            }
            val media = model.getMedia().value
            val mediaId = media?.id ?: 0
            val exoActivity = activity as? PlayerActivity
            val subManager = exoActivity?.subtitleManager
            val isOnlineActive = subManager?.activeSubtitleId != null &&
                subManager.activeSubtitleDisplayName?.contains("[Server]") != true &&
                subManager.activeSubtitleDisplayName?.startsWith("[Local]") != true
            val activeOnlineId = if (isOnlineActive) subManager?.activeSubtitleId else null

            val savedEpSub = media?.let { EpisodeSubtitleStore.getSavedSubtitle(it.id, episode.number) }
            val effectiveOnlineId = activeOnlineId ?: savedEpSub?.id
            val savedLang: String? = PrefManager.getNullableCustomVal(legacySubLangKey(mediaId, episode.number), null, String::class.java)

            // Reset visibility
            itemBinding.formatBadge.isVisible = false
            itemBinding.hiBadge.isVisible = false
            itemBinding.deleteButton.isVisible = false
            itemBinding.selectedCheckmark.isVisible = false
            itemBinding.subtitleCardRoot.setCardBackgroundColor(Color.TRANSPARENT)
            itemBinding.subtitleCardRoot.strokeColor = normalBorderColor

            when (item) {
                // --- 1. NONE / OFF OPTION ---
                is NoneSubtitleOption -> {
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_round_subtitles_off_24)
                    itemBinding.subtitleTitle.text = getString(R.string.subtitles_off)
                    itemBinding.subtitleDetails.text = getString(R.string.subtitles_off_desc)

                    // HOLD1 item 4: Off highlights only with no online
                    // presence and no legacy selection (previous
                    // selectedSubtitle semantics preserved).
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == KEY_OFF
                    } else {
                        resolveSubtitleSource(
                            activeOnlineId, savedEpSub != null, savedLang, episode.selectedSubtitle
                        ) == SubtitleSourceWin.OFF
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("off", "none", "Off", null, false)
                        episode.selectedSubtitle = null
                        model.setEpisode(episode, "Subtitle")
                        PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), "None")
                        // Cancel any pending server/online download, remove all external subtitle tracks,
                        // and explicitly set sid = no so refreshSubtitlePanels / track-list cannot re-enable subs.
                        (activity as? PlayerActivity)?.let { exo ->
                            exo.subtitleManager.noteSupersedingIntent()
                            exo.subtitleManager.clearOnlineSubtitle(
                                mediaId,
                                episode.number,
                                removeAllExternal = true,
                            )
                            exo.onSelectTrack(
                                null,
                                ani.dantotsu.media.anime.player.TrackType.SUBTITLE
                            )
                        } ?: exoActivity?.subtitleManager?.clearOnlineSubtitle(
                            mediaId,
                            episode.number,
                            removeAllExternal = true,
                        )
                        finishSelection(KEY_OFF, holder.bindingAdapterPosition)
                    }
                }

                 // --- 2. CURRENT SERVER SUBTITLES ---
                is ActiveOnlineSubtitle -> {
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_globe_24)
                    itemBinding.subtitleTitle.text = item.title
                    itemBinding.subtitleDetails.text = "${item.provider} • Active Online Subtitle"

                    val ext = item.format ?: "SRT"
                    itemBinding.formatBadge.text = ext
                    itemBinding.formatBadge.isVisible = true

                    val key = "online:${item.idOrUrl}"
                    val isSelected = pendingSelectedKey == null || pendingSelectedKey == key
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("active_online", item.idOrUrl, item.title, item.idOrUrl, true)
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                is Subtitle -> {
                    if (item.language.startsWith("[Local]")) {
                        // Local Subtitle from storage
                        val fileName = item.language.removePrefix("[Local]").trim()
                        itemBinding.subtitleIcon.setImageResource(R.drawable.ic_round_folder_24)
                        itemBinding.subtitleTitle.text = fileName
                        itemBinding.subtitleDetails.text = "Local Storage Subtitle"
                        
                        // Format Badge
                        val ext = fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
                        if (ext.isNotBlank()) {
                            itemBinding.formatBadge.text = ext
                            itemBinding.formatBadge.isVisible = true
                        }

                        val key = "local:${item.language}"
                        val isSelected = if (pendingSelectedKey != null) {
                            pendingSelectedKey == key
                        } else {
                            savedLang == item.language || (savedLang?.startsWith("[Local]") == true && savedLang.contains(fileName))
                        }
                        if (isSelected) {
                            itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                            itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                            itemBinding.selectedCheckmark.isVisible = true
                        }

                        // Delete button (only visible in Local tab)
                        itemBinding.deleteButton.isVisible = tabType == TabType.LOCAL
                        itemBinding.deleteButton.setOnClickListener {
                            val epId = "${mediaId}-${episode.number}"
                            model.removeLocalSubtitle(epId, item)
                            loadLocalTab(epId)
                            if (savedLang == item.language) {
                                PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), "None")
                                updateActiveSubtitleBadge()
                            }
                        }

                        itemBinding.subtitleCardRoot.setOnClickListener {
                            logSubTap("local", item.language, fileName, item.file.url, true)
                            PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), item.language)
                            if (item.file.url.isNotBlank()) {
                                (requireActivity() as? PlayerActivity)?.reApplyLocalSubtitle(item.file.url)
                            }
                            finishSelection(key, holder.bindingAdapterPosition)
                        }
                    } else {
                        // Regular Server Subtitle
                        val langName = mapLanguageCode(item.language)
                        itemBinding.subtitleIcon.setImageResource(R.drawable.ic_round_subtitles_24)
                        itemBinding.subtitleTitle.text = langName
                        itemBinding.subtitleDetails.text = "${getString(R.string.current_server_subs)} • ${item.language}"

                       // Format Tag
                        val formatTag = when (item.type) {
                            SubtitleType.ASS -> "ASS"
                            SubtitleType.VTT -> "VTT"
                            SubtitleType.SRT -> "SRT"
                            else -> null
                        }
                        if (formatTag != null) {
                            itemBinding.formatBadge.text = formatTag
                            itemBinding.formatBadge.isVisible = true
                        }

                        // Only one row is marked when several server subtitles share a
                        // language name: the saved index, else the first with that name.
                        val currentSubs = episode.extractors
                            ?.find { it.server.name == episode.selectedExtractor }?.subtitles.orEmpty()
                        val itemIndex = currentSubs.indexOf(item)
                        val key = "server:$itemIndex"
                        val selectedIndex = episode.selectedSubtitle?.takeIf { it in currentSubs.indices }
                            ?: currentSubs.indexOfFirst { it.language == savedLang }.takeIf { it != -1 }
                        val isSelected = if (pendingSelectedKey != null) {
                            pendingSelectedKey == key
                        } else {
                            activeOnlineId == null && savedEpSub == null &&
                                savedLang == item.language && selectedIndex == itemIndex
                        }
                        if (isSelected) {
                            itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                            itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                            itemBinding.selectedCheckmark.isVisible = true
                        }

                        itemBinding.subtitleCardRoot.setOnClickListener {
                            val currentExtractor = episode.extractors?.find { it.server.name == episode.selectedExtractor }
                            val subIndex = currentExtractor?.subtitles?.indexOf(item) ?: -1
                            logSubTap("server", subIndex.toString(), langName, item.file.url, true)
                            episode.selectedSubtitle = subIndex
                            model.setEpisode(episode, "Subtitle")
                            PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), item.language)
                            exoActivity?.subtitleManager?.clearOnlineSubtitle(mediaId, episode.number)
                            // 0.5.0-beta02: previously this only saved the pref (applied
                            // on next episode load). Kick a live download+attach so the
                            // chosen server subtitle appears immediately.
                            (requireActivity() as? PlayerActivity)?.subtitleManager
                                ?.setActiveServerSubtitle(item, explicitUserAction = true)
                            finishSelection("server:$subIndex", holder.bindingAdapterPosition)
                        }
                    }
                }

                // --- 3. OTHER SERVER SUBTITLES (Cross-server) ---
                is OtherServerSubtitle -> {
                    val langName = mapLanguageCode(item.subtitle.language)
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_round_subtitles_24)
                    itemBinding.subtitleTitle.text = langName
                    itemBinding.subtitleDetails.text = "${item.serverName} • ${item.subtitle.language}"

                    val uniqueKey = "${item.subtitle.language} [${item.serverName}]"
                    val key = "other:$uniqueKey"
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        activeOnlineId == null && savedEpSub == null && savedLang == uniqueKey
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("other_server", uniqueKey, langName, item.subtitle.file.url, true)
                        PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), uniqueKey)
                        exoActivity?.subtitleManager?.clearOnlineSubtitle(mediaId, episode.number)
                        exoActivity?.subtitleManager?.setActiveServerSubtitle(item.subtitle, explicitUserAction = true)
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                // --- 4. EMBEDDED STREAM TRACKS ---
                is EmbeddedSubtitleTrack -> {
                    val langName = item.language?.let { mapLanguageCode(it) } ?: (item.label ?: "Track #${item.track.id}")
                    val label = item.label ?: "Embedded Track"

                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_round_subtitles_24)
                    itemBinding.subtitleTitle.text = langName
                    itemBinding.subtitleDetails.text = "${getString(R.string.embedded_stream_subs)} • $label"

                    // Saved by id, language and title: mkv releases often carry two tracks
                    // with the same language (Signs & Songs, Full).
                    val uniqueKey = SubtitleLanguageMatch.embeddedKey(item.track.id, item.track.language, item.track.name)
                    val ref = SubtitleLanguageMatch.EmbeddedRef(item.track.id, item.track.language, item.track.name)
                    val key = "embedded:${item.track.id}"
                    // LANE-B: online-suppression guard added; live track
                    // selection display (item.track.selected) preserved —
                    // upstream base lacked it, local keeps it.
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        activeOnlineId == null && savedEpSub == null &&
                            (SubtitleLanguageMatch.isSavedEmbedded(savedLang, ref) || item.track.selected)
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("embedded", item.track.id.toString(), langName, item.track.externalFilename, item.track.external)
                        PrefManager.setCustomVal(legacySubLangKey(mediaId, episode.number), uniqueKey)
                        // Beta03: an explicit embedded choice supersedes any
                        // in-flight server download (CP3-B02-2/3).
                        (requireActivity() as? PlayerActivity)?.let { exo ->
                            exo.subtitleManager.noteSupersedingIntent()
                            exo.subtitleManager.clearOnlineSubtitle(mediaId, episode.number)
                            exo.onSelectTrack(
                                item.track,
                                ani.dantotsu.media.anime.player.TrackType.SUBTITLE
                            )
                        }
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                // --- 5. ONLINE SUBTITLE (WYZIE) ---
                is WyzieSub -> {
                    val langName = mapLanguageCode(item.language)
                    val displayTitle = item.displayLabel.ifBlank { langName }
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_globe_24)
                    itemBinding.subtitleTitle.text = displayTitle

                    val seInfo = currentSeasonEpisode?.let { "S${it.season}.E${it.episode}" } ?: ""
                    itemBinding.subtitleDetails.text = "Wyzie • ${if (seInfo.isNotEmpty()) "$seInfo • " else ""}$langName"

                    itemBinding.formatBadge.text = item.format.uppercase(Locale.ROOT)
                    itemBinding.formatBadge.isVisible = true

                    val key = "online:${item.url}"
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        effectiveOnlineId != null && effectiveOnlineId == item.url
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("wyzie", item.url, displayTitle, item.url, true)
                        val exoActivity = requireActivity() as? PlayerActivity
                        if (exoActivity != null) {
                            clearLegacyNoneForOnline(mediaId)
                            episode.selectedSubtitle = -1
                            exoActivity.applyWyzieSubtitle(item)
                        }
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                // --- 6. ONLINE SUBTITLE (SUBSOURCE) ---
                is SubSourceSub -> {
                    val langName = mapLanguageCode(item.lang)
                    val releaseTitle = item.releaseName.ifBlank { langName }
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_globe_24)
                    itemBinding.subtitleTitle.text = releaseTitle
                    itemBinding.subtitleDetails.text = "SubSource • $langName"
                    itemBinding.formatBadge.text = "SRT"
                    itemBinding.formatBadge.isVisible = true

                    val key = "online:${item.id}"
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        effectiveOnlineId != null && effectiveOnlineId == item.id
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("subsource", item.id, releaseTitle, item.id, true)
                        val exoActivity = requireActivity() as? PlayerActivity
                        if (exoActivity != null) {
                            clearLegacyNoneForOnline(mediaId)
                            episode.selectedSubtitle = -1
                            exoActivity.applySubSourceSubtitle(item)
                        }
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                // --- 7. ONLINE SUBTITLE (OPEN SUBTITLES REST) ---
                is OpenSubRestItem -> {
                    val langName = mapLanguageCode(item.language)
                    val displayTitle = item.fileName.ifBlank { langName }
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_globe_24)
                    itemBinding.subtitleTitle.text = displayTitle
                    itemBinding.subtitleDetails.text = "OpenSubtitles • $langName"

                    val ext = item.fileName.substringAfterLast('.', "").uppercase(Locale.ROOT)
                    if (ext.isNotBlank()) {
                        itemBinding.formatBadge.text = ext
                        itemBinding.formatBadge.isVisible = true
                    }

                    val key = "online:${item.fileId}"
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        effectiveOnlineId != null && effectiveOnlineId == item.fileId.toString()
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("opensub_rest", item.fileId.toString(), displayTitle, item.fileName, true)
                        val exoActivity = requireActivity() as? PlayerActivity
                        if (exoActivity != null) {
                            clearLegacyNoneForOnline(mediaId)
                            episode.selectedSubtitle = -1
                            exoActivity.applyOpenSubRestSubtitle(item)
                        }
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }

                // --- 8. ONLINE SUBTITLE (STREMIO / OPEN SUBTITLES) ---
                is StremioSub -> {
                    val langName = mapLanguageCode(item.lang)
                    itemBinding.subtitleIcon.setImageResource(R.drawable.ic_globe_24)
                    itemBinding.subtitleTitle.text = langName

                    val seInfo = currentSeasonEpisode?.let { "S${it.season}.E${it.episode}" } ?: ""
                    itemBinding.subtitleDetails.text = "OpenSubtitles • ${if (seInfo.isNotEmpty()) "$seInfo • " else ""}${item.lang}"

                    val key = "online:${item.id.ifBlank { item.url }}"
                    val isSelected = if (pendingSelectedKey != null) {
                        pendingSelectedKey == key
                    } else {
                        effectiveOnlineId != null && effectiveOnlineId == item.id
                    }
                    if (isSelected) {
                        itemBinding.subtitleCardRoot.setCardBackgroundColor(highlightColor)
                        itemBinding.subtitleCardRoot.strokeColor = borderSelectedColor
                        itemBinding.selectedCheckmark.isVisible = true
                    }

                    itemBinding.subtitleCardRoot.setOnClickListener {
                        logSubTap("stremio", item.id, langName, item.url, true)
                        val exoActivity = requireActivity() as? PlayerActivity
                        if (exoActivity != null) {
                            clearLegacyNoneForOnline(mediaId)
                            episode.selectedSubtitle = -1
                            exoActivity.applyOnlineSubtitle(item, langName, "OpenSubtitles")
                        }
                        finishSelection(key, holder.bindingAdapterPosition)
                    }
                }
            }
            val boundPos = holder.bindingAdapterPosition
            if (boundPos != RecyclerView.NO_POSITION) {
                if (itemBinding.selectedCheckmark.isVisible) {
                    selectedPositions.add(boundPos)
                } else {
                    selectedPositions.remove(boundPos)
                }
            }
        }

        override fun getItemCount(): Int = items.size
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, restoredTab ?: currentTab)
    }

    private companion object {
        const val STATE_TAB = "tab"
        const val KEY_OFF = "off"
    }

    override fun onDestroyView() {
        searchJob?.cancel()
        if (headerTabButtons.isNotEmpty()) {
            (activity as? PlayerActivity)?.sidePanel?.setHeaderTabs(null)
            headerTabButtons = emptyList()
        }
        _binding = null
        super.onDestroyView()
    }
}
