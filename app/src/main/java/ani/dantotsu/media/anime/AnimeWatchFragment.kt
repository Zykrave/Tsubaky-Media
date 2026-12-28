package ani.dantotsu.media.anime

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.cardview.widget.CardView
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.addons.download.DownloadAddonManager
import ani.dantotsu.databinding.FragmentMediaSourceBinding
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.DownloadsManager.Companion.getSubDirectory
import ani.dantotsu.download.anime.AnimeDownloader
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.findValidName
import ani.dantotsu.dp
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.MediaType
import ani.dantotsu.navBarHeight
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.notifications.subscription.SubscriptionHelper.Companion.saveSubscription
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.AnimeParser
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.setBaseline
import ani.dantotsu.setNavigationTheme
import ani.dantotsu.toPx
import ani.dantotsu.settings.extensionprefs.AnimeSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.sourceChoiceLabels
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import ani.dantotsu.util.StoragePermissions.Companion.accessAlertDialog
import ani.dantotsu.util.StoragePermissions.Companion.hasDirAccess
import ani.dantotsu.util.customAlertDialog
import com.anggrayudi.storage.file.extension
import com.google.android.material.appbar.AppBarLayout
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

class AnimeWatchFragment : Fragment(), AnimeWatchAdapter.ScanlatorSelectionListener, ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        _binding?.mediaSourceRecycler?.let { ani.dantotsu.others.scrollToTop(it) }
    }
    private var _binding: FragmentMediaSourceBinding? = null
    private val binding get() = _binding!!
    private val model: MediaDetailsViewModel by activityViewModels()

    private lateinit var media: Media

    private var start = 0
    private var end: Int? = null
    private var style: Int? = null
    private var reverse = false

    private lateinit var headerAdapter: AnimeWatchAdapter
    private lateinit var episodeAdapter: EpisodeAdapter
    private var selectionBackCallback: androidx.activity.OnBackPressedCallback? = null

    val downloadManager = Injekt.get<DownloadsManager>()

    var screenWidth = 0f
    private var progress = View.VISIBLE

    var continueEp: Boolean = false
    var loaded = false

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        _binding = FragmentMediaSourceBinding.inflate(inflater, container, false)
        return _binding?.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val intentFilter = IntentFilter().apply {
            addAction(ACTION_DOWNLOAD_STARTED)
            addAction(ACTION_DOWNLOAD_FINISHED)
            addAction(ACTION_DOWNLOAD_FAILED)
            addAction(ACTION_DOWNLOAD_PROGRESS)
        }

        ContextCompat.registerReceiver(
            requireContext(),
            downloadStatusReceiver,
            intentFilter,
            ContextCompat.RECEIVER_EXPORTED
        )


        binding.mediaSourceRecycler.updatePadding(bottom = binding.mediaSourceRecycler.paddingBottom + navBarHeight)
        screenWidth = resources.displayMetrics.widthPixels.dp

        var maxGridSize = (screenWidth / 100f).roundToInt()
        maxGridSize = max(4, maxGridSize - (maxGridSize % 2))

        val gridLayoutManager = GridLayoutManager(requireContext(), maxGridSize)

        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val style = episodeAdapter.getItemViewType(position)

                return when (position) {
                    0 -> maxGridSize
                    else -> when (style) {
                        0 -> maxGridSize
                        1 -> 2
                        2 -> 1
                        else -> maxGridSize
                    }
                }
            }
        }

        binding.mediaSourceRecycler.layoutManager = gridLayoutManager

        binding.mediaSourceSwipeRefresh.apply {
            holdWhileRefreshing = true
            setOnRefreshListener {
                if (!this@AnimeWatchFragment::media.isInitialized) {
                    isRefreshing = false
                    return@setOnRefreshListener
                }
                lifecycleScope.launch(Dispatchers.IO) {
                    val offline = !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)
                    val isLocal = model.watchSources?.list?.getOrNull(media.selected!!.sourceIndex)?.name == "Local"
                    if (!offline && !isLocal) {
                        // Episode metadata (Kitsu, Anify, Jikan) fills in when it arrives;
                        // the extension's episode list never waits for it.
                        launch { model.loadKitsuEpisodes(media) }
                        launch { model.loadAnifyEpisodes(media) }
                        launch { model.loadFillerEpisodes(media) }
                    }
                    model.loadEpisodes(media, media.selected!!.sourceIndex, invalidate = true)
                    withContext(Dispatchers.Main) {
                        binding.mediaSourceSwipeRefresh.isRefreshing = false
                    }
                }
            }
        }

        binding.ScrollTop.setOnClickListener {
            binding.mediaSourceRecycler.scrollToPosition(10)
            binding.mediaSourceRecycler.smoothScrollToPosition(0)
        }
        binding.mediaSourceRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)

                val position = gridLayoutManager.findFirstVisibleItemPosition()
                if (position > 2) {
                    binding.ScrollTop.translationY = -(navBarHeight + 12.toPx).toFloat()
                    binding.ScrollTop.visibility = View.VISIBLE
                } else {
                    binding.ScrollTop.visibility = View.GONE
                }
                if (this@AnimeWatchFragment::episodeAdapter.isInitialized) {
                    val lastVisible = gridLayoutManager.findLastVisibleItemPosition()
                    if (lastVisible >= 1) {
                        // Subtract 1 for headerAdapter in ConcatAdapter(headerAdapter, episodeAdapter)
                        episodeAdapter.preloadAhead(lastVisible - 1)
                    }
                }
            }
        })
        model.scrolledToTop.observe(viewLifecycleOwner) {
            if (it) binding.mediaSourceRecycler.scrollToPosition(0)
        }

        continueEp = model.continueMedia ?: false
        model.getMedia().observe(viewLifecycleOwner) {
            if (it != null) {
                if (this::media.isInitialized) {
                    if (it.anime != null) {
                        if (it.anime?.episodes == null) it.anime?.episodes = media.anime?.episodes
                        if (it.anime?.fillerEpisodes == null) it.anime?.fillerEpisodes = media.anime?.fillerEpisodes
                        if (it.anime?.kitsuEpisodes == null) it.anime?.kitsuEpisodes = media.anime?.kitsuEpisodes
                        if (it.anime?.anifyEpisodes == null) it.anime?.anifyEpisodes = media.anime?.anifyEpisodes
                    }
                }
                media = it
                media.selected = model.loadSelected(media)
                if (media.format == "LOCAL") {
                    val localSourceIndex = AnimeSources.list.indexOfFirst { parser -> parser.name == "Local" }
                        .takeIf { parserIndex -> parserIndex >= 0 } ?: 0
                    media.selected!!.sourceIndex = localSourceIndex
                }

                subscribed =
                    SubscriptionHelper.isSubscribedOn(media.id, currentSourceName())

                style = media.selected!!.recyclerStyle
                reverse = media.selected!!.recyclerReversed

                progress = View.GONE
                binding.mediaInfoProgressBar.visibility = progress

                if (!loaded) {
                    model.watchSources = if (media.isAdult) HAnimeSources else AnimeSources

                    val offlineMode =
                        model.watchSources!!.isDownloadedSource(media.selected!!.sourceIndex)

                    headerAdapter = AnimeWatchAdapter(it, this, model.watchSources!!)
                    headerAdapter.scanlatorSelectionListener = this
                    episodeAdapter =
                        EpisodeAdapter(
                            style ?: PrefManager.getVal(PrefName.AnimeDefaultView),
                            media,
                            this,
                            offlineMode = offlineMode
                        )
                    setupEpisodeSelectionBar()

                    binding.mediaSourceRecycler.adapter =
                        ConcatAdapter(headerAdapter, episodeAdapter)

                    lifecycleScope.launch(Dispatchers.IO) {
                        val offline =
                            !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)
                        val isLocal = model.watchSources!!.list.getOrNull(media.selected!!.sourceIndex)?.name == "Local"
                        if (offline && !isLocal) {
                            media.selected!!.sourceIndex = model.watchSources!!.list.lastIndex
                        } else if (!offline && !isLocal) {
                            launch { model.loadKitsuEpisodes(media) }
                            launch { model.loadAnifyEpisodes(media) }
                            launch { model.loadFillerEpisodes(media) }
                        }
                        model.loadEpisodes(media, media.selected!!.sourceIndex)
                    }
                    loaded = true
                } else {
                    reload()
                }
            }
        }
        model.getKitsuEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.kitsuEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }

        model.getFillerEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.fillerEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }
        model.getAnifyEpisodes().observe(viewLifecycleOwner) { i ->
            if (i != null) {
                if (this::media.isInitialized) {
                    media.anime?.anifyEpisodes = i
                    media.selected?.sourceIndex?.let { model.remergeEpisodeMetadata(it) }
                }
            }
        }

        model.getEpisodes().observe(viewLifecycleOwner) { loadedEpisodes ->
            if (loadedEpisodes != null) {
                val episodes = loadedEpisodes[media.selected!!.sourceIndex]
                if (episodes != null) {
                    val fillerMap = media.anime?.fillerEpisodes
                        ?: model.getFillerEpisodes().value?.also { media.anime?.fillerEpisodes = it }
                        ?: media.idMAL?.let { ani.dantotsu.others.Jikan.getCachedEpisodes(it) }
                            ?.also { media.anime?.fillerEpisodes = it }
                    val kitsuMap = media.anime?.kitsuEpisodes
                        ?: model.getKitsuEpisodes().value?.also { media.anime?.kitsuEpisodes = it }
                    val anifyMap = media.anime?.anifyEpisodes
                        ?: model.getAnifyEpisodes().value?.also { media.anime?.anifyEpisodes = it }
                    val metadataPriority = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource)
                    episodes.forEach { (i, episode) ->
                        val epNum = episode.number
                        // 1. Jikan (Lowest for metadata, primary source for filler flag)
                        if (fillerMap != null) {
                            val fillerEp = fillerMap[epNum]
                                ?: fillerMap.getEpisode(epNum)
                            if (fillerEp != null) {
                                episode.filler = episode.filler || fillerEp.filler
                                episode.date = fillerEp.date ?: episode.date
                            }
                        }

                        val applyKitsu = {
                            if (kitsuMap != null) {
                                val kitsuEp = kitsuMap[epNum]
                                    ?: kitsuMap.getEpisode(epNum)
                                if (kitsuEp != null) {
                                    episode.desc = kitsuEp.desc ?: episode.desc
                                    episode.thumb = kitsuEp.thumb ?: episode.thumb
                                }
                            }
                        }

                        val applyAniZip = {
                            if (anifyMap != null) {
                                val anifyEp = anifyMap[epNum]
                                    ?: anifyMap.getEpisode(epNum)
                                if (anifyEp != null) {
                                    episode.desc = anifyEp.desc ?: episode.desc
                                    episode.thumb = anifyEp.thumb ?: episode.thumb
                                    episode.rating = anifyEp.extra?.get("rating") ?: episode.rating
                                    val airDate = anifyEp.extra?.get("airDate")
                                    if (!airDate.isNullOrBlank()) {
                                        episode.date = airDate.substringBefore("T")
                                    }
                                }
                            }
                        }

                        if (metadataPriority == 0) {
                            applyAniZip()
                            applyKitsu()
                        } else {
                            applyKitsu()
                            applyAniZip()
                        }

                        // Title fallback order: AniZip English -> Kitsu -> Jikan/MAL -> "Episode X"
                        episode.title = EpisodeTitles.fromMetadata(media.anime, epNum)
                            ?: EpisodeTitles.fallback(i, episode)
                    }
                    // the picker may have loaded streams into the cached episodes
                    ani.dantotsu.media.anime.selector.EpisodeStreamCarryOver.carryAll(media.anime?.episodes, episodes)
                    media.anime?.episodes = episodes
                    val scanlatorOptions = getScanlators(episodes)
                    if (scanlatorOptions.size > 1) {
                        headerAdapter.hiddenScanlators =
                            media.selected!!.scanlators?.toMutableList() ?: mutableListOf()
                    } else {
                        headerAdapter.hiddenScanlators.clear()
                    }
                    headerAdapter.options = scanlatorOptions
                    updateEpisodes()
                }
            }
        }
    }

    override fun onScanlatorsSelected() {
        updateEpisodes()
    }

    fun onScanlatorChange(list: List<String>) {
        val selected = model.loadSelected(media)
        selected.scanlators = list
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    private fun getScanlators(epMap: Map<String, Episode>?): List<String> {
        if (epMap == null) return emptyList()
        val nonSeasonRegex = Regex("^(sub|dub|raw|unknown|default|subbed|dubbed|s-sub|softsub)$", RegexOption.IGNORE_CASE)
        val scanlators = mutableListOf<String>()
        for (episode in epMap.values) {
            val scan = episode.sEpisode?.scanlator?.trim()
            if (!scan.isNullOrBlank() && !nonSeasonRegex.matches(scan)) {
                scanlators.add(scan)
            }
        }
        return scanlators.distinct()
    }

    private fun updateEpisodes() {
        val loadedEpisodes = model.getEpisodes().value
        if (loadedEpisodes != null) {
            val episodes = loadedEpisodes[media.selected!!.sourceIndex]
            if (episodes != null) {
                val filteredEpisodes = if (headerAdapter.options.size > 1 && headerAdapter.hiddenScanlators.isNotEmpty()) {
                    val visibleOptions = headerAdapter.options.filterNot { it in headerAdapter.hiddenScanlators }.toSet()
                    episodes.filter { (_, episode) ->
                        episode.sEpisode?.scanlator?.trim() in visibleOptions
                    }
                } else {
                    episodes
                }
                media.anime?.episodes = filteredEpisodes.toMutableMap()

                val total = filteredEpisodes.size
                start = 0
                end = null
                val buckets = ani.dantotsu.util.PaginationChipHelper.computeBuckets(total)
                headerAdapter.clearChips()
                if (buckets.isNotEmpty()) {
                    val arr = filteredEpisodes.keys.toTypedArray()
                    val position = MathUtils.clamp(media.selected!!.chip, 0, buckets.lastIndex)
                    val range = buckets[position]
                    start = range.first
                    end = range.last
                    headerAdapter.updateChips(buckets, arr, position)
                }
                headerAdapter.subscribeButton(true)
                reload()
                maybeOpenPendingPicker(filteredEpisodes)
            }
        }
    }

    private fun maybeOpenPendingPicker(episodes: Map<String, Episode>) {
        if (!model.pendingPickerOpen) return
        model.pendingPickerOpen = false
        val requested = model.pendingPickerEpisode
        val forcePicker = model.pendingForcePicker
        model.pendingPickerEpisode = null
        model.pendingForcePicker = false
        if (episodes.isEmpty() || !isAdded) return
        val fm = requireActivity().supportFragmentManager
        if (fm.isStateSaved || fm.isDestroyed) return

        val targetKey = requested?.let { episodes.getEpisodeKey(it) }
            ?: headerAdapter.continueEpisodeKey?.takeIf { it in episodes }
            ?: ani.dantotsu.home.OneTapPlayCoordinator.pickTarget(
                episodes = episodes,
                mediaId = media.id,
                userProgress = media.userProgress,
                currentEpKey = PrefManager.getNullableCustomVal(
                    "${media.id}_current_ep",
                    null,
                    String::class.java,
                ),
                watchPercentage = PrefManager.getVal(PrefName.WatchPercentage),
            )?.key
            ?: return

        model.continueMedia = false
        model.saveSelected(media.id, media.selected!!, media)
        model.onEpisodeClick(
            media = media,
            i = targetKey,
            manager = fm,
            forcePicker = forcePicker,
        )
    }

    //implement Multi download
    fun multiDownload(episodeNumber: String? = null, n: Int) {
        val selected = media.userProgress
        val episodes = media.anime?.episodes?.values?.toList()

        val progressEpisodeIndex =
            if(episodeNumber == null){
                (episodes?.indexOfFirst {
                    MediaNameAdapter.findEpisodeNumber(it.number)?.toInt() == selected
                } ?: 0) + 1
            }
            else{
                (episodes?.indexOfFirst {
                    it.number == episodeNumber
                } ?: 0)
            }

        if (progressEpisodeIndex < 0 || n < 1 || episodes == null) return

        val endIndex = minOf(progressEpisodeIndex + n, episodes.size)

        val listOfEpisodesToDownload = episodes.subList(progressEpisodeIndex, endIndex)

        val episodesToDownload: ArrayList<String> = arrayListOf()
        listOfEpisodesToDownload.forEach {
            episodesToDownload.add(it.number)
        }

        onAnimeEpisodesDownload(episodesToDownload)
    }

    fun multiDelete(episodeNumber: String? = null, n: Int){
        val episodes = media.anime?.episodes?.values?.toList()
        val progressEpisodeIndex = episodes?.indexOfFirst { it.number == episodeNumber } ?: 0

        if (progressEpisodeIndex < 0 || n < 1 || episodes == null) return

        val endIndex = minOf(progressEpisodeIndex + n, episodes.size)

        val episodesToDelete = episodes.subList(progressEpisodeIndex, endIndex)

        for (episode in episodesToDelete) {
            onAnimeEpisodeRemoveDownloadClick(episode.number)
        }
    }

    fun enterEpisodeSelectionMode() {
        if (!this::episodeAdapter.isInitialized || episodeAdapter.arr.isEmpty()) return
        episodeAdapter.enterSelectionMode()
    }

    fun toggleEpisodeSelectionMode() {
        if (!this::episodeAdapter.isInitialized || episodeAdapter.arr.isEmpty()) return
        if (episodeAdapter.isSelectionMode) {
            episodeAdapter.exitSelectionMode()
        } else {
            episodeAdapter.enterSelectionMode()
        }
    }

    fun enterEpisodeSelectionModeAndSelectAll() {
        if (!this::episodeAdapter.isInitialized || episodeAdapter.arr.isEmpty()) return
        episodeAdapter.enterSelectionMode()
        if (!episodeAdapter.isAllSelected()) {
            episodeAdapter.toggleSelectAll()
        }
    }

    private fun setFloatingNavBarVisible(visible: Boolean) {
        val detailsActivity = activity as? MediaDetailsActivity ?: return
        if (detailsActivity.binding.mediaBottomBar.visibility != if (visible) View.VISIBLE else View.GONE) {
            detailsActivity.binding.mediaBottomBar.isVisible = visible
        }
    }

    private fun setupEpisodeSelectionBar() {
        val bar = binding.episodeSelectionBar
        bar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight + 12.toPx
        }
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(bar) { view, insets ->
            val navBottom = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars()).bottom
            val effectiveBottom = if (navBottom > 0) navBottom else navBarHeight
            view.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = effectiveBottom + 12.toPx
            }
            insets
        }
        androidx.core.view.ViewCompat.requestApplyInsets(bar)

        val callback = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (this@AnimeWatchFragment::episodeAdapter.isInitialized && episodeAdapter.isSelectionMode) {
                    episodeAdapter.exitSelectionMode()
                }
            }
        }
        selectionBackCallback = callback
        requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, callback)

        episodeAdapter.setSelectionListener { selectedCount, downloadedCount, inSelectionMode ->
            callback.isEnabled = inSelectionMode
            setFloatingNavBarVisible(!inSelectionMode)
            val b = _binding ?: return@setSelectionListener
            b.episodeSelectionBar.isVisible = inSelectionMode
            if (inSelectionMode) {
                b.ScrollTop.isVisible = false
                b.selectionCountText.text = getString(R.string.selection_count, selectedCount)
                b.selectionSelectAllBtn.setText(
                    if (episodeAdapter.isAllSelected()) R.string.deselect_all else R.string.select_all
                )
                b.selectionDownloadBtn.isEnabled = selectedCount > 0
                b.selectionRangeBtn.isEnabled = selectedCount >= 2
                b.selectionDeleteBtn.isVisible = downloadedCount > 0
                if (downloadedCount > 0) {
                    b.selectionDeleteBtn.text = getString(R.string.delete_count, downloadedCount)
                }
            }
        }

        binding.selectionCloseBtn.setOnClickListener { episodeAdapter.exitSelectionMode() }
        binding.selectionSelectAllBtn.setOnClickListener { episodeAdapter.toggleSelectAll() }
        binding.selectionRangeBtn.setOnClickListener {
            if (!episodeAdapter.selectRangeFirstToLast()) {
                toast(R.string.selection_range_hint)
            }
        }
        binding.selectionDownloadBtn.setOnClickListener {
            val selected = episodeAdapter.getSelectedEpisodesInOrder()
            if (selected.isEmpty()) return@setOnClickListener
            episodeAdapter.exitSelectionMode()
            onAnimeEpisodesDownload(selected)
        }
        binding.selectionDeleteBtn.setOnClickListener {
            val downloaded = episodeAdapter.getSelectedDownloadedEpisodes()
            if (downloaded.isEmpty()) return@setOnClickListener
            requireContext().customAlertDialog().apply {
                setTitle(R.string.delete_selected_episodes_title)
                setMessage(getString(R.string.delete_selected_episodes_message, downloaded.size))
                setPosButton(R.string.yes) {
                    episodeAdapter.exitSelectionMode()
                    downloaded.forEach { epNum -> onAnimeEpisodeRemoveDownloadClick(epNum) }
                }
                setNegButton(R.string.no)
                show()
            }
        }
    }

    fun onSourceChange(i: Int): AnimeParser {
        media.anime?.episodes = null
        reload()
        val selected = model.loadSelected(media)
        model.watchSources?.get(selected.sourceIndex)?.showUserTextListener = null
        val previousSourceIndex = selected.sourceIndex
        selected.sourceIndex = i
        selected.server = null
        model.saveSelected(media.id, selected, media)
        // The subscription keeps its own source; the bell shows whether it uses this one.
        subscribed = SubscriptionHelper.isSubscribedOn(media.id, model.watchSources?.names?.getOrNull(i))
        if (this::headerAdapter.isInitialized) headerAdapter.subscribe?.setState(subscribed)
        // A remembered release or group belongs to the old source; keeping it made the
        // new source auto-play its first row under the old name. Re-selecting the same
        // source or changing its language keeps it.
        if (ani.dantotsu.media.anime.selector.RememberedSelectionPolicy
                .clearsMemoryOnSourceChange(previousSourceIndex, i)
        ) {
            ani.dantotsu.media.anime.selector.SelectedKeyStore.save(media.id, null)
            ani.dantotsu.media.anime.selector.SelectedFamilyStore.save(media.id, null)
        }
        media.selected = selected
        return model.watchSources?.get(i)!!
    }

    fun onLangChange(i: Int) {
        val selected = model.loadSelected(media)
        selected.langIndex = i
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    fun onDubClicked(checked: Boolean) {
        val selected = model.loadSelected(media)
        model.watchSources?.get(selected.sourceIndex)?.selectDub = checked
        selected.preferDub = checked
        model.saveSelected(media.id, selected, media)
        media.selected = selected
        lifecycleScope.launch(Dispatchers.IO) {
            model.forceLoadEpisode(
                media,
                selected.sourceIndex
            )
        }
    }

    fun loadEpisodes(i: Int, invalidate: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) { model.loadEpisodes(media, i, invalidate) }
    }

    fun loadKitsuEpisodesAsync() {
        lifecycleScope.launch(Dispatchers.IO) { model.loadKitsuEpisodes(media) }
    }

    fun onIconPressed(viewType: Int, rev: Boolean) {
        style = viewType
        reverse = rev
        media.selected!!.recyclerStyle = style
        media.selected!!.recyclerReversed = reverse
        model.saveSelected(media.id, media.selected!!, media)
        reload()
    }

    fun onChipClicked(i: Int, s: Int, e: Int) {
        media.selected!!.chip = i
        start = s
        end = e
        model.saveSelected(media.id, media.selected!!, media)
        reload()
    }

    var subscribed = false

    private fun currentSourceName(): String? =
        media.selected?.sourceIndex?.let { model.watchSources?.names?.getOrNull(it) }

    fun onNotificationPressed(subscribed: Boolean, source: String) {
        this.subscribed = subscribed
        saveSubscription(media, subscribed)
        if (subscribed) {
            SubscriptionHelper.saveSource(media.id, source)
            // Only what comes after the list shown now counts as new.
            SubscriptionHelper.saveLatest(
                media.id,
                maxOf(media.anime?.episodes?.values?.maxOfOrNull { it.number.toFloatOrNull() ?: 0f } ?: 0f, media.userProgress?.toFloat() ?: 0f)
            )
            activity?.let {
                if (!ani.dantotsu.requestNotificationPermission(it)) {
                    snackString(getString(R.string.notifications_off_for_app))
                    return
                }
            }
        }
        snackString(
            if (subscribed) getString(R.string.subscribed_notification, source)
            else getString(R.string.unsubscribed_notification)
        )
    }

    fun openSettings(pkg: AnimeExtension.Installed) {
        // Per-extension Anime settings menu replaced by the single global Player settings section.
        return
    }

    @Suppress("unused")
    private fun openSettingsLegacy(pkg: AnimeExtension.Installed) {
        val changeUIVisibility: (Boolean) -> Unit = { show ->
            if (isAdded) (activity as? MediaDetailsActivity)?.setSourcePrefsVisible(!show)
        }
        val allSettings = pkg.sources.filterIsInstance<ConfigurableAnimeSource>()
        if (allSettings.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.extensions_not_configurable), Toast.LENGTH_SHORT)
                .show()
            return
        }
        val open: (ConfigurableAnimeSource) -> Unit = { source ->
            changeUIVisibility(false)
            val fragment = AnimeSourcePreferencesFragment().getInstance(source.id, pkg.name) {
                changeUIVisibility(true)
                loadEpisodes(media.selected!!.sourceIndex, true)
            }
            parentFragmentManager.beginTransaction()
                .setCustomAnimations(R.anim.slide_up, R.anim.slide_down)
                .replace(R.id.fragmentExtensionsContainer, fragment)
                .addToBackStack(null)
                .commit()
        }
        if (allSettings.size > 1) {
            ChoiceSheet.single(
                requireContext(), getString(R.string.extensions_select_source),
                sourceChoiceLabels(allSettings.map { it.name }, allSettings.map { it.lang }).map { ChoiceOption(it) },
                -1,
            ) { which -> open(allSettings[which]) }
        } else {
            open(allSettings[0])
        }
    }

    fun onEpisodeClick(i: String) {
        model.continueMedia = false
        model.saveSelected(media.id, media.selected!!, media)
        model.onEpisodeClick(media, i, requireActivity().supportFragmentManager)
    }

    fun onAnimeEpisodesDownload(episodesToDownload: ArrayList<String>) {
        // MAX MERGE M3 (upstream 3dbce385): trigger-layer Wi-Fi gate.
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
            snackString(getString(R.string.download_wifi_only_warning))
            return
        }
        activity?.let {
            if (!hasDirAccess(it)) {
                (it as MediaDetailsActivity).accessAlertDialog(it.launcher) { success ->
                    if (success) {
                        model.onEpisodeClick(
                            media =  media,
                            manager =  requireActivity().supportFragmentManager,
                            isDownload = true,
                            episodes = episodesToDownload
                        )
                    } else {
                        snackString(getString(R.string.download_permission_required))
                    }
                }
            } else {
                model.onEpisodeClick(
                    media =  media,
                    manager =  requireActivity().supportFragmentManager,
                    isDownload = true,
                    episodes = episodesToDownload
                )
            }
        }
    }

    fun onAnimeEpisodeStopDownloadClick(i: String) {
        // Idle UI immediately (not "Failed"); ignore late progress broadcasts
        AnimeDownloader.stopDownload(media.id, i)
        episodeAdapter.clearDownloadState(i)

        val cancelIntent = Intent().apply {
            action = AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD
            putExtra(
                AnimeDownloaderService.EXTRA_TASK_NAME,
                AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
            )
        }
        requireContext().sendBroadcast(cancelIntent)

        // Remove partial files from the manager
        downloadManager.removeDownload(
            DownloadedType(
                media.mainName(),
                i,
                MediaType.ANIME
            )
        ) {}
    }

    @OptIn(UnstableApi::class)
    fun onAnimeEpisodeRemoveDownloadClick(i: String) {
        downloadManager.removeDownload(
            DownloadedType(
                media.mainName(),
                i,
                MediaType.ANIME
            )
        ) {
            val taskName = AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
            PrefManager.getAnimeDownloadPreferences().edit().remove(taskName).apply()
            episodeAdapter.deleteDownload(i)
            val isDownloaded = model.watchSources?.isDownloadedSource(media.selected?.sourceIndex ?: 0) == true
            if (isDownloaded) {
                model.invalidateSource(media.selected?.sourceIndex ?: 0)
                loadEpisodes(media.selected?.sourceIndex ?: 0, true)
            }
        }
    }

    @kotlin.OptIn(DelicateCoroutinesApi::class)
    fun fixDownload(i: String) {
        toast(R.string.running_fixes)
        launchIO {
            try {
                val context = context ?: throw Exception("Context is null")
                val directory =
                    getSubDirectory(context, MediaType.ANIME, false, media.mainName(), i)
                        ?: throw Exception("Directory is null")
                val files = directory.listFiles()
                val videoFiles = files.filter { it.extension == "mp4" || it.extension == "mkv" }
                if (videoFiles.size != 1) {
                    val biggest =
                        videoFiles.filter { it.length() > 1000 }.maxByOrNull { it.length() }
                            ?: throw Exception("No video files found")
                    val newName =
                        AnimeDownloaderService.AnimeDownloadTask.getTaskName(media.mainName(), i)
                            .findValidName() + "." + biggest.extension
                    videoFiles.forEach {
                        if (it != biggest) {
                            it.delete()
                        }
                    }
                    if (newName != biggest.name) {
                        biggest.renameTo(newName)
                    }
                    toast(context.getString(R.string.success) + " (1)")
                } else {
                    val ffExtension = Injekt.get<DownloadAddonManager>().extension?.extension!!
                    val extension = ffExtension.getFileExtension()
                    val tempFile =
                        directory.createFile(extension.second, "temp.${extension.first}")
                            ?: throw Exception("Temp file is null")
                    val tempPath = ffExtension.setDownloadPath(
                        context,
                        tempFile.uri
                    )
                    val videoPath = ffExtension.getReadPath(
                        context,
                        videoFiles[0].uri
                    )

                    val id = ffExtension.customFFMpeg(
                        "1", listOf(videoPath, tempPath)
                    ) { log ->
                        Logger.log(log)
                    }
                    val timeOut = System.currentTimeMillis() + 1000 * 60 * 10
                    while (ffExtension.getState(id) != "COMPLETED") {
                        if (ffExtension.getState(id) == "FAILED") {
                            Logger.log("Failed to fix download")
                            ffExtension.getStackTrace(id)?.let {
                                Logger.log(it)
                            }
                            toast(R.string.failed_to_fix)
                            return@launchIO
                        }
                        if (System.currentTimeMillis() > timeOut) {
                            Logger.log("Failed to fix download: Timeout")
                            toast(R.string.failed_to_fix)
                            return@launchIO
                        }
                    }
                    if (ffExtension.hadError(id)) {
                        Logger.log("Failed to fix download: ${ffExtension.getStackTrace(id)}")
                        toast(R.string.failed_to_fix)
                        return@launchIO
                    }
                    val name = videoFiles[0].name
                    if (videoFiles[0].delete().not()) {
                        toast(R.string.delete_fail)
                        return@launchIO
                    }
                    tempFile.renameTo(name!!)
                    toast(context.getString(R.string.success) + " (2)")
                }
            } catch (e: Exception) {
                toast(getString(R.string.error_msg, e.message))
                Logger.log(e)
            }
        }
    }

    private val downloadStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!this@AnimeWatchFragment::episodeAdapter.isInitialized) return
            when (intent.action) {
                ACTION_DOWNLOAD_STARTED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    if (mediaId != media.id) return
                    chapterNumber?.let { episodeAdapter.startDownload(it) }
                }

                ACTION_DOWNLOAD_FINISHED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    val size = intent.getDoubleExtra("size", 0.0)
                    if (mediaId != media.id) return
                    chapterNumber?.let { episodeAdapter.addToDownloadedEpisodes(it, size) }
                }

                ACTION_DOWNLOAD_FAILED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    if (mediaId != media.id) return
                    chapterNumber?.let {
                        episodeAdapter.purgeDownload(it)
                    }
                }

                ACTION_DOWNLOAD_PROGRESS -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_EPISODE_NUMBER)
                    val progress = intent.getIntExtra("progress", 0)
                    val mediaId = intent.getIntExtra("mediaId", -1)
                    val downloadedBytes = intent.getLongExtra(EXTRA_DOWNLOADED_BYTES, -1L)
                    val estimatedTotalBytes = intent.getLongExtra(EXTRA_ESTIMATED_TOTAL_BYTES, -1L)
                    if (mediaId != media.id) return
                    chapterNumber?.let {
                        episodeAdapter.updateDownloadProgress(
                            it,
                            progress,
                            downloadedBytes,
                            estimatedTotalBytes
                        )
                    }
                }
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    private fun reload() {
        val selected = model.loadSelected(media)

        // Find latest episode for subscription
        selected.latest =
            media.anime?.episodes?.values?.maxOfOrNull { it.number.toFloatOrNull() ?: 0f } ?: 0f
        selected.latest =
            media.userProgress?.toFloat()?.takeIf { selected.latest < it } ?: selected.latest

        model.saveSelected(media.id, selected, media)
        headerAdapter.handleEpisodes()
        val isDownloaded = model.watchSources!!.isDownloadedSource(media.selected!!.sourceIndex)
        episodeAdapter.offlineMode = isDownloaded
        val oldCount = episodeAdapter.arr.size
        val oldType = episodeAdapter.layoutType
        var arr: ArrayList<Episode> = arrayListOf()
        if (!media.anime!!.episodes.isNullOrEmpty()) {
            val end = if (end != null && end!! < media.anime!!.episodes!!.size) end else null
            arr.addAll(
                media.anime!!.episodes!!.values.toList()
                    .slice(start..(end ?: (media.anime!!.episodes!!.size - 1)))
            )
            if (reverse)
                arr = (arr.reversed() as? ArrayList<Episode>) ?: arr
        }
        val newType: Int = style ?: PrefManager.getVal(PrefName.AnimeDefaultView)
        if (oldCount > 0 && oldCount == arr.size && oldType == newType && episodeAdapter.arr.first().number == arr.first().number) {
            // same rows, same layout (late thumbnail or filler data): rebind in place, the scroll stays
            episodeAdapter.arr = arr
            episodeAdapter.notifyItemRangeChanged(0, arr.size, EpisodeAdapter.PAYLOAD_REBIND) // a payload: no change crossfade
        } else {
            episodeAdapter.exitSelectionMode()
            episodeAdapter.clearPreloadCache()
            episodeAdapter.arr = arrayListOf()
            episodeAdapter.notifyItemRangeRemoved(0, oldCount)
            episodeAdapter.arr = arr
            episodeAdapter.updateType(newType)
            episodeAdapter.notifyItemRangeInserted(0, arr.size)
            episodeAdapter.preloadAhead(0)
        }
        episodeAdapter.clearAllDownloaded()
        for (download in downloadManager.animeDownloadedTypes) {
            if (media.compareName(download.titleName)) {
                episodeAdapter.addToDownloadedEpisodes(download.chapterName, downloadManager.getSize(download))
            }
        }
    }

    override fun onDestroyView() {
        setFloatingNavBarVisible(true)
        if (this::episodeAdapter.isInitialized && episodeAdapter.isSelectionMode) {
            episodeAdapter.exitSelectionMode()
        }
        super.onDestroyView()
    }

    override fun onDestroy() {
        model.watchSources?.flushText()
        super.onDestroy()
        try {
            requireContext().unregisterReceiver(downloadStatusReceiver)
        } catch (_: IllegalArgumentException) {
        }
    }

    var state: Parcelable? = null
    override fun onResume() {
        super.onResume()
        binding.mediaInfoProgressBar.visibility = progress
        binding.mediaSourceRecycler.layoutManager?.onRestoreInstanceState(state)

        requireActivity().setNavigationTheme()

        if (this::media.isInitialized && this::headerAdapter.isInitialized) {
            val isCurrentlySubscribed = SubscriptionHelper.isSubscribedOn(media.id, currentSourceName())
            if (subscribed != isCurrentlySubscribed) {
                subscribed = isCurrentlySubscribed
                headerAdapter.subscribe?.setState(isCurrentlySubscribed)
            }
        }
    }

    override fun onPause() {
        super.onPause()
        state = binding.mediaSourceRecycler.layoutManager?.onSaveInstanceState()
    }

    companion object {
        const val ACTION_DOWNLOAD_STARTED = "ani.dantotsu.ACTION_DOWNLOAD_STARTED"
        const val ACTION_DOWNLOAD_FINISHED = "ani.dantotsu.ACTION_DOWNLOAD_FINISHED"
        const val ACTION_DOWNLOAD_FAILED = "ani.dantotsu.ACTION_DOWNLOAD_FAILED"
        const val ACTION_DOWNLOAD_PROGRESS = "ani.dantotsu.ACTION_DOWNLOAD_PROGRESS"
        const val EXTRA_EPISODE_NUMBER = "extra_episode_number"
        const val EXTRA_DOWNLOADED_BYTES = "extra_downloaded_bytes"
        const val EXTRA_ESTIMATED_TOTAL_BYTES = "extra_estimated_total_bytes"
    }

}
