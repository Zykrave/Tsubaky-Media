package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.activity.ComponentDialog
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.ActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withCreated
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.torrent.TorrentBufferingDialogFragment
import ani.dantotsu.torrent.TorrentServerManager
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.copyToClipboard
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.databinding.BottomSheetSelectorBinding
import ani.dantotsu.databinding.ItemSourceReleaseBinding
import ani.dantotsu.databinding.ItemSourceStreamBinding
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.video.Helper
import ani.dantotsu.download.video.findBestVideoForDownload
import ani.dantotsu.getThemeColor
import ani.dantotsu.hideSystemBars
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.SubtitleDownloader
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.Download.download
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoExtractor
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.parsers.hasExplicitServer
import ani.dantotsu.parsers.preferredPlayableFallback
import ani.dantotsu.media.anime.selector.SourceMetaIcon
import ani.dantotsu.media.anime.selector.SourcePillKind
import ani.dantotsu.media.anime.selector.SourceRowPill
import ani.dantotsu.media.anime.selector.StreamCardQualities
import ani.dantotsu.media.anime.selector.SourceRowSummarizer
import ani.dantotsu.media.anime.selector.ShowTitles
import ani.dantotsu.media.anime.selector.SourceRowViewModel
import ani.dantotsu.media.anime.selector.AudioKind
import ani.dantotsu.media.anime.selector.AudioKindDetector
import ani.dantotsu.media.anime.selector.AudioKindFilter
import ani.dantotsu.media.anime.selector.BestReason
import ani.dantotsu.media.anime.selector.CompactDetails
import ani.dantotsu.media.anime.selector.EditotsuInternalData
import ani.dantotsu.media.anime.selector.PickerEntry
import ani.dantotsu.media.anime.selector.PickerList
import ani.dantotsu.media.anime.selector.PickerListBuilder
import ani.dantotsu.media.anime.selector.PickerRow
import ani.dantotsu.media.anime.selector.PickerRowsBuilder
import ani.dantotsu.media.anime.selector.CodecLabel
import ani.dantotsu.media.anime.selector.FilterDimension
import ani.dantotsu.media.anime.selector.FilterState
import ani.dantotsu.media.anime.selector.FilteredEntries
import ani.dantotsu.media.anime.selector.PickerFilter
import ani.dantotsu.media.anime.selector.PickerFilterStore
import ani.dantotsu.media.anime.selector.PickerSort
import ani.dantotsu.media.anime.selector.RowFacets
import ani.dantotsu.parsers.DynamicAnimeParser
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import ani.dantotsu.media.anime.selector.QualityVariant
import ani.dantotsu.media.anime.selector.ResolutionLabel
import ani.dantotsu.media.anime.selector.RowRef
import ani.dantotsu.media.anime.selector.SeederHealth
import ani.dantotsu.media.anime.selector.SourceRowClassifier
import ani.dantotsu.media.anime.selector.TransportLabel
import ani.dantotsu.media.anime.selector.FamilyAttemptSuppression
import ani.dantotsu.media.anime.selector.FamilyPayload
import ani.dantotsu.media.anime.selector.RecoveryCoordinator
import ani.dantotsu.media.anime.selector.RecoveryResult
import ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
import ani.dantotsu.media.anime.selector.ReleaseEpisode
import ani.dantotsu.media.anime.selector.SelectedFamilyStore
import ani.dantotsu.media.anime.selector.SelectedKeyStore
import ani.dantotsu.media.anime.selector.StableCandidateBuilder
import ani.dantotsu.media.anime.selector.EpisodeStreamCarryOver
import ani.dantotsu.media.anime.selector.PickerRebuildPolicy
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.settings.SettingsGroupActivity
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.tryWith
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import tachiyomi.core.util.lang.launchIO
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.text.DecimalFormat


class SelectorDialogFragment : BottomSheetDialogFragment() {
    /** Loads this episode's sources again (set when the list is built; used after source settings change). */
    private var reloadSources: (() -> Unit)? = null
    private var _binding: BottomSheetSelectorBinding? = null
    private val binding get() = _binding!!
    val model: MediaDetailsViewModel by activityViewModels()
    private var scope: CoroutineScope = lifecycleScope
    private var media: Media? = null
    private var episode: Episode? = null

    private enum class SheetPage { AUTO, LIST, FILTER, SOURCE_FILTERS }

    /** Active page inside this single bottom sheet (no stacked dialogs). */
    private var currentPage: SheetPage = SheetPage.LIST
    private var backCallback: OnBackPressedCallback? = null
    private var activeAdapter: ExtractorAdapter? = null

    /** Coalesces list rebuilds while extractors arrive (one per callback before). */
    private val rebuildHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var prevEpisode: String? = null
    private var makeDefault = false
    private var selected: String? = null
    /**
     * Attempt-local family auto-resolution suppression. After the
     * family resolution fires once for an episode and falls through
     * to the manual picker, subsequent `failToList` calls in the
     * same attempt will NOT re-attempt the family resolution. The
     * persisted family preference itself is left intact.
     */
    private val familyAttemptedForEpisode = FamilyAttemptSuppression()
    private var launch: Boolean? = null
    private var isDownloadMenu: Boolean? = null
    private var episodes: ArrayList<String>? = null
    private var forcePicker = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            selected = it.getString("server")
            launch = it.getBoolean("launch", true)
            prevEpisode = it.getString("prev")
            isDownloadMenu = it.getBoolean("isDownload")
            episodes = it.getStringArrayList("episodes")
            forcePicker = it.getBoolean("picker", false)
        }
    }

    private fun isInSidePanel(): Boolean =
        id == R.id.sidePanelContent || (view?.parent as? View)?.id == R.id.sidePanelContent

    /**
     * Gives the embedded landscape side panel a bounded MATCH_PARENT height with a
     * weighted RecyclerView so the remember switch never clips into the first card,
     * and tightens header/filter/switch spacing. Standalone bottom sheet stays untouched.
     */
    private fun applyCompactSidePanelLayout() {
        val d = resources.displayMetrics.density
        fun px(dp: Int) = (dp * d).toInt()

        binding.selectorContainer.layoutParams = binding.selectorContainer.layoutParams?.apply {
            height = ViewGroup.LayoutParams.MATCH_PARENT
        }
        binding.selectorPages.layoutParams = (binding.selectorPages.layoutParams as? android.widget.LinearLayout.LayoutParams)?.apply {
            height = 0
            weight = 1f
        }
        binding.selectorListContainer.layoutParams = binding.selectorListContainer.layoutParams?.apply {
            height = ViewGroup.LayoutParams.MATCH_PARENT
        }
        binding.selectorRecyclerView.apply {
            layoutParams = (layoutParams as? android.widget.LinearLayout.LayoutParams)?.apply {
                height = 0
                weight = 1f
            }
            clipToPadding = false
            setPadding(0, px(2), 0, px(6))
        }
        // Tighten header row ("Episode N" / "Source · N servers").
        (binding.selectorHeaderTitle.parent as? View)?.setPadding(px(12), px(4), px(12), px(2))
        binding.selectorHeaderTitle.textSize = 15f
        binding.selectorHeaderMeta.textSize = 11.5f
        // Tighten filter chip strip container.
        (binding.selectorFilters.parent as? View)?.apply {
            setPadding(px(10), 0, px(10), 0)
            (this as? ViewGroup)?.clipChildren = true
        }
        // Tighten notice and "Remember and auto-play next time" switch so it never overlaps row 0.
        binding.selectorNotice.apply {
            textSize = 11.5f
            setPadding(px(12), px(2), px(12), px(2))
        }
        binding.selectorMakeDefault.apply {
            textSize = 12.5f
            minHeight = px(36)
            setPadding(0, px(2), 0, px(2))
            layoutParams = (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                marginStart = px(12)
                marginEnd = px(8)
                topMargin = 0
                bottomMargin = px(2)
            }
        }
    }

    private fun bindStreamCompactIfNeeded(b: ItemSourceStreamBinding) {
        if (!isInSidePanel()) return
        val d = b.root.resources.displayMetrics.density
        fun px(dp: Int) = (dp * d).toInt()
        b.root.setPadding(px(6), px(2), px(6), px(2))
        b.sourceCard.radius = 14f * d
        b.sourceCard.getChildAt(0)?.setPadding(px(12), px(6), px(4), px(8))
        b.streamName.textSize = 15f
        b.streamAudio.textSize = 10f
        b.streamAudio.setPadding(px(7), px(2), px(7), px(2))
        b.streamSub.layoutParams = b.streamSub.layoutParams?.apply { width = px(34); height = px(34) }
        b.streamExpand.layoutParams = b.streamExpand.layoutParams?.apply { width = px(36); height = px(36) }
        b.streamWhy.textSize = 11.5f
        (b.streamWhy.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin = px(2)
        (b.streamAlternatesRow.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin = px(2)
        b.streamAlternatesLabel.apply {
            textSize = 11.5f
            layoutParams = (layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                height = px(28)
                marginEnd = px(6)
            }
        }
    }

    private fun bindReleaseCompactIfNeeded(b: ItemSourceReleaseBinding) {
        if (!isInSidePanel()) return
        val d = b.root.resources.displayMetrics.density
        fun px(dp: Int) = (dp * d).toInt()
        b.root.setPadding(px(6), px(2), px(6), px(2))
        b.sourceCard.radius = 14f * d
        b.sourceCard.getChildAt(0)?.setPadding(px(12), px(6), px(4), px(4))
        b.sourceHeader.textSize = 15f
        b.sourceSeeders.textSize = 12f
        b.sourceTitle.textSize = 12f
    }

    override fun dismiss() {
        val player = activity as? PlayerActivity
        if (isInSidePanel() && player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismiss()
        }
    }

    override fun dismissAllowingStateLoss() {
        val player = activity as? PlayerActivity
        if (isInSidePanel() && player != null && player.isSidePanelOpen) {
            player.closeSidePanel()
        } else {
            super.dismissAllowingStateLoss()
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetSelectorBinding.inflate(inflater, container, false)
        val window = dialog?.window
        window?.statusBarColor = Color.TRANSPARENT
        window?.navigationBarColor =
            requireContext().getThemeColor(com.google.android.material.R.attr.colorSurface)
        return binding.root
    }

    interface EpisodeDownloadListener {
        fun onFinishingUserSelection(selectedServerName: String,
                                     selectedSubtitles: MutableList<String>,
                                     selectedAudioTracks: MutableList<String>)
    }
    class EpisodeDownloadHandler(private val _onFinishingUserSelection: (String, MutableList<String>, MutableList<String>) -> Unit)
        : EpisodeDownloadListener{
        override fun onFinishingUserSelection(selectedServerName: String,
                                              selectedSubtitles: MutableList<String>,
                                              selectedAudioTracks: MutableList<String>) {
            _onFinishingUserSelection(selectedServerName, selectedSubtitles, selectedAudioTracks)
        }
    }

    /**
     * The sheet runs under the gesture bar. The list reaches the screen edge (no bottom margin,
     * which left an empty band) and its last card gets the inset as extra space, so it can
     * scroll clear of the bar while the fading edge stays at the screen edge. The empty state
     * and the auto-select view keep their buttons above the bar.
     */
    private fun applyNavBarInset() {
        val inset = if (isInSidePanel()) 0 else navBarHeight
        val gap = (if (isInSidePanel()) 4 else 8) * resources.displayMetrics.density
        binding.selectorRecyclerView.addItemDecoration(object : RecyclerView.ItemDecoration() {
            override fun getItemOffsets(outRect: android.graphics.Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
                val pos = parent.getChildAdapterPosition(view)
                val last = (parent.adapter?.itemCount ?: 0) - 1
                outRect.bottom = if (pos != RecyclerView.NO_POSITION && pos == last) inset + gap.toInt() else 0
            }
        })
        if (!isInSidePanel()) {
            for (v in listOf(binding.selectorEmpty, binding.selectorAutoListContainer, binding.selectorFilterContent)) {
                v.updatePadding(bottom = v.paddingBottom + inset)
            }
        }
    }

    private fun setupInSheetNavigation() {
        binding.selectorFilterBack.tooltipText = binding.selectorFilterBack.contentDescription
        binding.selectorSourceFiltersButton.tooltipText = binding.selectorSourceFiltersButton.contentDescription
        binding.selectorSourceFiltersBack.tooltipText = binding.selectorSourceFiltersBack.contentDescription
        binding.selectorFilterBack.setOnClickListener { navigateBack() }
        binding.selectorSourceFiltersBack.setOnClickListener { navigateBack() }
        val callback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                navigateBack()
            }
        }
        backCallback = callback
        (dialog as? ComponentDialog)?.onBackPressedDispatcher
            ?.addCallback(viewLifecycleOwner, callback)
    }

    private fun pageView(page: SheetPage): View = when (page) {
        SheetPage.AUTO -> binding.selectorAutoListContainer
        SheetPage.LIST -> binding.selectorListContainer
        SheetPage.FILTER -> binding.selectorFilterContainer
        SheetPage.SOURCE_FILTERS -> binding.selectorSourceFiltersContainer
    }

    /** Smoothly resizes the sheet container when page height or filter groups change. */
    private fun animateSheetHeight() {
        if (_binding == null) return
        val sheetRoot = binding.root.parent as? ViewGroup ?: return
        val coordinator = sheetRoot.parent as? ViewGroup ?: return
        if (!sheetRoot.isLaidOut) return
        TransitionManager.endTransitions(coordinator)
        val bounds = ChangeBounds().apply {
            duration = SHEET_MOTION_MS
            interpolator = sheetInterpolator
            addTarget(sheetRoot)
            addTarget(binding.selectorContainer)
            addTarget(binding.selectorPages)
        }
        TransitionManager.beginDelayedTransition(coordinator, bounds)
    }

    private fun showPage(target: SheetPage, forward: Boolean, animate: Boolean = true) {
        if (_binding == null) return
        val from = currentPage
        currentPage = target
        backCallback?.isEnabled = target == SheetPage.FILTER || target == SheetPage.SOURCE_FILTERS
        if (from == target) {
            for (p in SheetPage.values()) pageView(p).isVisible = p == target
            return
        }
        val fromView = pageView(from)
        val toView = pageView(target)
        val sheetRoot = binding.root.parent as? ViewGroup
        val canAnimate = animate && sheetRoot != null && sheetRoot.isLaidOut && sheetRoot.parent is ViewGroup
        if (canAnimate) animateSheetHeight()
        fromView.animate().cancel()
        fromView.alpha = 1f
        fromView.translationX = 0f
        for (p in SheetPage.values()) {
            pageView(p).visibility = if (p == target) View.VISIBLE else View.GONE
        }
        toView.animate().cancel()
        if (canAnimate) {
            val shift = (if (forward) 1f else -1f) * 28f * resources.displayMetrics.density
            toView.alpha = 0f
            toView.translationX = shift
            toView.animate()
                .alpha(1f)
                .translationX(0f)
                .setDuration(SHEET_MOTION_MS)
                .setInterpolator(sheetInterpolator)
                .start()
        } else {
            toView.alpha = 1f
            toView.translationX = 0f
        }
    }

    private fun navigateBack() {
        if (_binding == null) return
        when (currentPage) {
            SheetPage.SOURCE_FILTERS -> closeSourceFilters()
            SheetPage.FILTER -> showPage(SheetPage.LIST, forward = false)
            else -> {
                backCallback?.isEnabled = false
                (dialog as? ComponentDialog)?.onBackPressedDispatcher?.onBackPressed()
            }
        }
    }

    private fun closeSourceFilters() {
        if (_binding == null) return
        activeAdapter?.onSourcePrefsClosed()
        showPage(SheetPage.FILTER, forward = false)
        childFragmentManager.findFragmentByTag(TAG_SOURCE_FILTERS)?.let { frag ->
            if (!childFragmentManager.isStateSaved) {
                childFragmentManager.beginTransaction().remove(frag).commitAllowingStateLoss()
            }
        }
    }

    /** Lets PreferenceFragmentCompat size to its content inside the wrap_content bottom sheet. */
    private fun adaptSourceFiltersForSheet(fragment: androidx.preference.PreferenceFragmentCompat) {
        fragment.view?.layoutParams = android.widget.FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        )
        fragment.listView?.let { rv ->
            (rv.parent as? ViewGroup)?.layoutParams = android.widget.LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            rv.layoutParams = android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            rv.isNestedScrollingEnabled = true
            val inset = navBarHeight
            rv.addItemDecoration(object : RecyclerView.ItemDecoration() {
                override fun getItemOffsets(
                    outRect: android.graphics.Rect,
                    view: View,
                    parent: RecyclerView,
                    state: RecyclerView.State,
                ) {
                    val pos = parent.getChildAdapterPosition(view)
                    val last = (parent.adapter?.itemCount ?: 0) - 1
                    outRect.bottom = if (pos != RecyclerView.NO_POSITION && pos == last) inset else 0
                }
            })
        }
    }

    @SuppressLint("SetTextI18n")
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        if (isInSidePanel()) {
            binding.root.background = null
            binding.root.backgroundTintList = null
            binding.selectorContainer.background = null
            binding.selectorContainer.backgroundTintList = null
            binding.selectorHandle.isVisible = false
            applyCompactSidePanelLayout()
        }
        applyNavBarInset()
        setupInSheetNavigation()
        var loaded = false
        model.getMedia().observe(viewLifecycleOwner) { m ->
            media = m
            if (media != null && !loaded) {
                loaded = true

                // Initialize the REAL remembered-choice preference
                // BEFORE any remembered auto-selection logic can
                // read it. The remembered selected-server auto path
                // below runs before initializeVideoServerSelector()
                // (which also refreshes/binds this same preference
                // for the manual picker UI), so without this the
                // auto path would always see the field default
                // `false` even when the setting is actually ON.
                makeDefault = PrefManager.getVal(PrefName.MakeDefault)

                fun fail(resId: Int){
                    val ctx = context ?: currContext() ?: return
                    ContextCompat.getMainExecutor(ctx).execute {
                        snackString(ctx.getString(resId))
                        if (isAdded) {
                            tryWith {
                                dismissAllowingStateLoss()
                            }
                        }
                    }
                }
                fun initializeVideoServerSelector(ep: Episode, onEpisodeDownloadHandler: EpisodeDownloadHandler? = null) {
                    showPage(SheetPage.LIST, forward = false, animate = false)
                    binding.selectorRecyclerView.adapter = null
                    binding.selectorProgressBar.visibility = View.VISIBLE
                    binding.selectorEmpty.visibility = View.GONE
                    binding.selectorRecyclerView.visibility = View.VISIBLE
                    binding.selectorHeaderTitle.text = getString(R.string.picker_episode_title, ep.number)
                    val sourceName = model.watchSources?.get(media?.selected?.sourceIndex ?: 0)?.name.orEmpty()
                    binding.selectorHeaderMeta.text = getString(R.string.picker_meta_loading, sourceName)
                    makeDefault = PrefManager.getVal(PrefName.MakeDefault)
                    binding.selectorMakeDefault.isChecked = makeDefault
                    binding.selectorMakeDefault.setOnClickListener {
                        makeDefault = binding.selectorMakeDefault.isChecked
                        PrefManager.setVal(PrefName.MakeDefault, makeDefault)
                        (binding.selectorRecyclerView.adapter as? ExtractorAdapter)?.rebuild()
                    }
                    // Source Picker v3 Final: nothing found stays in the sheet
                    // with Retry / Change source instead of snackbar + dismiss.
                    fun showEmpty() {
                        binding.selectorProgressBar.visibility = View.GONE
                        binding.selectorRecyclerView.visibility = View.GONE
                        binding.selectorFilters.visibility = View.GONE
                        binding.selectorNotice.visibility = View.GONE
                        binding.selectorEmpty.visibility = View.VISIBLE
                        binding.selectorHeaderMeta.text = getString(R.string.picker_meta_servers, sourceName, 0)
                        binding.selectorEmptyTitle.text = getString(R.string.picker_empty_title, ep.number)
                        binding.selectorEmptyMessage.text = getString(R.string.picker_empty_message, sourceName)
                        binding.selectorEmptyRetry.setOnClickListener {
                            ep.allStreams = false
                            initializeVideoServerSelector(ep, onEpisodeDownloadHandler)
                        }
                        binding.selectorEmptyChangeSource.setOnClickListener {
                            tryWith { dismissAllowingStateLoss() }
                        }
                    }
                    binding.selectorRecyclerView.layoutManager =
                        LinearLayoutManager(
                            requireActivity(),
                            LinearLayoutManager.VERTICAL,
                            false
                        )
                    val adapter = ExtractorAdapter(onEpisodeDownloadHandler)
                    activeAdapter = adapter
                    binding.selectorRecyclerView.adapter = adapter
                    reloadSources = {
                        ep.allStreams = false
                        initializeVideoServerSelector(ep, onEpisodeDownloadHandler)
                    }
                    if (!ep.allStreams) {
                        ep.extractorCallback = { extractor ->
                            scope.launch(Dispatchers.Main) {
                                if (_binding == null || !isAdded) return@launch
                                adapter.add(extractor)
                                binding.selectorProgressBar.visibility = View.GONE
                            }
                        }
                        scope.launch(Dispatchers.IO) {
                            model.loadEpisodeVideos(ep, media!!.selected!!.sourceIndex)
                            withContext(Dispatchers.Main) {
                                if (_binding == null || !isAdded) return@withContext
                                binding.selectorProgressBar.visibility = View.GONE
                                if (adapter.links.isEmpty()) {
                                    showEmpty()
                                    return@withContext
                                }
                                if (model.watchSources!!.isDownloadedSource(media?.selected!!.sourceIndex)) {
                                    adapter.performClick(0)
                                }
                            }
                        }
                    } else {
                        val epKey = media?.anime?.episodes?.getEpisodeKey(ep.number) ?: media?.anime?.selectedEpisode
                        if (epKey != null) {
                            media!!.anime?.episodes?.set(epKey, ep)
                        }
                        adapter.addAll(ep.extractors)
                        if (ep.extractors.isNullOrEmpty()) {
                            showEmpty()
                            return
                        }
                        if (model.watchSources!!.isDownloadedSource(media?.selected!!.sourceIndex)) {
                            adapter.performClick(0)
                        }
                        binding.selectorProgressBar.visibility = View.GONE
                    }
                }
                suspend fun loadEpisodeSingleServer(episodeName: String, selectedServerName: String): Boolean{
                    val ep = media?.anime?.episodes?.getEpisode(episodeName) ?: media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode)
                    if (ep == null) return false
                    episode = ep

                    var success = false
                    scope.launch(Dispatchers.IO) {
                        success = model.loadEpisodeSingleVideo(
                            ep,
                            media!!.selected!!,
                            selectedServerName = selectedServerName
                        )
                    }.join()
                    Log.d("AnimeDownloader", "Loading Episode Server State: $success")
                    return success
                }
                fun startEpisodeDownload(episodeName: String, selectedServerName: String,
                                         selectedSubtitles: MutableList<String>,
                                         selectedAudioTracks: MutableList<String>){
                    fun downloadUsingSingleServer(extractor: VideoExtractor, currentEp: Episode): Boolean {
                        currentEp.selectedExtractor = extractor.server.name
                        // MAX MERGE M3 (upstream e954d9f1): preferred-resolution
                        // pick for downloads; falls back to clamped manual index.
                        val sourceName = model.watchSources?.get(media?.selected?.sourceIndex ?: 0)?.name
                        val preferredResolutions = PrefManager.getPreferredDownloadResolutions(sourceName)
                        val autoPriority = PrefManager.getVal<Boolean>(PrefName.AutoSelectResolutionPriority)
                        val bestVideo = if (autoPriority && extractor.videos.isNotEmpty()) {
                            findBestVideoForDownload(extractor.videos, preferredResolutions)
                        } else null
                        val chosenVideoIndex = if (bestVideo != null) {
                            extractor.videos.indexOf(bestVideo).takeIf { it >= 0 } ?: 0
                        } else {
                            if (currentEp.selectedVideo >= extractor.videos.size) 0 else currentEp.selectedVideo
                        }
                        currentEp.selectedVideo = chosenVideoIndex
                        if (currentEp.selectedVideo >= extractor.videos.size) {
                            currentEp.selectedVideo = 0
                        }
                        val epKey = media?.anime?.episodes?.getEpisodeKey(currentEp.number) ?: currentEp.number
                        media?.anime?.episodes?.get(epKey)?.let { mapEp ->
                            mapEp.selectedExtractor = extractor.server.name
                            mapEp.selectedVideo = currentEp.selectedVideo
                        }
                        if ((PrefManager.getVal(PrefName.DownloadManager) as Int) != 0) {
                            val act = activity ?: currActivity()
                            if (act != null) {
                                download(
                                    act,
                                    currentEp,
                                    media!!.userPreferredName
                                )
                            }
                        }
                        else {
                            val downloadAddonManager: DownloadAddonManager = Injekt.get()
                            if (!downloadAddonManager.isAvailable()) {
                                val dialogCtx = context ?: currContext()
                                if (dialogCtx != null) {
                                    ContextCompat.getMainExecutor(dialogCtx).execute {
                                        dialogCtx.customAlertDialog().apply {
                                            setTitle(R.string.download_addon_not_installed)
                                            setMessage(R.string.would_you_like_to_install)
                                            setPosButton(R.string.yes) {
                                                dialogCtx.startActivity(
                                                    SettingsGroupActivity.sources(dialogCtx)
                                                )
                                            }
                                            setNegButton(R.string.no) { }
                                            show()
                                        }
                                    }
                                }
                                return false
                            }
                            val subtitles = extractor.subtitles
                            val subtitlesToDownload: MutableList<Pair<String, String>> = mutableListOf()
                            subtitles.forEach {
                                if (it.language in selectedSubtitles) {
                                    subtitlesToDownload.add(Pair(it.file.url, it.language))
                                }
                            }

                            val audioTracks = extractor.audioTracks
                            val audioTracksToDownload: MutableList<Pair<String, String>> = mutableListOf()
                            audioTracks.forEach {
                                if (it.lang in selectedAudioTracks) {
                                    audioTracksToDownload.add(Pair(it.url, it.lang))
                                }
                            }

                            val selectedVideo =
                                if (extractor.videos.isNotEmpty()) {
                                    if (currentEp.selectedVideo in extractor.videos.indices) extractor.videos[currentEp.selectedVideo] else extractor.videos[0]
                                } else null
                            val activity = activity ?: currActivity()
                            val torrentUrl = selectedVideo?.file?.url?.takeIf {
                                ani.dantotsu.torrent.TorrentLinks.isTorrentSource(it)
                            }
                            val torrentManager = Injekt.get<TorrentServerManager>()
                            if (torrentUrl != null && !torrentManager.isAvailable()) {
                                toast(R.string.torrent_addon_not_available)
                                return false
                            }
                            // Adding the torrent and pre-buffering take seconds: off the main
                            // thread (this used to be runBlocking), and the download gets a copy
                            // pointing at the relay instead of rewriting the picker's Video.
                            CoroutineScope(Dispatchers.Main).launch {
                                val downloadVideo = if (torrentUrl != null && selectedVideo != null) {
                                    val link = try {
                                        withContext(Dispatchers.IO) {
                                            // The previously active torrent stays: it may be playing (PiP) or
                                            // downloading, and removing it stalled that stream. Unused
                                            // torrents are removed by the idle cleanup.
                                            val index = ani.dantotsu.torrent.TorrentLinks.fileIndex(torrentUrl)
                                            Logger.log("Sending: $torrentUrl, ${selectedVideo.quality}, $index")
                                            val currentTorrent = torrentManager.addTorrent(
                                                torrentUrl,
                                                selectedVideo.quality.toString(),
                                                "",
                                                "",
                                                false
                                            )
                                            torrentManager.activeTorrentHash = currentTorrent.hash

                                            // Pre-buffer the first piece and release temporary check lease
                                            val prebufferResult = torrentManager.prebufferWithResult(currentTorrent.hash!!, index)
                                            prebufferResult.lease?.close()

                                            torrentManager.getLink(currentTorrent, index)
                                        }
                                    } catch (e: CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        Injekt.get<CrashlyticsInterface>().logException(e)
                                        Logger.log(e)
                                        toast("Error starting video: ${e.message}")
                                        null
                                    } ?: return@launch
                                    Logger.log("Received: $link")
                                    selectedVideo.copy(file = selectedVideo.file.copy(url = link))
                                } else selectedVideo
                                val act = activity ?: currActivity()
                                if (downloadVideo != null && act != null) {
                                    Helper.startAnimeDownloadService(
                                        act,
                                        media!!.mainName(),
                                        currentEp.number,
                                        downloadVideo,
                                        subtitlesToDownload,
                                        audioTracksToDownload,
                                        media,
                                        currentEp.thumb?.url ?: media!!.banner
                                        ?: media!!.cover
                                    )
                                    val intent =
                                        Intent(AnimeWatchFragment.ACTION_DOWNLOAD_STARTED).apply {
                                            putExtra(
                                                AnimeWatchFragment.EXTRA_EPISODE_NUMBER,
                                                currentEp.number,
                                            )
                                            putExtra("mediaId", media?.id)
                                        }
                                    act.sendBroadcast(intent)
                                } else if (downloadVideo == null) {
                                    snackString(R.string.no_video_selected)
                                }
                            }
                        }
                        return true
                    }

                    val ep = media?.anime?.episodes?.getEpisode(episodeName) ?: media?.anime?.episodes?.get(episodeName)
                    if (ep == null) {
                        fail(R.string.auto_select_server_error)
                        return
                    }
                    val epKey = media?.anime?.episodes?.getEpisodeKey(episodeName) ?: episodeName
                    media?.anime?.selectedEpisode = epKey
                    episode = ep

                    Log.d("AnimeDownloader", "Downloading Episode: ${ep.number}, server: $selectedServerName")

                    val selectedExtractor = ep.extractors?.find { it.server.name == selectedServerName }
                    if (selectedExtractor == null)
                        fail(R.string.auto_select_server_error)
                    else {
                        media!!.anime?.episodes?.set(epKey, ep)
                        if(!downloadUsingSingleServer(selectedExtractor, ep))
                            fail(R.string.auto_select_server_error)
                    }
                }

                Log.d("AnimeDownloader", "Selected Server for watching: $selected")
                if(episodes.isNullOrEmpty()){
                    fail(R.string.empty_episodes_list)
                }
                if (isDownloadMenu == false) {
                    val rawKey = episodes?.get(0)
                    val ep = media?.anime?.episodes?.getEpisode(rawKey)
                    val actualKey = media?.anime?.episodes?.getEpisodeKey(rawKey) ?: rawKey
                    media?.anime?.selectedEpisode = actualKey
                    episode = ep
                    if (ep != null) {
                        val entryKey = SelectedKeyStore.load(media!!.id)
                        val entryFamily = SelectedFamilyStore.load(media!!.id)
                        val decision = RememberedSelectionPolicy.autoplayEntry(
                            forcePicker = forcePicker,
                            isLocal = media?.format == "LOCAL",
                            makeDefault = makeDefault,
                            selectedName = selected,
                            hasStoredKey = entryKey != null,
                            hasStoredFamily = entryFamily != null,
                            downloadedSource = model.watchSources!!.isDownloadedSource(media!!.selected!!.sourceIndex),
                        )
                        autoplayLog(
                            "ep=$actualKey entry=${decision.entry} name=${selected?.lineSequence()?.firstOrNull()?.take(80)} " +
                                "key=${entryKey != null} family=${entryFamily?.groupKey} remember=$makeDefault reason=${decision.reason}",
                        )
                        if (decision.entry != RememberedSelectionPolicy.AutoplayEntry.PICKER) {
                            showPage(SheetPage.AUTO, forward = false, animate = false)
                            // last episode's release title reads as the wrong episode; show the group then
                            binding.selectorAutoText.text = selected?.takeIf { ReleaseEpisode.fits(it, ep.number) }
                                ?.lineSequence()?.firstOrNull { it.isNotBlank() }
                                ?: entryFamily?.groupKey?.let { getString(R.string.picker_auto_group, it) } ?: ""
                            // Same rule as the player: a saved position resumes unless the
                            // episode was finished (92%), which starts again at 0:00.
                            val resumeKey = actualKey ?: ep.number
                            val savedMs = PrefManager.getCustomVal(resumePositionKey(media!!.id, resumeKey), 0L)
                            val maxMs = PrefManager.getCustomVal("${media!!.id}_${resumeKey}_max", Long.MAX_VALUE)
                                .takeIf { it != Long.MAX_VALUE }
                            val resumeMs = ani.dantotsu.media.anime.player.ResumeStart.startPosition(savedMs, maxMs)
                            binding.selectorTitle.text = if (resumeMs > 0L) {
                                getString(R.string.picker_auto_resuming, ep.number, formatResumeTime(resumeMs))
                            } else {
                                getString(R.string.picker_auto_starting, ep.number)
                            }
                            binding.selectorCancel.setOnClickListener {
                                media!!.selected!!.server = null
                                model.saveSelected(media!!.id, media!!.selected!!)
                                SelectedKeyStore.save(media!!.id, null)
                                // From the episode list, cancel means "let me pick": reopen
                                // this episode with the release list. The player has its own
                                // source button and keeps the plain close.
                                val reopen = launch != false
                                val m = media!!
                                val fm = parentFragmentManager
                                val epKey = actualKey ?: ep.number
                                tryWith {
                                    dismissAllowingStateLoss()
                                }
                                if (reopen) {
                                    autoplayLog("ep=$epKey cancel -> picker")
                                    model.onEpisodeClick(m, epKey, fm, forcePicker = true)
                                }
                            }

                            fun failToList() {
                                // Recovery after a failed auto-list path:
                                //
                                // 1. If a stored exact key OR a stored family
                                //    preference is present, load all extractors
                                //    and run `RecoveryCoordinator.resolve`.
                                // 2. If a family auto-resolve was already
                                //    attempted for THIS episode in THIS dialog
                                //    attempt, do NOT attempt it again here. The
                                //    persisted family preference is left intact.
                                // 3. On Resolved, drive the auto-list with the
                                //    resolved candidate (write SelectedKey,
                                //    Selected.server, selectedExtractor).
                                // 4. On NoMatch / Ambiguous / suppressed,
                                //    clear Selected.server + SelectedKey,
                                //    KEEP family, fall back to manual picker.
                                val storedKey = SelectedKeyStore.load(media!!.id)
                                val storedFamily = SelectedFamilyStore.load(media!!.id)
                                if ((storedKey != null || storedFamily != null)
                                    && familyAttemptedForEpisode.shouldAttempt(actualKey)
                                ) {
                                    scope.launch(Dispatchers.IO) {
                                        if (!ep.allStreams) {
                                            model.loadEpisodeVideos(
                                                ep, media!!.selected!!.sourceIndex,
                                            )
                                        }
                                        withContext(Dispatchers.Main) {
                                            // The sheet may be gone by now (cancel, back); its views are.
                                            if (_binding == null || !isAdded) return@withContext
                                            val servers = ep.extractors?.map { it.server }
                                                ?: emptyList()
                                            val recovery = RecoveryCoordinator.resolve(
                                                storedExactKey = storedKey,
                                                storedFamily = storedFamily,
                                                selectedName = null,
                                                servers = servers,
                                            )
                                            if (recovery is RecoveryResult.Resolved) {
                                                val chosen = recovery.server.name
                                                autoplayLog(
                                                    "ep=$actualKey matched=${chosen.lineSequence().firstOrNull()?.take(80)} " +
                                                        "reason=${if (storedKey != null && recovery.exactKey == storedKey) "exact key" else "family"}",
                                                )
                                                // One coherent auto-recovery
                                                // transaction. The runtime handle
                                                // is ALWAYS applied below.
                                                // Remembered persistence follows
                                                // the real MakeDefault setting
                                                // (loaded before the auto branch):
                                                // ON persists the legacy server
                                                // choice and WRITEs/CLEARs the
                                                // exact slot; OFF persists
                                                // nothing new and leaves the
                                                // family preference untouched.
                                                val autoPersistence =
                                                    RememberedSelectionPolicy.autoRecoveryPersistence(
                                                        makeDefault, recovery.exactKey,
                                                    )
                                                if (autoPersistence.persistLegacyServer) {
                                                    media!!.selected!!.server = chosen
                                                    media!!.selected!!.video = 0
                                                    model.saveSelected(
                                                        media!!.id, media!!.selected!!,
                                                    )
                                                }
                                                when (autoPersistence.exactAction) {
                                                    RememberedSelectionPolicy.ExactSlotAction.WRITE ->
                                                        SelectedKeyStore.save(
                                                            media!!.id, recovery.exactKey,
                                                        )
                                                    RememberedSelectionPolicy.ExactSlotAction.CLEAR ->
                                                        SelectedKeyStore.save(media!!.id, null)
                                                    RememberedSelectionPolicy.ExactSlotAction.NO_CHANGE -> Unit
                                                }
                                                media!!.anime!!.episodes
                                                    ?.getEpisode(actualKey)?.selectedExtractor = chosen
                                                media!!.anime!!.episodes
                                                    ?.getEpisode(actualKey)?.selectedVideo = 0
                                                startPlayer(media!!)
                                            } else {
                                                // A miss on one episode (the group hasn't released it
                                                // yet) keeps what is remembered for the next ones.
                                                autoplayLog(
                                                    "ep=$actualKey matched=none rows=${servers.size} " +
                                                        "reason=${if (recovery is RecoveryResult.Ambiguous) "ambiguous family" else "no match"}",
                                                )
                                                snackString(getString(R.string.auto_select_server_error))
                                                showPage(SheetPage.LIST, forward = false, animate = false)
                                                initializeVideoServerSelector(ep)
                                            }
                                        }
                                    }
                                } else {
                                    autoplayLog(
                                        "ep=$actualKey matched=none reason=" +
                                            if (storedKey == null && storedFamily == null) "name not found, nothing else remembered"
                                            else "already tried this episode",
                                    )
                                    snackString(getString(R.string.auto_select_server_error))
                                    showPage(SheetPage.LIST, forward = false, animate = false)
                                    initializeVideoServerSelector(ep)
                                }
                            }

                            // The remembered pick was a release (only those store an
                            // exact key). Release names change every episode ("GroupA - 01"
                            // -> "GroupA - 02"), so when the name isn't there the next
                            // episode is chosen by release family (group, quality, batch)
                            // instead of the source's first/preferred row.
                            val rememberedRelease = SelectedKeyStore.load(media!!.id) != null &&
                                !model.watchSources!!.isDownloadedSource(media!!.selected!!.sourceIndex)

                            fun load() {
                                // FINAL-PORT C4 correction (HOLD1-A): the
                                // fallback chain below runs only after the
                                // guard above attempted the explicit named
                                // load. Preferred biases safe fallback only.
                                // Persistence still follows the local
                                // makeDefault policy, and never anchors a
                                // fallback choice: on fallback the runtime
                                // follows the match but stored defaults keep
                                // pointing at the explicit selection.
                                val preferDub = media?.selected?.preferDub
                                    ?: media?.id?.takeIf { it > 0 }?.let {
                                        PrefManager.getNullableCustomVal(
                                            "Selected-$it",
                                            null,
                                            ani.dantotsu.media.Selected::class.java,
                                        )?.preferDub
                                    }
                                    ?: PrefManager.getVal(PrefName.SettingsPreferDub)
                                val matchedExtractor =
                                    if (model.watchSources!!.isDownloadedSource(media!!.selected!!.sourceIndex)) {
                                        ep.extractors?.firstOrNull()
                                    } else {
                                        ep.extractors?.find { it.server.name == selected }
                                            ?: if (rememberedRelease) null
                                            else preferredPlayableFallback(ep.extractors, preferDub)
                                                ?: ep.extractors?.firstOrNull()
                                    }

                                val size = matchedExtractor?.videos?.size

                                if (matchedExtractor != null && size != null && size > 0) {
                                    val currentKey = media!!.anime!!.selectedEpisode ?: actualKey
                                    media!!.anime!!.episodes?.getEpisode(currentKey)?.selectedExtractor = matchedExtractor.server.name
                                    val chosenVideo = if (media!!.selected!!.video in 0 until size) media!!.selected!!.video else 0
                                    media!!.anime!!.episodes?.getEpisode(currentKey)?.selectedVideo = chosenVideo
                                    media!!.selected!!.server = matchedExtractor.server.name
                                    autoplayLog(
                                        "ep=$actualKey matched=${matchedExtractor.server.name.lineSequence().firstOrNull()?.take(80)} " +
                                            "reason=${if (matchedExtractor.server.name == selected) "name" else "fallback row"}",
                                    )
                                    if (makeDefault && matchedExtractor.server.name == selected) {
                                        val provider = StableCandidateBuilder.providerOf(matchedExtractor.server)
                                        val exact = StableCandidateBuilder.exactKey(provider, matchedExtractor.server)
                                        SelectedKeyStore.save(media!!.id, exact)
                                    }
                                    startPlayer(media!!)
                                } else failToList()
                            }

                            // FINAL-PORT C4 correction (HOLD1-A): a cached
                            // preferred extractor must not mask a missing
                            // explicit selection — the named single-server
                            // load is attempted first; fallback happens in
                            // load() only afterwards.
                            val hasExplicit = hasExplicitServer(ep.extractors, selected)

                            if (decision.entry == RememberedSelectionPolicy.AutoplayEntry.RECOVER) {
                                failToList()
                            } else if (!hasExplicit && selected != null && rememberedRelease) {
                                // all rows are needed to pick the family; failToList
                                // loads them and resolves exact key, then family
                                failToList()
                            } else if (!hasExplicit && selected != null) {
                                scope.launch{
                                    val success = withContext(Dispatchers.IO){
                                        loadEpisodeSingleServer(ep.number, selected!!)
                                    }
                                    withContext(Dispatchers.Main) {
                                        if (_binding == null || !isAdded) return@withContext
                                        if (!success) {
                                            failToList()
                                        } else {
                                            load()
                                        }
                                    }
                                }
                            } else load()
                        }
                        else
                            initializeVideoServerSelector(ep)
                    }
                }
                else {
                    binding.selectorMakeDefault.visibility = View.GONE
                    val rawKey = episodes?.get(0)
                    val ep = media?.anime?.episodes?.getEpisode(rawKey)
                    val actualKey = media?.anime?.episodes?.getEpisodeKey(rawKey) ?: rawKey
                    media?.anime?.selectedEpisode = actualKey
                    episode = ep

                    if (ep != null) {
                        val downloadHandler =
                            EpisodeDownloadHandler(_onFinishingUserSelection = { selectedServerName,
                                                                                 selectedSubtitles,
                                                                                 selectedAudioTracks ->
                                showPage(SheetPage.AUTO, forward = false, animate = false)
                                binding.selectorTitle.text = "Starting Download"
                                binding.selectorAutoText.text =
                                    "Starting download using server:\n$selectedServerName"
                                binding.selectorCancel.visibility = View.GONE

                                scope.launch(Dispatchers.IO) {
                                    val currentEpisodes = episodes ?: return@launch
                                    val serverSelectionScope = CoroutineScope(Dispatchers.IO)
                                    val serverSelectionTasks = mutableListOf<Deferred<Unit>>()
                                    for (episodeName in currentEpisodes.drop(1)) {
                                        serverSelectionTasks.add(serverSelectionScope.async {
                                            if(!loadEpisodeSingleServer(episodeName, selectedServerName)){
                                                Log.d("AnimeDownloader", "Error loading server $selectedServerName for episode $episodeName")
                                                fail(R.string.auto_select_server_error)
                                            }
                                        })
                                    }
                                    serverSelectionTasks.awaitAll()

                                    for(episodeName in currentEpisodes){
                                        startEpisodeDownload(episodeName, selectedServerName, selectedSubtitles, selectedAudioTracks)
                                    }
                                    withContext(Dispatchers.Main) {
                                        tryWith{
                                            dismissAllowingStateLoss()
                                        }
                                    }
                                }
                            })
                        initializeVideoServerSelector(ep, downloadHandler)
                    }
                }
            }
        }
        super.onViewCreated(view, savedInstanceState)
    }

    private val externalPlayerResult = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result: ActivityResult ->
        Logger.log(result.data.toString())
    }

    private fun exportMagnetIntent(episode: Episode, video: Video): Intent {
        val amnis = "com.amnis"
        return Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(amnis, "$amnis.gui.player.PlayerActivity")
            data = Uri.parse(video.file.url)
            putExtra("title", "${media?.name} - ${episode.title}")
            putExtra("position", 0)
            putExtra(Intent.EXTRA_RETURN_RESULT, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            putExtra("secure_uri", true)
            val headersArray = video.file.headers.flatMap { listOf(it.key, it.value) }.toTypedArray()
            putExtra("headers", headersArray)
        }
    }

    @OptIn(DelicateCoroutinesApi::class)
    @SuppressLint("UnsafeOptInUsageError")
    fun startPlayer(media: Media) {
        if (!isAdded || _binding == null) return
        // a torrent release whose source may hold a direct link: ask first, then play
        // the selection can sit on the listed episode or on the one this picker loaded
        val ep = listOfNotNull(media.anime?.episodes?.getEpisode(media.anime?.selectedEpisode), episode)
            .firstOrNull { e -> e.extractors?.any { it.server.name == e.selectedExtractor } == true }
        val extractor = ep?.extractors?.find { it.server.name == ep.selectedExtractor }
        val index = ep?.selectedVideo ?: 0
        val picked = extractor?.videos?.getOrNull(index)
        val asked = extractor?.server?.video
        val parser = model.watchSources?.get(media.selected?.sourceIndex ?: 0) as? DynamicAnimeParser
        val source = parser?.extension?.sources?.getOrNull(parser.sourceLanguage)
            as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
        if (extractor == null || picked == null || asked == null || source == null ||
            !ani.dantotsu.media.anime.selector.SourceLink.wanted(asked.internalData, picked.file.url)
        ) {
            startPlayerNow(media)
            return
        }
        if (askingSourceLink) return
        askingSourceLink = true
        snackString(getString(R.string.source_link_checking))
        viewLifecycleOwner.lifecycleScope.launch {
            val answer = withContext(Dispatchers.IO) {
                withTimeoutOrNull(ani.dantotsu.media.anime.selector.SourceLink.TIMEOUT_MS) {
                    runCatching { source.resolveVideo(asked)?.videoUrl }
                }
            }
            // the source refusing with a message means: don't play this as a torrent either
            val refusal = ani.dantotsu.media.anime.selector.SourceLink.refusal(answer?.exceptionOrNull())
            if (refusal != null) {
                askingSourceLink = false
                snackString(refusal)
                return@launch
            }
            val link = answer?.getOrNull()
            if (ani.dantotsu.media.anime.selector.SourceLink.usable(link)) {
                extractor.videos = extractor.videos.toMutableList().also {
                    it[index] = picked.copy(file = ani.dantotsu.FileUrl(link!!, picked.file.headers))
                }
            }
            askingSourceLink = false
            startPlayerNow(media)
        }
    }

    private var askingSourceLink = false

    @OptIn(DelicateCoroutinesApi::class)
    @SuppressLint("UnsafeOptInUsageError")
    private fun startPlayerNow(media: Media) {
        if (!isAdded || _binding == null) return
        prevEpisode = null

        // the episode list can be replaced while the picker is open (cached list, then
        // the fresh one). play the episode the list holds now, with the streams this
        // picker loaded.
        val listed = media.anime?.episodes?.getEpisode(media.anime?.selectedEpisode)
        episode?.let { loaded ->
            if (listed != null) EpisodeStreamCarryOver.carry(loaded, listed)
        }
        if (listed != null) episode = listed

        episode?.let { ep ->
            val video = ep.extractors?.find {
                it.server.name == ep.selectedExtractor
            }?.videos?.getOrNull(ep.selectedVideo)
            video?.file?.url?.let { url ->
                if (ani.dantotsu.torrent.TorrentLinks.isTorrentSource(url)) {
                    val torrentManager = Injekt.get<TorrentServerManager>()
                    if (torrentManager.isAvailable()) {
                        val act = activity ?: currActivity()
                        dismissAllowingStateLoss()
                        if (launch == true) {
                            stopAddingToList()
                            val epKey = media.anime?.selectedEpisode
                            val targetEp = media.anime?.episodes?.getEpisode(epKey) ?: ep
                            model.setEpisode(targetEp, "startExo launch")

                            val index = ani.dantotsu.torrent.TorrentLinks.fileIndex(url)

                            // Trigger immediate background pre-buffering on stream selection
                            torrentManager.prebufferTorrent(url, index, video.quality.toString())

                            // The magnet stays on the Video; the player plays it through the
                            // relay (PlayerActivity.initPlayer), so a later play still has the source.

                            if (act != null && !act.isFinishing && !act.isDestroyed) {
                                val intent = Intent(act, PlayerActivity::class.java).apply {
                                    PlayerActivity.media = media
                                    PlayerActivity.initialized = true
                                }
                                act.startActivity(intent)
                            }
                        } else {
                            val epKey = media.anime?.selectedEpisode
                            val targetEp = media.anime?.episodes?.getEpisode(epKey) ?: ep
                            model.setEpisode(targetEp, "startExo no launch")
                        }
                        return
                    } else {
                        try {
                            externalPlayerResult.launch(exportMagnetIntent(ep, video))
                        } catch (e: ActivityNotFoundException) {
                            val amnis = "com.amnis"
                            try {
                                startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("market://details?id=$amnis")
                                    )
                                )
                                dismissAllowingStateLoss()
                            } catch (e: ActivityNotFoundException) {
                                startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://play.google.com/store/apps/details?id=$amnis")
                                    )
                                )
                            }
                        }
                    }
                    return
                }
            }
        }

        val act = activity ?: currActivity()
        dismissAllowingStateLoss()
        if (launch!!) {
            stopAddingToList()
            if (act != null) {
                val intent = Intent(act, PlayerActivity::class.java)
                PlayerActivity.media = media
                PlayerActivity.initialized = true
                act.startActivity(intent)
            }
        } else {
            val epKey = media.anime?.selectedEpisode
            val targetEp = media.anime?.episodes?.getEpisode(epKey) ?: episode
            if (targetEp != null) {
                model.setEpisode(targetEp, "startExo no launch")
            }
        }
    }

    private fun formatResumeTime(ms: Long): String {
        val total = ms / 1000
        val h = total / 3600
        val m = (total / 60) % 60
        val s = total % 60
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    private fun stopAddingToList() {
        episode?.extractorCallback = null
        episode?.also {
            it.extractors = it.extractors?.toMutableList()
        }
    }

    /**
     * Source Picker v3 Final list. Holds every loaded extractor in
     * [links] (same as before) and renders them as one flat list of
     * cards built by [PickerListBuilder]: stream links of one group and
     * audio share a card with quality buttons, torrents keep one card
     * each. All selection, download and long-press behaviour goes
     * through [RowActions], which is the previous per-server code.
     */
    private inner class ExtractorAdapter(private val onEpisodeDownloadHandler: EpisodeDownloadHandler? = null) :
        RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        /** Extractors received so far (newest state). */
        val links = mutableListOf<VideoExtractor>()
        /** The snapshot of [links] that [list] and every [RowRef] on screen index into. */
        private var shown: List<VideoExtractor> = emptyList()
        private var shownViews: Map<RowRef, SourceRowViewModel> = emptyMap()
        @Volatile private var generation = 0L
        private var shownRows: List<PickerRow> = emptyList()
        private var shownFacets: Map<RowRef, RowFacets> = emptyMap()
        /** Filter and sort for this show, as stored (may name values no row has yet). */
        private var filterState: FilterState = media?.id?.let { PickerFilterStore.load(it) } ?: FilterState()
        private var filtered = FilteredEntries(emptyList(), 0)
        /** The extension's settings were opened: offer a reload. */
        private var sourcePrefsOpened = false
        /** Whether "+N more" release groups are expanded on the filter page. */
        private var groupsOpen = false
        private val rowsBuilder = PickerRowsBuilder()
        /** One pass at a time; [rowsBuilder] is only touched here. */
        private val rowWorker = Dispatchers.Default.limitedParallelism(1)
        private val actions = java.util.IdentityHashMap<VideoExtractor, RowActions>()
        private var list = PickerList(emptyList(), null, -1, false)
        private var visible: List<PickerEntry> = emptyList()
        private var filter: AudioKind? = null
        private var filterChosenByUser = false
        private val expanded = mutableSetOf<String>()
        private val tagsExpanded = mutableSetOf<String>()
        /** Cards whose other qualities are shown. */
        private val viewTypeStream = 0
        private val viewTypeRelease = 1

        fun actionsFor(extractor: VideoExtractor): RowActions =
            actions.getOrPut(extractor) { RowActions(extractor, onEpisodeDownloadHandler) }

        override fun getItemCount(): Int = visible.size

        override fun getItemViewType(position: Int): Int =
            if (visible[position] is PickerEntry.StreamGroup) viewTypeStream else viewTypeRelease

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == viewTypeStream) {
                StreamHolder(ItemSourceStreamBinding.inflate(inflater, parent, false))
            } else {
                ReleaseHolder(ItemSourceReleaseBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val entry = visible[position]) {
                is PickerEntry.StreamGroup -> bindStream((holder as StreamHolder).binding, entry)
                is PickerEntry.Release -> bindRelease((holder as ReleaseHolder).binding, entry)
            }
        }

        fun add(videoExtractor: VideoExtractor) {
            if (videoExtractor.videos.isNotEmpty()) {
                val existingIndex = links.indexOfFirst { it.server.name == videoExtractor.server.name }
                if (existingIndex >= 0) {
                    links[existingIndex] = videoExtractor
                } else {
                    // FINAL-PORT C4 (upstream 6f77ea20): preferred servers
                    // list first; stable otherwise.
                    if (videoExtractor.isPreferred) links.add(0, videoExtractor) else links.add(videoExtractor)
                }
                rebuild()
            }
        }

        fun addAll(extractors: List<VideoExtractor>?) {
            if (extractors == null) return
            links.addAll(extractors.sortedByDescending { it.isPreferred })
            rebuild()
        }

        fun performClick(position: Int) {
            try {
                val extractor = links[position]
                val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
                val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
                if (currentEp != null) {
                    currentEp.selectedExtractor = extractor.server.name
                    currentEp.selectedVideo = 0
                }
                if (epKey != null) {
                    media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
                    media?.anime?.episodes?.get(epKey)?.selectedVideo = 0
                }
                startPlayer(media!!)
            } catch (e: Exception) {
                Injekt.get<CrashlyticsInterface>().logException(e)
            }
        }

        // ---- list building ------------------------------------------------

        private val rebuildNow = Runnable { rebuildList() }

        /**
         * Schedules a list rebuild. The first list is built at once; while more extractors
         * arrive, rebuilds are batched ([PickerRebuildPolicy.DELAY_MS]) so a source with 50+
         * rows rebinds the list a few times instead of once per row.
         */
        fun rebuild() {
            rebuildHandler.removeCallbacks(rebuildNow)
            rebuildHandler.postDelayed(rebuildNow, PickerRebuildPolicy.delayMs(shown.isEmpty()))
        }

        /**
         * Rebuild the list from a snapshot of [links]. Rows are parsed on a
         * single background worker with a per-row cache (only new rows are
         * parsed), then applied on the main thread. Only the newest pass is
         * applied; [shown] is the snapshot the applied list indexes into.
         */
        private fun effectivePreferDub(): Boolean =
            media?.selected?.preferDub
                ?: media?.id?.takeIf { it > 0 }?.let {
                    PrefManager.getNullableCustomVal(
                        "Selected-$it",
                        null,
                        ani.dantotsu.media.Selected::class.java,
                    )?.preferDub
                }
                ?: PrefManager.getVal(PrefName.SettingsPreferDub)

        private fun rebuildList() {
            val mediaId = media?.id
            val storedKey = mediaId?.let { SelectedKeyStore.load(it) }
            val storedFamily = mediaId?.let { SelectedFamilyStore.load(it) }
            val preferDub = effectivePreferDub()
            val fallbackProvider = sourceName()
            val snapshot = links.toList()
            val titles = media?.let { m ->
                ShowTitles(m.userPreferredName, listOfNotNull(m.name, m.nameRomaji, m.nameMAL) + m.synonyms)
            }
            val gen = ++generation
            scope.launch(rowWorker) {
                if (gen != generation) return@launch
                rowsBuilder.showTitles = titles
                val result = rowsBuilder.buildWithViews(snapshot, storedKey, storedFamily, fallbackProvider)
                val built = PickerListBuilder.build(
                    result.rows,
                    hasRememberedFamily = storedFamily != null,
                    preferDub = preferDub,
                )
                withContext(Dispatchers.Main) {
                    if (gen != generation || _binding == null || !isAdded) return@withContext
                    val t0 = System.nanoTime()
                    apply(snapshot, built, result.views, result.rows, preferDub)
                    if (ani.dantotsu.BuildConfig.DEBUG) {
                        Log.d("PickerPerf", "apply rows=${result.rows.size} main=${(System.nanoTime() - t0) / 1000} us")
                    }
                }
            }
        }

        @SuppressLint("NotifyDataSetChanged")
        private fun apply(
            snapshot: List<VideoExtractor>,
            built: PickerList,
            views: Map<RowRef, SourceRowViewModel>,
            rows: List<PickerRow>,
            preferDub: Boolean,
        ) {
            shown = snapshot
            shownViews = views
            shownRows = rows
            shownFacets = rows.associate { it.ref to it.facets }
            list = built
            val showFilter = AudioKindFilter.shouldShow(list.entries)
            if (!showFilter) {
                filter = null
            } else if (!filterChosenByUser) {
                filter = AudioKindFilter.initialFilter(list.entries, list.bestIndex, preferDub)
            }
            recompute()
            onListChanged(showFilter)
        }

        /** Filters in effect: the stored ones that some current row has. */
        private fun effectiveFilter(): FilterState = PickerFilter.sanitize(filterState, shownRows)

        private fun recompute() {
            filtered = PickerFilter.apply(list.entries, shownFacets, filter, effectiveFilter())
            // Display-only stable sort: English/Dub stream cards first within their section.
            val entries = filtered.entries.toMutableList()
            val streamSlots = entries.indices.filter { entries[it] is PickerEntry.StreamGroup }
            if (streamSlots.size > 1) {
                val sortedStreams = streamSlots
                    .map { entries[it] as PickerEntry.StreamGroup }
                    .sortedBy { stream ->
                        val isEng = stream.audioKind == AudioKind.DUB ||
                            TrackGroupDialogFragment.isEnglishAudio(stream.audioTag, stream.name)
                        if (isEng) 0 else 1
                    }
                streamSlots.forEachIndexed { idx, slot -> entries[slot] = sortedStreams[idx] }
            }
            val old = visible
            val diff = DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize(): Int = old.size
                override fun getNewListSize(): Int = entries.size
                override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
                    val a = old[oldItemPosition]
                    val b = entries[newItemPosition]
                    return when {
                        a is PickerEntry.StreamGroup && b is PickerEntry.StreamGroup ->
                            a.name == b.name && a.audioTag == b.audioTag
                        a is PickerEntry.Release && b is PickerEntry.Release ->
                            a.row.provider == b.row.provider &&
                                a.row.header == b.row.header &&
                                a.row.qualityKey == b.row.qualityKey &&
                                a.row.ref == b.row.ref
                        else -> false
                    }
                }
                override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
                    old[oldItemPosition] == entries[newItemPosition]
            })
            visible = entries
            diff.dispatchUpdatesTo(this)
        }

        private fun setFilterState(state: FilterState, rebuildFilterPage: Boolean = true) {
            filterState = state
            media?.id?.let { PickerFilterStore.save(it, state) }
            recompute()
            onListChanged(AudioKindFilter.shouldShow(list.entries), rebuildFilterPage)
        }

        private fun sourceName(): String? =
            model.watchSources?.get(media?.selected?.sourceIndex ?: 0)?.name

        private fun onListChanged(showFilter: Boolean, rebuildFilterPage: Boolean = true) {
            if (_binding == null) return
            val releases = list.entries.count { it is PickerEntry.Release }
            val source = sourceName().orEmpty()
            binding.selectorHeaderMeta.text = when {
                list.entries.isEmpty() -> getString(R.string.picker_meta_loading, source)
                effectiveFilter().hasFilters ->
                    getString(R.string.picker_filter_count, source, filtered.entries.size, filtered.total)
                releases > 0 -> getString(R.string.picker_meta_releases, source, releases)
                else -> getString(R.string.picker_meta_servers, source, list.entries.size)
            }
            val hiddenByFilters = effectiveFilter().hasFilters && filtered.entries.isEmpty() &&
                AudioKindFilter.apply(list.entries, filter).isNotEmpty()
            if (hiddenByFilters) {
                binding.selectorNotice.isVisible = true
                binding.selectorNotice.text = getString(
                    R.string.picker_filter_hidden_all, AudioKindFilter.apply(list.entries, filter).size,
                )
                binding.selectorNotice.setOnClickListener { setFilterState(filterState.cleared()) }
            } else {
                binding.selectorNotice.isVisible = makeDefault && list.rememberedFamilyMissing
                binding.selectorNotice.setText(R.string.picker_family_missing)
                binding.selectorNotice.setOnClickListener(null)
                binding.selectorNotice.isClickable = false
            }
            bindFilters(showFilter)
            if (currentPage == SheetPage.FILTER) {
                if (rebuildFilterPage) renderFilterPage() else updateFilterPageHeader()
            }
        }

        fun onSourcePrefsClosed() {
            sourcePrefsOpened = true
            onListChanged(AudioKindFilter.shouldShow(list.entries))
        }

        /** What the chip row showed last; the chips are only re-created when structure changes. */
        private var boundFilters: List<Any?>? = null

        @SuppressLint("NotifyDataSetChanged")
        private fun bindFilters(show: Boolean) {
            val group = binding.selectorFilters
            val sourceSettings = configurableSource()
            val showFilterChip = list.entries.isNotEmpty() &&
                (PickerFilter.showButton(shownRows, effectiveFilter()) || sourceSettings != null)
            val audioCounts = if (show) (listOf<AudioKind?>(null) + AudioKindFilter.kinds(list.entries))
                .map { it to AudioKindFilter.count(list.entries, it) } else emptyList()
            val activeFilters = effectiveFilter().let { f -> FilterDimension.values().sumOf { f.values(it).size } }
            val hasReleases = list.entries.any { it is PickerEntry.Release }
            val activeSort = if (hasReleases || filterState.sort == PickerSort.QUALITY) filterState.sort else PickerSort.DEFAULT
            // Exclude `filter` selection so tapping an audio chip springs in place instead of rebuilding.
            val state = listOf(show, audioCounts, showFilterChip, activeFilters, activeSort, sourcePrefsOpened)
            if (state == boundFilters && group.childCount > 0) {
                for (i in 0 until group.childCount) {
                    val chip = group.getChildAt(i) as? com.google.android.material.chip.Chip ?: continue
                    if (chip.isCheckable) {
                        val want = chip.tag == filter
                        if (chip.isChecked != want) chip.isChecked = want
                    }
                }
                return
            }
            boundFilters = state
            group.setOnCheckedStateChangeListener(null)
            group.removeAllViews()
            group.isVisible = show || showFilterChip || sourcePrefsOpened
            if (show) bindAudioChips(group)
            if (showFilterChip) group.addView(filterChip(group))
            if (sourcePrefsOpened) {
                group.addView(actionChip(group, getString(R.string.picker_reload_sources)) {
                    sourcePrefsOpened = false
                    reloadSources?.invoke()
                })
            }
        }

        /**
         * Filter and sort: an icon chip (filter-list icon) at the end of the audio chips,
         * showing how many filters are on, if any. Swaps the sheet to the filter page.
         */
        private fun filterChip(group: ViewGroup): com.google.android.material.chip.Chip {
            val n = effectiveFilter().let { f -> FilterDimension.values().sumOf { f.values(it).size } }
            val hasReleases = list.entries.any { it is PickerEntry.Release }
            val activeSort = if (hasReleases || filterState.sort == PickerSort.QUALITY) filterState.sort else PickerSort.DEFAULT
            val active = n > 0 || activeSort != PickerSort.DEFAULT
            return actionChip(group, if (n > 0) n.toString() else "") { openFilterPanel() }.apply {
                chipIcon = ContextCompat.getDrawable(context, R.drawable.ic_round_filter_list_24)
                isChipIconVisible = true
                if (active) {
                    chipBackgroundColor = android.content.res.ColorStateList.valueOf(
                        context.getThemeColor(com.google.android.material.R.attr.colorSecondaryContainer)
                    )
                    chipStrokeWidth = 0f
                    val onSecondary = android.content.res.ColorStateList.valueOf(
                        context.getThemeColor(com.google.android.material.R.attr.colorOnSecondaryContainer)
                    )
                    setTextColor(onSecondary)
                    chipIconTint = onSecondary
                } else {
                    chipIconTint = textColors
                }
                if (n == 0) {
                    textStartPadding = 0f
                    textEndPadding = 0f
                    chipEndPadding = chipStartPadding
                }
                contentDescription = if (n > 0) getString(R.string.picker_filter_active_cd, n)
                else getString(R.string.picker_filter_title)
                tooltipText = contentDescription
            }
        }

        /** A plain tap chip in the audio ChipGroup; not checkable, so the audio selection is untouched. */
        private fun actionChip(
            group: ViewGroup,
            label: String,
            onTap: () -> Unit,
        ) = (LayoutInflater.from(group.context).inflate(R.layout.item_picker_filter_chip, group, false) as com.google.android.material.chip.Chip).apply {
            id = View.generateViewId()
            text = label
            isCheckable = false
            isCheckedIconVisible = false
            setOnClickListener { onTap() }
        }

        @SuppressLint("NotifyDataSetChanged")
        private fun bindAudioChips(group: com.google.android.material.chip.ChipGroup) {
            val inflater = LayoutInflater.from(group.context)
            val options = listOf<AudioKind?>(null) + AudioKindFilter.kinds(list.entries)
            options.forEach { kind ->
                val count = AudioKindFilter.count(list.entries, kind)
                val label = when (kind) {
                    null -> getString(R.string.picker_filter_all, count)
                    AudioKind.SUB -> getString(R.string.picker_filter_sub, count)
                    AudioKind.DUB -> getString(R.string.picker_filter_dub, count)
                    AudioKind.DUAL -> getString(R.string.picker_filter_dual, count)
                }
                val chip = (inflater.inflate(R.layout.item_picker_filter_chip, group, false) as com.google.android.material.chip.Chip).apply {
                    id = View.generateViewId()
                    text = label
                    tag = kind
                    isCheckable = true
                    isCheckedIconVisible = false
                    isChecked = kind == filter
                }
                group.addView(chip)
            }
            group.setOnCheckedStateChangeListener { g, ids ->
                val chip = ids.firstOrNull()?.let { g.findViewById<com.google.android.material.chip.Chip>(it) }
                    ?: return@setOnCheckedStateChangeListener
                filter = chip.tag as? AudioKind
                filterChosenByUser = true
                recompute()
                onListChanged(AudioKindFilter.shouldShow(list.entries))
            }
        }

        // ---- filter panel ---------------------------------------------------

        /**
         * In-sheet filter and sort page. Fixed header: back button, title, source settings
         * icon (when the extension has settings), live "N of M releases" and a Clear chip.
         * Below it, scrolling: sort first (changed most), then resolution, codec, HDR and
         * release groups, each chip with its release count. Groups show the 6 biggest plus
         * selected ones; "+N more" opens the rest. Every tap applies at once.
         */
        private fun openFilterPanel() {
            if (_binding == null || !isAdded) return
            groupsOpen = false
            binding.selectorFilterScroll.scrollTo(0, 0)
            renderFilterPage()
            showPage(SheetPage.FILTER, forward = true)
        }

        private fun updateFilterPageHeader() {
            if (_binding == null || !isAdded) return
            val state = effectiveFilter()
            val hasReleases = list.entries.any { it is PickerEntry.Release }
            binding.selectorFilterResults.text = getString(
                if (hasReleases) R.string.picker_filter_results else R.string.picker_filter_results_servers,
                filtered.entries.size,
                filtered.total,
            )
            binding.selectorFilterClear.isVisible = state.hasFilters
        }

        private fun renderFilterPage() {
            if (_binding == null || !isAdded) return
            val ctx = context ?: return
            val d = ctx.resources.displayMetrics.density
            fun px(dp: Int) = (dp * d).toInt()
            val inflater = LayoutInflater.from(ctx)
            val hasReleases = list.entries.any { it is PickerEntry.Release }

            val sourceId = configurableSource()
            binding.selectorSourceFiltersButton.isVisible = sourceId != null
            binding.selectorSourceFiltersButton.setOnClickListener(
                sourceId?.let { id -> View.OnClickListener { openSourceFilters(id) } }
            )

            updateFilterPageHeader()
            val state = effectiveFilter()
            val filterChips = mutableListOf<com.google.android.material.chip.Chip>()
            var clearingFilters = false
            binding.selectorFilterClear.setOnClickListener {
                clearingFilters = true
                filterChips.forEach { chip -> if (chip.isChecked) chip.isChecked = false }
                clearingFilters = false
                setFilterState(filterState.cleared(), rebuildFilterPage = false)
            }

            fun sectionTitle(text: String, first: Boolean = false) = android.widget.TextView(ctx).apply {
                this.text = text
                textSize = 14f
                typeface = ResourcesCompat.getFont(ctx, R.font.poppins_semi_bold)
                setTextColor(ctx.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    isAccessibilityHeading = true
                }
                setPadding(0, if (first) 0 else px(16), 0, px(6))
            }

            fun filterOptionChip(parent: ViewGroup): com.google.android.material.chip.Chip =
                (inflater.inflate(R.layout.item_picker_filter_chip, parent, false) as com.google.android.material.chip.Chip).apply {
                    id = View.generateViewId()
                }

            val titles = mapOf(
                FilterDimension.RESOLUTION to R.string.picker_filter_resolution,
                FilterDimension.CODEC to R.string.picker_filter_codec,
                FilterDimension.HDR to R.string.picker_filter_hdr,
                FilterDimension.GROUP to R.string.picker_filter_group,
            )
            val sortLabels = mapOf(
                PickerSort.DEFAULT to R.string.picker_sort_default,
                PickerSort.SEEDERS to R.string.picker_sort_seeders,
                PickerSort.SIZE to R.string.picker_sort_size,
                PickerSort.QUALITY to R.string.picker_sort_quality,
            )
            val availableSorts = if (hasReleases) {
                PickerSort.values().toList()
            } else {
                listOf(PickerSort.DEFAULT, PickerSort.QUALITY)
            }
            val activeSort = if (filterState.sort in availableSorts) filterState.sort else PickerSort.DEFAULT

            val column = binding.selectorFilterContent
            column.removeAllViews()

            column.addView(sectionTitle(getString(R.string.picker_sort), first = true))
            val sorts = ani.dantotsu.others.ExpressiveChipGroup(ctx).apply {
                isSingleSelection = true
                isSelectionRequired = true
                clipChildren = false
                clipToPadding = false
                chipSpacingHorizontal = px(8)
                chipSpacingVertical = px(4)
            }
            availableSorts.forEach { sort ->
                sorts.addView(filterOptionChip(sorts).apply {
                    text = getString(sortLabels.getValue(sort))
                    isCheckable = true
                    isCheckedIconVisible = false
                    isChecked = activeSort == sort
                    setOnCheckedChangeListener { _, checked ->
                        if (checked && filterState.sort != sort) {
                            setFilterState(filterState.copy(sort = sort), rebuildFilterPage = false)
                        }
                    }
                })
            }
            column.addView(sorts)

            val options = PickerFilter.options(shownRows)
            val counts = PickerFilter.counts(list.entries, shownFacets)
            for (dim in FilterDimension.values()) {
                val values = options.getValue(dim)
                val selected = state.values(dim)
                if (values.size < 2 && selected.isEmpty()) continue
                column.addView(sectionTitle(getString(titles.getValue(dim))))
                val dimCounts = counts.getValue(dim)
                val (shownValues, hiddenValues) = if (dim == FilterDimension.GROUP) {
                    PickerFilter.groupList(values, dimCounts, selected).let {
                        if (groupsOpen) it.shown + it.hidden to emptyList() else it.shown to it.hidden
                    }
                } else values to emptyList()
                val chips = ani.dantotsu.others.ExpressiveChipGroup(ctx).apply {
                    clipChildren = false
                    clipToPadding = false
                    chipSpacingHorizontal = px(8)
                    chipSpacingVertical = px(4)
                }
                shownValues.forEach { value ->
                    val label = if (dim == FilterDimension.CODEC) CodecLabel.of(value) else value
                    val chip = filterOptionChip(chips).apply {
                        text = dimCounts[value]?.let { getString(R.string.picker_filter_value_count, label, it) } ?: label
                        isCheckable = true
                        isChecked = value in selected
                        setOnCheckedChangeListener { _, _ ->
                            if (!clearingFilters) {
                                setFilterState(filterState.toggled(dim, value), rebuildFilterPage = false)
                            }
                        }
                    }
                    filterChips.add(chip)
                    chips.addView(chip)
                }
                if (hiddenValues.isNotEmpty()) {
                    chips.addView(filterOptionChip(chips).apply {
                        text = getString(R.string.picker_filter_more, hiddenValues.size)
                        isCheckable = false
                        isCheckedIconVisible = false
                        setOnClickListener {
                            groupsOpen = true
                            animateSheetHeight()
                            renderFilterPage()
                        }
                    })
                }
                column.addView(chips)
            }
        }

        /** Per-extension Anime settings menu replaced by the single global Player settings section. */
        private fun configurableSource(): Long? = null

        private fun openSourceFilters(sourceId: Long) {
            if (_binding == null || !isAdded || childFragmentManager.isStateSaved) return
            try {
                val title = runCatching { Injekt.get<AnimeSourceManager>().get(sourceId)?.name }.getOrNull()
                    ?: sourceName()?.takeIf { it.isNotBlank() }
                    ?: getString(R.string.picker_source_filters)
                binding.selectorSourceFiltersTitle.text = title
                val fragment = AnimeSourcePreferencesFragment().getInstance(sourceId, headerTitle = null)
                childFragmentManager.beginTransaction()
                    .replace(R.id.selectorSourceFiltersHost, fragment, TAG_SOURCE_FILTERS)
                    .commitNow()
                adaptSourceFiltersForSheet(fragment)
                showPage(SheetPage.SOURCE_FILTERS, forward = true)
            } catch (e: Exception) {
                Logger.log(e)
                toast(getString(R.string.picker_source_filters_failed))
            }
        }

        private fun isBest(entry: PickerEntry): Boolean {
            val best = list.best ?: return false
            return best.ref in entry.refs
        }

        private fun bestText(): String? = when (list.best?.reason) {
            BestReason.REMEMBERED -> getString(R.string.picker_best_remembered)
            BestReason.SAME_GROUP -> getString(R.string.picker_best_same_group)
            BestReason.EXTENSION_PREFERRED -> getString(R.string.picker_best_preferred)
            null -> null
        }

        private fun markBest(card: androidx.cardview.widget.CardView, why: android.widget.TextView, entry: PickerEntry) {
            val best = isBest(entry)
            card.foreground = if (best) {
                ContextCompat.getDrawable(card.context, R.drawable.source_card_best_outline)
            } else {
                val tv = android.util.TypedValue()
                card.context.theme.resolveAttribute(android.R.attr.selectableItemBackground, tv, true)
                ContextCompat.getDrawable(card.context, tv.resourceId)
            }
            why.isVisible = best
            why.text = if (best) bestText() else null
        }

        private fun keyOf(entry: PickerEntry): String =
            entry.refs.firstOrNull()?.let { ref ->
                "${shown.getOrNull(ref.extractor)?.server?.name}#${ref.video}"
            }.orEmpty()

        private fun bindExpand(button: View, details: android.widget.TextView, entry: PickerEntry, text: () -> String) {
            val key = keyOf(entry)
            val open = key in expanded
            details.isVisible = open
            if (open) details.text = text()
            button.setOnClickListener {
                if (key in expanded) expanded.remove(key) else expanded.add(key)
                val nowOpen = key in expanded
                details.isVisible = nowOpen
                if (nowOpen) details.text = text()
            }
        }

        // ---- stream card ---------------------------------------------------

        private fun bindStream(b: ItemSourceStreamBinding, entry: PickerEntry.StreamGroup) {
            b.streamName.text = entry.name
            b.streamAudio.isVisible = entry.audioTag != null
            b.streamAudio.text = entry.audioTag
            markBest(b.sourceCard, b.streamWhy, entry)

            val top = entry.primary.firstOrNull()
            val topExtractor = top?.let { shown.getOrNull(it.ref.extractor) }
            val subtitles = topExtractor?.subtitles.orEmpty()
            b.streamSub.isVisible = subtitles.isNotEmpty()
            if (topExtractor != null) actionsFor(topExtractor).setupRowSubtitleButton(b.streamSub, subtitles)

            // a tap on the card plays the filled quality (remembered, else highest)
            val defaultRef = list.defaultQuality(entry)
            val defaultExtractor = defaultRef?.let { shown.getOrNull(it.extractor) }
            if (defaultRef != null && defaultExtractor != null) {
                val defaultActions = actionsFor(defaultExtractor)
                b.sourceCard.setSafeOnClickListener {
                    defaultActions.onRowClicked(defaultRef.video) {
                        defaultActions.startDownload(defaultRef.video, defaultExtractor.subtitles)
                    }
                }
                b.sourceCard.setOnLongClickListener { defaultActions.onRowLongClicked(defaultRef.video) }
            } else {
                b.sourceCard.setOnClickListener(null)
                b.sourceCard.setOnLongClickListener(null)
            }

            // like a release card: the quality it plays as a tag, the other links under "Also"
            val main = StreamCardQualities.main(entry, defaultRef)
            b.streamQualities.removeAllViews()
            b.streamQualities.isVisible = main != null
            if (main != null) {
                b.streamQualities.addView(
                    makePillTextView(b.root.context, SourceRowPill(main.label, SourcePillKind.QUALITY)),
                    flexParams(b.root.context, endDp = 4, bottomDp = 0),
                )
                main.transport?.takeIf { it.isNotBlank() }?.let { transport ->
                    b.streamQualities.addView(
                        makePillTextView(b.root.context, SourceRowPill(transport, SourcePillKind.CODEC)),
                        flexParams(b.root.context, endDp = 4, bottomDp = 0),
                    )
                }
            }
            bindStreamCompactIfNeeded(b)
            val others = StreamCardQualities.others(entry, main)
            b.streamAlternates.removeAllViews()
            b.streamAlternatesRow.isVisible = others.isNotEmpty()
            others.forEach { (variant, label) ->
                b.streamAlternates.addView(qualityButton(
                    b.streamAlternates, entry.name, variant.ref, label,
                    filled = false, compact = true,
                ))
            }
            bindExpand(b.streamExpand, b.streamDetails, entry) {
                (entry.primary + entry.alternates).joinToString("\n") { v ->
                    val raw = shown.getOrNull(v.ref.extractor)?.server?.name?.lineSequence()?.firstOrNull().orEmpty()
                    listOfNotNull(v.label, v.transport).joinToString(" · ") + ": " + raw
                }
            }
        }

        private fun flexParams(context: android.content.Context, endDp: Int, bottomDp: Int) =
            com.google.android.flexbox.FlexboxLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                val d = context.resources.displayMetrics.density
                marginEnd = (endDp * d).toInt()
                bottomMargin = (bottomDp * d).toInt()
            }

        private fun qualityButton(
            parent: ViewGroup,
            name: String,
            ref: RowRef,
            label: CharSequence,
            filled: Boolean,
            compact: Boolean = false,
        ): View {
            val context = parent.context
            val d = context.resources.displayMetrics.density
            val sideCompact = isInSidePanel()
            val tv = android.widget.TextView(context).apply {
                text = label
                textSize = when {
                    sideCompact -> 11.5f
                    compact -> 13f
                    else -> 14f
                }
                typeface = ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
                gravity = android.view.Gravity.CENTER
                minHeight = ((when {
                    sideCompact -> 28
                    compact -> 36
                    else -> 44
                }) * d).toInt()
                minWidth = ((when {
                    sideCompact -> 42
                    compact -> 52
                    else -> 64
                }) * d).toInt()
                val padH = ((when {
                    sideCompact -> 8
                    compact -> 12
                    else -> 16
                }) * d).toInt()
                setPadding(padH, 0, padH, 0)
                setBackgroundResource(if (filled) R.drawable.quality_button_filled else R.drawable.quality_button_outlined)
                setTextColor(
                    context.getThemeColor(
                        if (filled) com.google.android.material.R.attr.colorOnSecondaryContainer
                        else com.google.android.material.R.attr.colorOnSurface,
                    ),
                )
                contentDescription = getString(R.string.picker_play_quality, name, label.toString().replace('\n', ' '))
                isClickable = true
                isFocusable = true
            }
            if (label.contains('\n')) {
                val padV = ((if (sideCompact) 4 else 6) * d).toInt()
                tv.setPadding(tv.paddingLeft, padV, tv.paddingRight, padV)
            }
            val extractor = shown.getOrNull(ref.extractor)
            if (extractor != null) {
                val rowActions = actionsFor(extractor)
                // the same transaction as tapping that row: same exact key, family and server
                tv.setSafeOnClickListener {
                    rowActions.onRowClicked(ref.video) {
                        rowActions.startDownload(ref.video, extractor.subtitles)
                    }
                }
                tv.setOnLongClickListener { rowActions.onRowLongClicked(ref.video) }
            }
            tv.layoutParams = flexParams(context, endDp = if (sideCompact) 6 else 8, bottomDp = if (sideCompact) 2 else if (compact) 6 else 8)
            return tv
        }

        // ---- release card --------------------------------------------------

        private fun bindRelease(b: ItemSourceReleaseBinding, entry: PickerEntry.Release) {
            bindReleaseCompactIfNeeded(b)
            val ref = entry.row.ref
            val extractor = shown.getOrNull(ref.extractor) ?: return
            val video = extractor.videos.getOrNull(ref.video) ?: return
            val viewModel = shownViews[ref] ?: PickerRowsBuilder.defaultSummarize(extractor, video)
            val rowActions = actionsFor(extractor)

            val header = viewModel.header?.takeIf { it.isNotBlank() } ?: viewModel.displayLabel
            b.sourceHeader.text = header

            // one release in several qualities: the card is the best one, like any other
            // card; the rest are small buttons under the tags
            val others = entry.qualities.filter { it.ref != entry.row.ref }
            bindOtherQualities(b.sourceQualitiesRow, b.sourceQualities, header, others)

            val seeders = SeederHealth.parse(viewModel.meta.firstOrNull { it.icon == SourceMetaIcon.SEEDERS }?.text)
            b.sourceSeeders.isVisible = seeders != null
            if (seeders != null) {
                b.sourceSeeders.text = resources.getQuantityString(R.plurals.picker_seeds, seeders, seeders)
                b.sourceSeeders.setTextColor(
                    b.root.context.getThemeColor(
                        if (SeederHealth.isLow(seeders)) androidx.appcompat.R.attr.colorError
                        else androidx.appcompat.R.attr.colorPrimary,
                    ),
                )
            }

            val title = viewModel.cleanSubtitle?.takeIf { it.isNotBlank() } ?: viewModel.subtitle
            b.sourceTitle.isVisible = !title.isNullOrBlank() && title != header
            b.sourceTitle.text = title

            markBest(b.sourceCard, b.sourceWhy, entry)

            b.sourceTags.removeAllViews()
            viewModel.pills
                .forEach { pill -> b.sourceTags.addView(makePillTextView(b.root.context, pill)) }
            b.sourceTags.overflowView = android.widget.TextView(b.root.context).apply {
                setBackgroundResource(R.drawable.pill_more)
                textSize = 11f
                typeface = androidx.core.content.res.ResourcesCompat.getFont(b.root.context, R.font.poppins_semi_bold)
                val padH = (8 * resources.displayMetrics.density).toInt()
                val padV = (3 * resources.displayMetrics.density).toInt()
                setPadding(padH, padV, padH, padV)
                setSingleLine(true)
                alpha = 0.8f
            }
            // "+N": a tap on the tag row shows every tag (wrapped); again hides them.
            // Only while tags are hidden or shown, so a tap on a row that fits still plays.
            val tagsKey = keyOf(entry)
            b.sourceTags.expanded = tagsKey in tagsExpanded
            b.sourceTags.setOnClickListener {
                if (tagsKey in tagsExpanded) tagsExpanded.remove(tagsKey) else tagsExpanded.add(tagsKey)
                b.sourceTags.expanded = tagsKey in tagsExpanded
            }
            b.sourceTags.post {
                b.sourceTags.isClickable = b.sourceTags.expanded || b.sourceTags.hasHidden
            }

            val size = viewModel.meta.firstOrNull { it.icon == SourceMetaIcon.SIZE }?.text
            b.sourceSize.isVisible = !size.isNullOrBlank()
            b.sourceSize.text = size

            val subtitles = extractor.subtitles
            b.sourceSub.isVisible = subtitles.isNotEmpty()
            rowActions.setupRowSubtitleButton(b.sourceSub, subtitles)
            b.sourceDownload.isVisible = isDownloadMenu == true
            rowActions.setupRowDownloadButton(b.sourceDownload, ref.video, subtitles)

            bindExpand(b.sourceExpand, b.sourceDetails, entry) {
                val qualityText = extractor.server.name
                val data = EditotsuInternalData.of(extractor.server.video)
                val fields = SourceRowClassifier.parseRelease(qualityText, data = data)
                val tags = viewModel.pills.joinToString(" · ") { it.text }
                (CompactDetails.lines(
                    group = fields.releaseGroup,
                    tracker = viewModel.tracker ?: fields.indexer ?: fields.tracker,
                    fileName = data?.fileName ?: CompactDetails.fileLine(qualityText),
                    rawName = data?.torrentName ?: SourceRowClassifier.extractReleaseName(qualityText),
                    transport = entry.row.transport,
                ) + listOfNotNull(tags.takeIf { it.isNotBlank() }?.let { "Tags" to it }) +
                    entry.others.sortedByDescending { it.resolution ?: -1 }.mapNotNull { o ->
                        val oe = shown.getOrNull(o.ref.extractor) ?: return@mapNotNull null
                        val name = EditotsuInternalData.of(oe.server.video)?.torrentName
                            ?: SourceRowClassifier.extractReleaseName(oe.server.name)
                        (ResolutionLabel.label(o.resolution) ?: "Other") to name
                    })
                    .joinToString("\n") { (label, value) -> "$label: $value" }
            }

            b.sourceCard.setSafeOnClickListener {
                rowActions.onRowClicked(ref.video) { b.sourceDownload.performClick() }
            }
            b.sourceCard.setOnLongClickListener { rowActions.onRowLongClicked(ref.video) }
        }

        /** One small button per other quality ("720p · 640 MB · 40 seeds"), after the "Also" label. */
        private fun bindOtherQualities(
            row: View,
            container: com.google.android.flexbox.FlexboxLayout,
            name: String,
            others: List<PickerRow>,
        ) {
            container.removeAllViews()
            row.isVisible = others.isNotEmpty()
            if (others.isEmpty()) return
            others.sortedByDescending { it.resolution ?: -1 }.forEach { q ->
                val vm = shownViews[q.ref]
                val seeds = SeederHealth.parse(vm?.meta?.firstOrNull { it.icon == SourceMetaIcon.SEEDERS }?.text)
                val size = vm?.meta?.firstOrNull { it.icon == SourceMetaIcon.SIZE }?.text
                val label = listOfNotNull(
                    ResolutionLabel.label(q.resolution) ?: q.transport ?: "?",
                    size,
                    seeds?.let { resources.getQuantityString(R.plurals.picker_seeds, it, it) },
                ).joinToString(" · ")
                container.addView(qualityButton(container, name, q.ref, label, filled = false, compact = true))
            }
        }

        private fun makePillTextView(
            context: android.content.Context,
            pill: SourceRowPill,
        ): android.widget.TextView {
            val density = context.resources.displayMetrics.density
            val tv = android.widget.TextView(context)
            tv.text = pill.text
            tv.setTextColor(pillTextColor(pill.kind))
            tv.setBackgroundResource(pillBackground(pill.kind))
            val padH = (9 * density).toInt()
            val pillHeight = (22 * density).toInt()
            tv.setPadding(padH, 0, padH, 0)
            tv.minHeight = pillHeight
            tv.height = pillHeight
            tv.gravity = android.view.Gravity.CENTER
            tv.includeFontPadding = false
            tv.textSize = 11f
            tv.typeface = androidx.core.content.res.ResourcesCompat.getFont(context, R.font.poppins_semi_bold)
            tv.maxLines = 1
            tv.setSingleLine(true)
            return tv
        }

        private fun pillBackground(kind: SourcePillKind): Int = when (kind) {
            SourcePillKind.QUALITY -> R.drawable.pill_quality
            SourcePillKind.CODEC -> R.drawable.pill_codec
            SourcePillKind.BIT_DEPTH -> R.drawable.pill_bit_depth
            SourcePillKind.AUDIO_FMT -> R.drawable.pill_audio
            SourcePillKind.SUB_LANG -> R.drawable.pill_sub
            SourcePillKind.AUDIO_MODE -> R.drawable.pill_audio_mode
            SourcePillKind.HDR -> R.drawable.pill_hdr
            SourcePillKind.HDR10 -> R.drawable.pill_hdr10
            SourcePillKind.HDR10_PLUS -> R.drawable.pill_hdr10_plus
            SourcePillKind.DOLBY_VISION -> R.drawable.pill_dolby_vision
            SourcePillKind.BATCH -> R.drawable.pill_batch
            SourcePillKind.CENSOR -> R.drawable.pill_audio_mode
            SourcePillKind.REVISION -> R.drawable.pill_batch
            SourcePillKind.SERVICE -> R.drawable.pill_bit_depth
        }

        private fun pillTextColor(kind: SourcePillKind): Int {
            val context = ani.dantotsu.currContext() ?: return 0
            val attr = when (kind) {
                SourcePillKind.QUALITY -> com.google.android.material.R.attr.colorOnPrimary
                SourcePillKind.CODEC -> com.google.android.material.R.attr.colorOnSurfaceVariant
                SourcePillKind.BIT_DEPTH -> com.google.android.material.R.attr.colorOnSurfaceVariant
                SourcePillKind.AUDIO_FMT -> com.google.android.material.R.attr.colorOnSurfaceVariant
                SourcePillKind.SUB_LANG -> com.google.android.material.R.attr.colorOnTertiaryContainer
                SourcePillKind.AUDIO_MODE -> com.google.android.material.R.attr.colorOnSecondaryContainer
                SourcePillKind.HDR -> com.google.android.material.R.attr.colorOnTertiaryContainer
                SourcePillKind.HDR10 -> com.google.android.material.R.attr.colorOnTertiaryContainer
                SourcePillKind.HDR10_PLUS -> com.google.android.material.R.attr.colorOnTertiaryContainer
                SourcePillKind.DOLBY_VISION -> com.google.android.material.R.attr.colorOnTertiaryContainer
                SourcePillKind.BATCH -> com.google.android.material.R.attr.colorOnSecondaryContainer
                SourcePillKind.CENSOR -> com.google.android.material.R.attr.colorOnSecondaryContainer
                SourcePillKind.REVISION -> com.google.android.material.R.attr.colorOnSecondaryContainer
                SourcePillKind.SERVICE -> com.google.android.material.R.attr.colorOnSurfaceVariant
            }
            val typedValue = android.util.TypedValue()
            val resolved = context.theme.resolveAttribute(attr, typedValue, true)
            return if (resolved) typedValue.data else 0
        }

        private inner class StreamHolder(val binding: ItemSourceStreamBinding) :
            RecyclerView.ViewHolder(binding.root)

        private inner class ReleaseHolder(val binding: ItemSourceReleaseBinding) :
            RecyclerView.ViewHolder(binding.root)
    }

    /**
     * Per-extractor actions: selection transaction, subtitle download,
     * download flow and long-press. This is the previous per-server
     * adapter's code, kept as it was; only the RecyclerView parts left.
     */
    private inner class RowActions(
        private val extractor: VideoExtractor,
        private val onEpisodeDownloadHandler: EpisodeDownloadHandler?,
    ) {
        fun setupRowSubtitleButton(
            button: android.widget.ImageButton,
            subtitles: List<Subtitle>,
        ) {
            button.setOnClickListener {
                if (subtitles.isNotEmpty()) {
            val subtitleNames = subtitles.map { it.language }
            var subtitleToDownload: Subtitle? = null
            val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
            val epNumber = currentEp?.number ?: media?.anime?.selectedEpisode ?: "1"
            (activity ?: currActivity())?.customAlertDialog()?.apply {
                setTitle(R.string.download_subtitle)
                singleChoiceItems(subtitleNames.toTypedArray(),  dismissOnSelect = false) { which ->
                    subtitleToDownload = subtitles[which]
                }
                setPosButton(R.string.download) {
                    scope.launch(Dispatchers.IO) {
                        if (subtitleToDownload != null) {
                            SubtitleDownloader.downloadSubtitle(
                                context ?: currContext() ?: return@launch,
                                subtitleToDownload.file.url,
                                DownloadedType(
                                    media!!.mainName(),
                                    epNumber,
                                    MediaType.ANIME
                                )
                            )
                        }
                    }
                }
                setNegButton(R.string.cancel) {}
            }?.show()
                } else {
            snackString(R.string.no_subtitles_available)
                }
            }
        }

        fun setupRowDownloadButton(
            button: android.widget.ImageButton,
            position: Int,
            subtitles: List<Subtitle>,
        ) {
            button.setSafeOnClickListener { startDownload(position, subtitles) }
        }

        /** Download flow for one video; the old button body, callable from a quality button. */
        fun startDownload(position: Int, subtitles: List<Subtitle>) {
            run startDownload@{
                val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
                val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
                if (currentEp != null) {
            currentEp.selectedExtractor = extractor.server.name
            currentEp.selectedVideo = position
                }
                if (epKey != null) {
            media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
            media?.anime?.episodes?.get(epKey)?.selectedVideo = position
                }
                if ((PrefManager.getVal(PrefName.DownloadManager) as Int) != 0) {
            val act = activity ?: currActivity()
            if (act != null && currentEp != null) {
                download(
                    act,
                    currentEp,
                    media!!.userPreferredName
                )
            }
                }
                else {
            val ep = currentEp ?: return@startDownload
            val selectedVideo =
                if (extractor.videos.size > ep.selectedVideo) extractor.videos[ep.selectedVideo] else extractor.videos.getOrNull(0)
            val downloadAddonManager: DownloadAddonManager = Injekt.get()
            if (!downloadAddonManager.isAvailable()) {
                val context = context ?: currContext()
                context?.customAlertDialog()?.apply {
                    setTitle(R.string.download_addon_not_installed)
                    setMessage(R.string.would_you_like_to_install)
                    setPosButton(R.string.yes) {
                        ContextCompat.startActivity(
                            context,
                            SettingsGroupActivity.sources(context),
                            null
                        )
                    }
                    setNegButton(R.string.no) {
                        return@setNegButton
                    }
                    show()
                }
                dismissAllowingStateLoss()
                return@startDownload
            }
            selectedVideo?.file?.url?.let { url ->
                if (ani.dantotsu.torrent.TorrentLinks.isTorrentSource(url)) {
                    val torrentManager = Injekt.get<TorrentServerManager>()
                    if (!torrentManager.isAvailable()) {
                        toast(R.string.torrent_addon_not_available)
                        return@startDownload
                    }
                }
            }

            val subtitleNames = subtitles.map { it.language }
            var selectedSubtitles: MutableList<String> = mutableListOf()
            var selectedAudioTracks: MutableList<String> = mutableListOf()

            val currContext = currContext() ?: requireContext()

            fun go(){
                onEpisodeDownloadHandler?.onFinishingUserSelection(extractor.server.name, selectedSubtitles, selectedAudioTracks)
            }

            fun checkAudioTracks() {
                val audioTracks = extractor.audioTracks.map { it.lang }
                if (audioTracks.isNotEmpty()) {
                    val audioNamesArray = audioTracks.toTypedArray()
                    val checkedItems = BooleanArray(audioNamesArray.size) { false }

                    currContext.customAlertDialog().apply { // ToTest
                        setTitle(R.string.download_audio_tracks)
                        multiChoiceItems(audioNamesArray, checkedItems) {
                            it.forEachIndexed { index, isChecked ->
                                val audioName = extractor.audioTracks[index].lang
                                if (isChecked) {
                                    if (!selectedAudioTracks.contains(audioName)) selectedAudioTracks.add(audioName)
                                } else {
                                    selectedAudioTracks.remove(audioName)
                                }
                            }
                        }
                        setPosButton(R.string.download) {
                            go()
                        }
                        setNegButton(R.string.skip) {
                            selectedAudioTracks = mutableListOf()
                            go()
                        }
                        setNeutralButton(R.string.cancel) {
                            selectedAudioTracks = mutableListOf()
                        }
                        show()
                    }
                } else {
                    go()
                }
            }
            if (subtitles.isNotEmpty()) { // ToTest
                val subtitleNamesArray = subtitleNames.toTypedArray()
                val checkedItems = BooleanArray(subtitleNamesArray.size) { index ->
                    val name = subtitleNamesArray[index]
                    val isDefaultMatch = name.contains("English", true) || name.contains("en", true) || (subtitles.size == 1)
                    if (isDefaultMatch) {
                        selectedSubtitles.add(subtitles[index].language)
                    }
                    isDefaultMatch
                }

                currContext.customAlertDialog().apply {
                    setTitle(R.string.download_subtitle)
                    multiChoiceItems(subtitleNamesArray, checkedItems) {
                        it.forEachIndexed { index, isChecked ->
                            val subtitleName = subtitles[index].language
                            if (isChecked) {
                                if (!selectedSubtitles.contains(subtitleName)) selectedSubtitles.add(subtitleName)
                            } else {
                                selectedSubtitles.remove(subtitleName)
                            }
                        }
                    }
                    setPosButton(R.string.download) {
                        checkAudioTracks()
                    }
                    setNegButton(R.string.skip) {
                        selectedSubtitles = mutableListOf()
                        checkAudioTracks()
                    }
                    setNeutralButton(R.string.cancel) {
                        selectedSubtitles = mutableListOf()
                    }
                    show()
                }
            } else {
                checkAudioTracks()
            }
                }
            }
        }

        fun onRowClicked(
            position: Int,
            downloadClick: () -> Unit,
        ) {
            if (isDownloadMenu == true) {
                downloadClick()
                return
            }
            tryWith(true) {
                val currentEp = media?.anime?.episodes?.getEpisode(media?.anime?.selectedEpisode) ?: episode
                val epKey = media?.anime?.episodes?.getEpisodeKey(media?.anime?.selectedEpisode) ?: media?.anime?.selectedEpisode
                if (currentEp != null) {
                    currentEp.selectedExtractor = extractor.server.name
                    currentEp.selectedVideo = position
                }
                if (epKey != null) {
                    media?.anime?.episodes?.get(epKey)?.selectedExtractor = extractor.server.name
                    media?.anime?.episodes?.get(epKey)?.selectedVideo = position
                }
                if (makeDefault) {
                    media!!.selected!!.server = extractor.server.name
                    media!!.selected!!.video = position
                    model.saveSelected(media!!.id, media!!.selected!!)
                    val provider = StableCandidateBuilder.providerOf(extractor.server)
                    val exact = StableCandidateBuilder.exactKey(provider, extractor.server)
                    val candidate = StableCandidateBuilder.familyCandidate(extractor.server)
                    // Exact slot is CURRENT-candidate identity:
                    // OFF leaves it alone, ON writes the
                    // current key, ON with an unkeyable
                    // candidate clears a stale previous key.
                    when (RememberedSelectionPolicy.exactSlotAction(
                        makeDefault, exact,
                    )) {
                        RememberedSelectionPolicy.ExactSlotAction.WRITE ->
                            SelectedKeyStore.save(media!!.id, exact)
                        RememberedSelectionPolicy.ExactSlotAction.CLEAR ->
                            SelectedKeyStore.save(media!!.id, null)
                        RememberedSelectionPolicy.ExactSlotAction.NO_CHANGE -> Unit
                    }
                    // Family slot is independent of the exact
                    // slot: REPLACE on a confident new
                    // family, PRESERVE (leave untouched) when
                    // the pick is not confidently
                    // family-shaped, so parser uncertainty
                    // cannot silently delete the user's
                    // previous family choice.
                    when (RememberedSelectionPolicy.familySlotAction(
                        makeDefault, candidate,
                    )) {
                        RememberedSelectionPolicy.FamilySlotAction.REPLACE -> {
                            val c = candidate!!
                            SelectedFamilyStore.save(media!!.id, FamilyPayload(
                                providerPkg = c.providerPkg,
                                groupKey = c.groupKey,
                                soft = c.soft,
                            ))
                        }
                        RememberedSelectionPolicy.FamilySlotAction.PRESERVE,
                        RememberedSelectionPolicy.FamilySlotAction.NO_CHANGE,
                        -> Unit
                    }
                }
                Log.d("AnimeDownloader", "Should start the player")
                startPlayer(media!!)
            }
        }

        /**
         * Row long-click (copy link / open externally) shared by the
         * full release card and the inline stream card. Moved verbatim
         * from [UrlViewHolder.init]; behavior is identical.
         */
        fun onRowLongClicked(position: Int): Boolean {
            val video = extractor.videos[position]
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(Uri.parse(video.file.url), "video/*")
            }
            copyToClipboard(video.file.url, true)
            dismissAllowingStateLoss()
            startActivity(Intent.createChooser(intent, "Open Video in :"))
            return true
        }
    }

    /** "autoplay: ..." in logcat, tag EditotsuAutoplay: why the dialog auto-played or showed the list */
    private fun autoplayLog(msg: String) {
        Log.i("EditotsuAutoplay", "autoplay: $msg")
        Logger.log("autoplay: $msg")
    }

    companion object {
        private const val TAG_SOURCE_FILTERS = "picker_source_filters"
        private const val SHEET_MOTION_MS = 250L
        private val sheetInterpolator by lazy { PathInterpolator(0.2f, 0f, 0f, 1f) }

        fun newInstance(
            server: String? = null,
            la: Boolean = true,
            prev: String? = null,
            isDownload: Boolean,
            episodes: ArrayList<String>,
            forcePicker: Boolean = false,
        ): SelectorDialogFragment =
            SelectorDialogFragment().apply {
                arguments = Bundle().apply {
                    putString("server", server)
                    putBoolean("launch", la)
                    putString("prev", prev)
                    putBoolean("isDownload", isDownload)
                    putStringArrayList("episodes", episodes)
                    putBoolean("picker", forcePicker)
                }
            }
    }

    override fun onSaveInstanceState(outState: Bundle) {}

    override fun onDismiss(dialog: DialogInterface) {
        if (launch == false) {
            activity?.hideSystemBars()
            model.epChanged.postValue(true)
            if (prevEpisode != null) {
                media?.anime?.selectedEpisode = prevEpisode
                model.setEpisode(media?.anime?.episodes?.get(prevEpisode) ?: return, "prevEp")
            }
        }
        super.onDismiss(dialog)
    }

    override fun onDestroyView() {
        rebuildHandler.removeCallbacksAndMessages(null)
        backCallback = null
        activeAdapter = null
        super.onDestroyView()
        _binding = null
    }
}
