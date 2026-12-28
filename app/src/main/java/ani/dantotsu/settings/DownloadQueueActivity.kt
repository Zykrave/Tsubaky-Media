package ani.dantotsu.settings

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityDownloadQueueBinding
import ani.dantotsu.databinding.ItemDownloadQueueBinding
import ani.dantotsu.databinding.ItemDownloadsHeaderBinding
import ani.dantotsu.databinding.SheetDownloadOptionsBinding
import ani.dantotsu.download.DownloadCompat.Companion.loadMediaCompat
import ani.dantotsu.download.DownloadedType
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.anime.AnimeDownloaderService
import ani.dantotsu.download.anime.AnimeQueueStore
import ani.dantotsu.download.anime.AnimeServiceDataSingleton
import ani.dantotsu.download.anime.AnimeTaskStatus
import ani.dantotsu.download.anime.PersistedAnimeTask
import ani.dantotsu.download.findValidName
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaQueueCancel
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.download.novel.NovelDownloaderService
import ani.dantotsu.download.novel.NovelServiceDataSingleton
import ani.dantotsu.initActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.MediaType
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.PlayerActivity
import ani.dantotsu.media.anime.player.EpisodeResumeKeys
import ani.dantotsu.parsers.OfflineVideoExtractor
import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoServer
import ani.dantotsu.parsers.VideoType
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.sharedAxisDirection
import ani.dantotsu.others.sharedAxisX
import ani.dantotsu.settings.data.SettingsDataActivity
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.rows.markSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.isWifiConnected
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.Logger
import ani.dantotsu.util.SizeFormatter
import ani.dantotsu.util.customAlertDialog
import com.anggrayudi.storage.file.openInputStream
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.gson.GsonBuilder
import com.google.gson.InstanceCreator
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SAnimeImpl
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.SEpisodeImpl
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SChapterImpl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class DownloadQueueActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDownloadQueueBinding
    private lateinit var adapter: DownloadsAdapter
    private var updateJob: Job? = null
    private var measureJob: Job? = null
    private var selectedType: MediaType = MediaType.ANIME
    private val folderSizeCache = mutableMapOf<String, Long>()
    private val episodeSizeCache = mutableMapOf<String, Long>()
    private val coverPathCache = mutableMapOf<String, String?>()
    private var browsingAnimeTitle: String? = null
    private var browsingAnimeMedia: Media? = null
    private var folderBackCallback: androidx.activity.OnBackPressedCallback? = null
    private var isSelectionMode: Boolean = false
    private val selectedKeys = linkedSetOf<String>()
    private var selectionBackCallback: androidx.activity.OnBackPressedCallback? = null
    private var deviceTotalBytes: Long = 0L
    private var deviceAvailableBytes: Long = 0L
    private var lastDownloadedBytes: Long = 0L
    private var lastDownloadsLabel: String = SizeFormatter.formatBytes(0L)

    private val mangaScopeDeleteReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != MangaDownloaderService.ACTION_MANGA_SCOPE_DELETED) return
            if (intent.getBooleanExtra(MangaDownloaderService.EXTRA_MANGA_DELETED, false)) {
                val scopeTitle = intent.getStringExtra(MangaDownloaderService.EXTRA_SCOPE_TITLE)
                if (scopeTitle != null) {
                    folderSizeCache.remove(DownloadsSummary.mediaCacheKey(MediaType.MANGA, scopeTitle))
                } else {
                    folderSizeCache.keys.removeAll { it.startsWith("${MediaType.MANGA.name}:") }
                }
                measureAllDownloadedMedia()
                refreshUI()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        binding = ActivityDownloadQueueBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initActivity(this)

        selectedType = when (savedInstanceState?.getInt(STATE_SELECTED_TYPE, 0) ?: 0) {
            1 -> MediaType.MANGA
            2 -> MediaType.NOVEL
            else -> MediaType.ANIME
        }

        val listBottomBase = binding.downloadQueueRecyclerView.paddingBottom
        binding.downloadQueueContainer.updatePadding(top = statusBarHeight)
        binding.downloadQueueRecyclerView.updatePadding(bottom = listBottomBase + navBarHeight)
        ViewCompat.setOnApplyWindowInsetsListener(binding.downloadQueueContainer) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            if (v.paddingTop < bars.top) v.updatePadding(top = bars.top)
            val listBottom = listBottomBase + bars.bottom
            if (binding.downloadQueueRecyclerView.paddingBottom < listBottom) {
                binding.downloadQueueRecyclerView.updatePadding(bottom = listBottom)
            }
            insets
        }

        AnimeQueueStore.loadIfNeeded()

        val backCallback = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (browsingAnimeTitle != null) {
                    exitAnimeFolder()
                }
            }
        }
        folderBackCallback = backCallback
        onBackPressedDispatcher.addCallback(this, backCallback)

        binding.downloadQueueBack.setOnClickListener {
            if (browsingAnimeTitle != null) exitAnimeFolder()
            else onBackPressedDispatcher.onBackPressed()
        }

        binding.downloadQueueOpenDetails.setOnClickListener {
            val title = browsingAnimeTitle ?: return@setOnClickListener
            openMediaDetails(title, MediaType.ANIME)
        }

        binding.downloadQueueClear.setOnClickListener {
            confirmClearQueue()
        }

        binding.downloadQueueOptions.setOnClickListener {
            showOptionsSheet()
        }

        adapter = DownloadsAdapter(
            onCancelQueueClick = { item -> cancelTask(item) },
            onPauseQueueClick = { item -> pauseTask(item) },
            onResumePersistedClick = { task -> resumeOrRetryTask(task) },
            onCancelPersistedClick = { task -> cancelPersistedTask(task) },
            onDeleteMediaClick = { title, type -> showDeleteMediaDialog(title, type) },
            onOpenMediaClick = { title, type ->
                if (isSelectionMode) {
                    toggleSelectionKey(titleKey(title, type))
                } else if (type == MediaType.ANIME) {
                    openAnimeFolder(title)
                } else {
                    openMediaDetails(title, type)
                }
            },
            onLongPressMedia = { title, type -> enterSelectionMode(titleKey(title, type)) },
            onPlayEpisodeClick = { title, ep ->
                if (isSelectionMode) {
                    toggleSelectionKey(ep)
                } else {
                    playDownloadedEpisode(title, ep)
                }
            },
            onLongPressEpisode = { _, ep -> enterSelectionMode(ep) },
            onDeleteEpisodeClick = { title, ep -> showDeleteEpisodeDialog(title, ep) },
        )

        setupWifiOnlyChip()
        setupSelectionBar()

        binding.downloadQueueRecyclerView.layoutManager = LinearLayoutManager(this)
        (binding.downloadQueueRecyclerView.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        binding.downloadQueueRecyclerView.adapter = adapter

        setupTypeToggle()

        ContextCompat.registerReceiver(
            this,
            mangaScopeDeleteReceiver,
            IntentFilter(MangaDownloaderService.ACTION_MANGA_SCOPE_DELETED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(
            STATE_SELECTED_TYPE,
            when (selectedType) {
                MediaType.ANIME -> 0
                MediaType.MANGA -> 1
                MediaType.NOVEL -> 2
            },
        )
    }

    override fun onResume() {
        super.onResume()
        syncWifiOnlyChip()
        // Last known sizes and covers stay on screen until the new measurement replaces them.
        updateDeviceStorage()
        measureAllDownloadedMedia()
        if (browsingAnimeTitle != null) refreshUI()
        startUpdating()
    }

    override fun onPause() {
        super.onPause()
        stopUpdating()
    }

    override fun onDestroy() {
        measureJob?.cancel()
        runCatching { unregisterReceiver(mangaScopeDeleteReceiver) }
        super.onDestroy()
    }

    private fun titleKey(title: String, type: MediaType): String = "${type.name}|$title"

    private fun syncWifiOnlyChip() {
        val enabled = PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly)
        if (binding.downloadWifiOnlyChip.isChecked != enabled) {
            binding.downloadWifiOnlyChip.isChecked = enabled
        }
    }

    private fun setupWifiOnlyChip() {
        syncWifiOnlyChip()
        binding.downloadWifiOnlyChip.setOnClickListener {
            val enabled = binding.downloadWifiOnlyChip.isChecked
            PrefManager.setVal(PrefName.DownloadWifiOnly, enabled)
            if (enabled && !isWifiConnected(this)) {
                val hasActiveAnime = AnimeServiceDataSingleton.currentTasks.isNotEmpty() ||
                    AnimeServiceDataSingleton.downloadQueue.isNotEmpty()
                if (hasActiveAnime) {
                    val intent = Intent(this, AnimeDownloaderService::class.java).apply {
                        action = AnimeDownloaderService.ACTION_PAUSE_ALL_DOWNLOADS
                        putExtra(AnimeDownloaderService.EXTRA_WIFI_LOST, true)
                    }
                    sendBroadcast(
                        Intent(AnimeDownloaderService.ACTION_PAUSE_ALL_DOWNLOADS).apply {
                            putExtra(AnimeDownloaderService.EXTRA_WIFI_LOST, true)
                            setPackage(packageName)
                        },
                    )
                    if (!AnimeServiceDataSingleton.isServiceRunning) {
                        ContextCompat.startForegroundService(this, intent)
                    }
                    snackString(getString(R.string.download_wifi_only_warning))
                    startUpdating()
                }
            }
        }
    }

    private fun setupSelectionBar() {
        val callback = object : androidx.activity.OnBackPressedCallback(false) {
            override fun handleOnBackPressed() {
                if (isSelectionMode) exitSelectionMode()
            }
        }
        selectionBackCallback = callback
        onBackPressedDispatcher.addCallback(this, callback)

        binding.downloadsSelectionClose.setOnClickListener { exitSelectionMode() }
        binding.downloadsSelectionSelectAll.setOnClickListener { toggleSelectAll() }
        binding.downloadsSelectionDelete.setOnClickListener { confirmBatchDelete() }
    }

    private fun selectableKeys(): List<String> =
        adapter.currentList.mapNotNull { item ->
            when {
                browsingAnimeTitle != null && item is DownloadsListItem.DownloadedEpisodeItem -> item.episode
                browsingAnimeTitle == null && item is DownloadsListItem.DownloadedMediaItem -> titleKey(item.title, item.type)
                else -> null
            }
        }

    private fun enterSelectionMode(initialKey: String) {
        if (isSelectionMode) {
            toggleSelectionKey(initialKey)
            return
        }
        isSelectionMode = true
        selectedKeys.clear()
        selectedKeys.add(initialKey)
        updateSelectionUi()
        refreshUI()
    }

    private fun exitSelectionMode() {
        if (!isSelectionMode && selectedKeys.isEmpty()) return
        isSelectionMode = false
        selectedKeys.clear()
        updateSelectionUi()
        refreshUI()
    }

    private fun toggleSelectionKey(key: String) {
        if (!selectedKeys.add(key)) selectedKeys.remove(key)
        updateSelectionUi()
        refreshUI()
    }

    private fun toggleSelectAll() {
        val all = selectableKeys()
        if (all.isNotEmpty() && selectedKeys.size >= all.size) {
            selectedKeys.clear()
        } else {
            selectedKeys.clear()
            selectedKeys.addAll(all)
        }
        updateSelectionUi()
        refreshUI()
    }

    private fun updateSelectionUi() {
        selectionBackCallback?.isEnabled = isSelectionMode
        adapter.selectionMode = isSelectionMode
        adapter.selectedKeys = selectedKeys.toSet()
        binding.downloadsSelectionBar.isVisible = isSelectionMode
        if (isSelectionMode) {
            val allCount = selectableKeys().size
            binding.downloadsSelectionCount.text = getString(R.string.selection_count, selectedKeys.size)
            binding.downloadsSelectionSelectAll.setText(
                if (allCount > 0 && selectedKeys.size >= allCount) R.string.deselect_all else R.string.select_all,
            )
            binding.downloadsSelectionDelete.isEnabled = selectedKeys.isNotEmpty()
            binding.downloadsSelectionDelete.text = getString(R.string.delete_count, selectedKeys.size)
        }
        if (adapter.itemCount > 0) {
            adapter.notifyItemRangeChanged(0, adapter.itemCount, DownloadsDiffCallback.SAME_COVER)
        }
    }

    private fun confirmBatchDelete() {
        if (selectedKeys.isEmpty()) return
        val browsing = browsingAnimeTitle
        val keys = selectedKeys.toList()
        val message = if (browsing != null) {
            getString(R.string.downloads_batch_delete_episodes_message, keys.size, browsing)
        } else {
            getString(R.string.downloads_batch_delete_titles_message, keys.size)
        }
        customAlertDialog().apply {
            setTitle(R.string.downloads_delete_title)
            setMessage(message)
            setPosButton(R.string.yes) {
                exitSelectionMode()
                val downloadsManager = Injekt.get<DownloadsManager>()
                if (browsing != null) {
                    keys.forEach { ep ->
                        downloadsManager.removeDownload(
                            DownloadedType(browsing, ep, MediaType.ANIME),
                            toast = false,
                        ) {
                            val sizeKey = "${browsing.findValidName()}|${ep.findValidName()}"
                            episodeSizeCache.remove(sizeKey)
                            folderSizeCache.remove(DownloadsSummary.mediaCacheKey(MediaType.ANIME, browsing))
                            runOnUiThread {
                                if (!isFinishing && !isDestroyed) {
                                    updateDeviceStorage()
                                    measureAllDownloadedMedia()
                                    refreshUI()
                                }
                            }
                        }
                    }
                } else {
                    lifecycleScope.launch(Dispatchers.IO) {
                        keys.forEach { raw ->
                            val sep = raw.indexOf('|')
                            if (sep <= 0) return@forEach
                            val type = runCatching { MediaType.valueOf(raw.substring(0, sep)) }.getOrNull() ?: return@forEach
                            val title = raw.substring(sep + 1)
                            if (type == MediaType.MANGA) {
                                withContext(Dispatchers.Main) {
                                    val intent = Intent(this@DownloadQueueActivity, MangaDownloaderService::class.java).apply {
                                        action = MangaDownloaderService.ACTION_DELETE_TITLE
                                        putExtra(MangaDownloaderService.EXTRA_TITLE, title)
                                    }
                                    ContextCompat.startForegroundService(this@DownloadQueueActivity, intent)
                                }
                            } else {
                                downloadsManager.removeMedia(title, type)
                            }
                            folderSizeCache.remove(DownloadsSummary.mediaCacheKey(type, title))
                        }
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            updateDeviceStorage()
                            measureAllDownloadedMedia()
                            startUpdating()
                        }
                    }
                }
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun setupTypeToggle() {
        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        if (mangaDisabled && selectedType == MediaType.MANGA) {
            selectedType = MediaType.ANIME
        }
        binding.downloadsTypeManga.isVisible = !mangaDisabled
        val checkedId = when (selectedType) {
            MediaType.ANIME -> R.id.downloadsTypeAnime
            MediaType.MANGA -> R.id.downloadsTypeManga
            MediaType.NOVEL -> R.id.downloadsTypeNovel
        }
        binding.downloadsTypeToggle.check(checkedId)
        listOf(
            binding.downloadsTypeAnime,
            binding.downloadsTypeManga,
            binding.downloadsTypeNovel,
        ).forEach { markSegment(it, null) }

        binding.downloadsTypeToggle.addOnButtonCheckedListener { group, id, isChecked ->
            group.findViewById<MaterialButton>(id)?.let { markSegment(it, null) }
            if (!isChecked) return@addOnButtonCheckedListener
            val nextType = when (id) {
                R.id.downloadsTypeManga -> MediaType.MANGA
                R.id.downloadsTypeNovel -> MediaType.NOVEL
                else -> MediaType.ANIME
            }
            if (nextType != selectedType) {
                val direction = sharedAxisDirection(
                    mediaTypeOrder(selectedType),
                    mediaTypeOrder(nextType),
                )
                exitSelectionMode()
                selectedType = nextType
                refreshUI()
                val target = if (binding.downloadQueueEmptyState.isVisible) {
                    binding.downloadQueueEmptyState
                } else {
                    binding.downloadQueueRecyclerView
                }
                target.sharedAxisX(direction)
            }
        }
    }

    private fun mediaTypeOrder(type: MediaType): Int = when (type) {
        MediaType.ANIME -> 0
        MediaType.MANGA -> 1
        MediaType.NOVEL -> 2
    }

    private fun updateDeviceStorage() {
        lifecycleScope.launch(Dispatchers.IO) {
            val stats = runCatching {
                val stat = StatFs(Environment.getDataDirectory().path)
                val total = stat.blockCountLong * stat.blockSizeLong
                val available = stat.availableBlocksLong * stat.blockSizeLong
                total to available
            }.getOrNull() ?: return@launch

            withContext(Dispatchers.Main) {
                val (totalBytes, availableBytes) = stats
                deviceTotalBytes = totalBytes
                deviceAvailableBytes = availableBytes
                renderStorageHeader()
            }
        }
    }

    private fun renderStorageHeader() {
        val breakdown = DownloadsSummary.storageBreakdown(
            totalBytes = deviceTotalBytes,
            availableBytes = deviceAvailableBytes,
            downloadedBytes = lastDownloadedBytes,
        )
        binding.downloadsStorageBar.setSegments(
            downloadsFraction = breakdown.downloadsFraction,
            otherUsedFraction = breakdown.otherUsedFraction,
        )
        binding.downloadsStorageLine.text = if (deviceTotalBytes > 0L) {
            getString(
                R.string.downloads_storage_line,
                lastDownloadsLabel,
                Formatter.formatShortFileSize(this, deviceAvailableBytes),
            )
        } else {
            getString(R.string.downloads_storage_only, lastDownloadsLabel)
        }
    }

    private fun startUpdating() {
        stopUpdating()
        updateJob = lifecycleScope.launch {
            while (isActive) {
                if (browsingAnimeTitle == null) {
                    refreshUI()
                }
                delay(1000)
            }
        }
    }

    private fun stopUpdating() {
        updateJob?.cancel()
        updateJob = null
    }

    private fun refreshUI() {
        val browsing = browsingAnimeTitle
        folderBackCallback?.isEnabled = browsing != null
        binding.downloadQueueOpenDetails.isVisible = browsing != null
        binding.downloadsSummaryCard.isVisible = browsing == null
        binding.downloadsTypeToggle.isVisible = browsing == null

        if (browsing != null) {
            binding.downloadQueueTitle.text = browsing
            binding.downloadQueueClear.isVisible = false
            val episodeItems = buildAnimeFolderItems(browsing)
            adapter.submitList(episodeItems)
            val empty = episodeItems.isEmpty()
            binding.downloadQueueEmptyState.isVisible = empty
            binding.downloadQueueRecyclerView.isVisible = !empty
            if (empty) {
                binding.downloadQueueEmptyBody.setText(R.string.downloads_folder_empty)
            }
            return
        }

        binding.downloadQueueTitle.setText(R.string.download_queue)

        val animeQueue = getActiveQueueTasks(MediaType.ANIME)
        val mangaQueue = getActiveQueueTasks(MediaType.MANGA)
        val novelQueue = getActiveQueueTasks(MediaType.NOVEL)
        val activeAnimeKeys = animeQueue.map { it.uniqueId }.toSet()
        val persistedAnime = AnimeQueueStore.pausedAndFailed()
            .filter { it.taskName !in activeAnimeKeys }

        updateSegmentLabel(binding.downloadsTypeAnime, getString(R.string.anime), animeQueue.size + persistedAnime.size)
        updateSegmentLabel(binding.downloadsTypeManga, getString(R.string.manga), mangaQueue.size)
        updateSegmentLabel(binding.downloadsTypeNovel, getString(R.string.extensions_type_novel), novelQueue.size)

        binding.downloadQueueClear.isVisible = DownloadsSummary.hasQueuedWork(
            animeQueue.size,
            mangaQueue.size,
            novelQueue.size,
        )

        val totalActive = animeQueue.count { it.isActive } +
            mangaQueue.count { it.isActive } +
            novelQueue.count { it.isActive }
        val totalQueued = (animeQueue.size + mangaQueue.size + novelQueue.size) - totalActive

        val currentQueue = when (selectedType) {
            MediaType.ANIME -> animeQueue
            MediaType.MANGA -> mangaQueue
            MediaType.NOVEL -> novelQueue
        }
        val newItems = buildListItems(selectedType, currentQueue, if (selectedType == MediaType.ANIME) persistedAnime else emptyList())
        adapter.submitList(newItems)

        val empty = newItems.isEmpty()
        updateSummaryCard(totalActive, totalQueued, empty)

        binding.downloadQueueEmptyState.isVisible = empty
        binding.downloadQueueRecyclerView.isVisible = !empty
        if (empty) {
            binding.downloadQueueEmptyBody.setText(
                when (selectedType) {
                    MediaType.ANIME -> R.string.downloads_empty_anime_body
                    MediaType.MANGA -> R.string.downloads_empty_manga_body
                    MediaType.NOVEL -> R.string.downloads_empty_novel_body
                },
            )
        }
    }

    private fun updateSegmentLabel(button: MaterialButton, baseLabel: String, count: Int) {
        val next = DownloadsSummary.segmentLabel(baseLabel, count)
        if (button.text.toString() != next) {
            button.text = next
            if (button.isChecked) markSegment(button, null)
        }
    }

    private fun updateSummaryCard(totalActive: Int, totalQueued: Int, emptyStateVisible: Boolean) {
        val dm = Injekt.get<DownloadsManager>()
        val overview = DownloadsSummary.computeOverview(
            animeTitleSet = dm.animeDownloadedTypes.map { it.titleName }.toSet(),
            mangaTitleSet = dm.mangaDownloadedTypes.map { it.titleName }.toSet(),
            novelTitleSet = dm.novelDownloadedTypes.map { it.titleName }.toSet(),
            sizeByKey = folderSizeCache,
            activeCount = totalActive,
            queuedCount = totalQueued,
        )

        lastDownloadedBytes = overview.totalDownloadedBytes
        lastDownloadsLabel = when {
            overview.totalTitles == 0 -> SizeFormatter.formatBytes(0L)
            !overview.sizesComplete && overview.totalDownloadedBytes == 0L -> getString(R.string.cache_calculating)
            else -> SizeFormatter.formatBytes(overview.totalDownloadedBytes)
        }
        renderStorageHeader()

        val breakdownParts = buildList {
            if (overview.animeTitles > 0) {
                add(resources.getQuantityString(R.plurals.downloads_summary_anime_count, overview.animeTitles, overview.animeTitles))
            }
            if (overview.mangaTitles > 0) {
                add(resources.getQuantityString(R.plurals.downloads_summary_manga_count, overview.mangaTitles, overview.mangaTitles))
            }
            if (overview.novelTitles > 0) {
                add(resources.getQuantityString(R.plurals.downloads_summary_novel_count, overview.novelTitles, overview.novelTitles))
            }
        }
        val hideEmptyLine = breakdownParts.isEmpty() && emptyStateVisible
        binding.downloadsBreakdown.isVisible = !hideEmptyLine
        if (!hideEmptyLine) {
            binding.downloadsBreakdown.text = if (breakdownParts.isEmpty()) {
                getString(R.string.downloads_no_titles)
            } else {
                breakdownParts.joinToString(" · ")
            }
        }

        val activeText = formatInProgress(overview.activeCount, overview.queuedCount)
        binding.downloadsActiveBadge.isVisible = activeText != null
        if (activeText != null) binding.downloadsActiveBadge.text = activeText
    }

    private fun formatInProgress(active: Int, queued: Int): String? = when {
        active > 0 && queued > 0 -> getString(R.string.downloads_active_and_queued, active, queued)
        active > 0 -> getString(R.string.downloads_active_count, active)
        queued > 0 -> getString(R.string.downloads_queued_count, queued)
        else -> null
    }

    private fun getActiveQueueTasks(type: MediaType): List<QueueItem> {
        val activeList = when (type) {
            MediaType.ANIME -> synchronized(AnimeServiceDataSingleton.currentTasks) {
                AnimeServiceDataSingleton.currentTasks.toList()
            }.map { QueueItem.Anime(it, true) }
            MediaType.MANGA -> synchronized(MangaServiceDataSingleton.currentTasks) {
                MangaServiceDataSingleton.currentTasks.toList()
            }.map { QueueItem.Manga(it, true) }
            MediaType.NOVEL -> synchronized(NovelServiceDataSingleton.currentTasks) {
                NovelServiceDataSingleton.currentTasks.toList()
            }.map { QueueItem.Novel(it, true) }
        }
        val queuedList = when (type) {
            MediaType.ANIME -> AnimeServiceDataSingleton.downloadQueue.toList().map { QueueItem.Anime(it, false) }
            MediaType.MANGA -> MangaServiceDataSingleton.downloadQueue.toList().map { QueueItem.Manga(it, false) }
            MediaType.NOVEL -> NovelServiceDataSingleton.downloadQueue.toList().map { QueueItem.Novel(it, false) }
        }

        val queueItems = mutableListOf<QueueItem>()
        queueItems.addAll(activeList)
        for (item in queuedList) {
            if (!queueItems.any { it.uniqueId == item.uniqueId }) {
                queueItems.add(item)
            }
        }
        return queueItems
    }

    private fun buildListItems(
        type: MediaType,
        queueItems: List<QueueItem>,
        persistedItems: List<PersistedAnimeTask> = emptyList(),
    ): List<DownloadsListItem> {
        val listItems = mutableListOf<DownloadsListItem>()

        // 1. Active / Queued
        if (queueItems.isNotEmpty()) {
            val active = queueItems.count { it.isActive }
            val queued = queueItems.size - active
            listItems.add(
                DownloadsListItem.Header(
                    id = "queue_${type.name}",
                    title = getString(R.string.downloads_section_in_progress),
                    meta = formatInProgress(active, queued).orEmpty(),
                ),
            )
            listItems.addAll(
                queueItems.map { item ->
                    val progress = when (item) {
                        is QueueItem.Anime -> AnimeServiceDataSingleton.progress[item.uniqueId]
                        is QueueItem.Manga -> MangaServiceDataSingleton.progress[item.uniqueId]
                        is QueueItem.Novel -> NovelServiceDataSingleton.progress[item.uniqueId]
                    }
                    val key = DownloadsSummary.mediaCacheKey(item.mediaType, item.title)
                    DownloadsListItem.QueueItemWrapper(item, progress, coverPathCache[key])
                },
            )
        }

        // 2. Paused / Failed (persisted anime tasks)
        if (persistedItems.isNotEmpty()) {
            listItems.add(
                DownloadsListItem.Header(
                    id = "paused_failed_${type.name}",
                    title = getString(R.string.downloads_section_paused_failed),
                    meta = persistedItems.size.toString(),
                ),
            )
            listItems.addAll(
                persistedItems.map { task ->
                    val key = DownloadsSummary.mediaCacheKey(MediaType.ANIME, task.title)
                    DownloadsListItem.PersistedTaskItem(task, coverPathCache[key])
                },
            )
        }

        // 3. Downloaded titles
        val downloadsManager = Injekt.get<DownloadsManager>()
        val downloadedTypes = when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
        }
        val grouped = downloadedTypes.groupBy { it.titleName }
        val mediaItems = grouped.map { (title, list) ->
            val key = DownloadsSummary.mediaCacheKey(type, title)
            DownloadsListItem.DownloadedMediaItem(
                title = title,
                type = type,
                count = list.size,
                sizeBytes = folderSizeCache[key],
                coverPath = coverPathCache[key],
            )
        }.sortedBy { it.title.lowercase() }

        if (mediaItems.isNotEmpty()) {
            val measuredSizes = mediaItems.mapNotNull { it.sizeBytes }
            val titleCountStr = resources.getQuantityString(
                R.plurals.downloads_summary_titles,
                mediaItems.size,
                mediaItems.size,
            )
            val meta = if (measuredSizes.isNotEmpty()) {
                "${SizeFormatter.formatBytes(measuredSizes.sum())} · $titleCountStr"
            } else {
                titleCountStr
            }
            listItems.add(
                DownloadsListItem.Header(
                    id = "downloaded_${type.name}",
                    title = getString(R.string.downloads_section_downloaded),
                    meta = meta,
                ),
            )
            listItems.addAll(mediaItems)
        }

        return listItems
    }

    private fun buildAnimeFolderItems(title: String): List<DownloadsListItem> {
        val downloadsManager = Injekt.get<DownloadsManager>()
        val episodes = downloadsManager.animeDownloadedTypes
            .filter { it.titleName == title || it.titleName.compareName(title) }
            .sortedBy { MediaNameAdapter.findEpisodeNumber(it.chapterName) ?: Float.MAX_VALUE }
        val episodeKeys = episodes.map { it.chapterName }.toSet()
        val media = browsingAnimeMedia
        val mediaKey = DownloadsSummary.mediaCacheKey(MediaType.ANIME, title)
        val coverPath = coverPathCache[mediaKey]

        return episodes.map { entry ->
            val ep = entry.chapterName
            val sizeKey = "${title.findValidName()}|${ep.findValidName()}"
            var progressPercent: Int? = null
            var watched = false
            val rawEpTitle = media?.anime?.episodes?.get(ep)?.title?.trim()
                ?.takeIf { it.isNotBlank() && it != "null" && it != ep }
            if (media != null) {
                val alias = EpisodeResumeKeys.compatibleAlias(ep, episodeKeys)
                val posMs = PrefManager.getCustomVal("${media.id}_$ep", 0L).let { primary ->
                    if (primary > 0L || alias == null) primary
                    else PrefManager.getCustomVal("${media.id}_$alias", 0L)
                }
                val maxMs = PrefManager.getCustomVal("${media.id}_${ep}_max", 0L).let { primary ->
                    if (primary > 0L || alias == null) primary
                    else PrefManager.getCustomVal("${media.id}_${alias}_max", 0L)
                }
                if (maxMs > 0L && posMs > 0L) {
                    progressPercent = ((posMs * 100L) / maxMs).toInt().coerceIn(0, 100)
                }
                val epNum = MediaNameAdapter.findEpisodeNumber(ep) ?: ep.toFloatOrNull()
                if ((progressPercent != null && progressPercent >= 90) ||
                    (media.userProgress != null && epNum != null && epNum <= media.userProgress!!.toFloat())
                ) {
                    watched = true
                }
            }
            DownloadsListItem.DownloadedEpisodeItem(
                title = title,
                episode = ep,
                episodeTitle = rawEpTitle,
                sizeBytes = episodeSizeCache[sizeKey],
                progressPercent = progressPercent,
                watched = watched,
                coverPath = coverPath,
            )
        }
    }

    private fun measureAllDownloadedMedia() {
        measureJob?.cancel()
        measureJob = lifecycleScope.launch(Dispatchers.IO) {
            val downloadsManager = Injekt.get<DownloadsManager>()
            // Measure the currently visible type first so its sizes and covers land immediately.
            val orderedTypes = listOf(selectedType) +
                listOf(MediaType.ANIME, MediaType.MANGA, MediaType.NOVEL).filter { it != selectedType }

            for (type in orderedTypes) {
                val downloadedTypes = when (type) {
                    MediaType.ANIME -> downloadsManager.animeDownloadedTypes
                    MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
                    MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
                }
                val batchSizes = mutableMapOf<String, Long>()
                val batchCovers = mutableMapOf<String, String?>()

                val titles = downloadedTypes.map { it.titleName }.distinct()
                for (title in titles) {
                    if (!isActive) return@launch
                    val key = DownloadsSummary.mediaCacheKey(type, title)
                    val folder = DownloadsManager.findSubDirectory(this@DownloadQueueActivity, type, title, null)
                    batchSizes[key] = getFolderSize(folder)
                    batchCovers[key] = resolveCoverPath(folder, title)
                }

                for (item in getActiveQueueTasks(type)) {
                    val key = DownloadsSummary.mediaCacheKey(item.mediaType, item.title)
                    if (!batchCovers.containsKey(key)) {
                        val folder = DownloadsManager.findSubDirectory(
                            this@DownloadQueueActivity,
                            item.mediaType,
                            item.title,
                            null,
                        )
                        batchCovers[key] = resolveCoverPath(folder, item.title)
                    }
                }

                withContext(Dispatchers.Main) {
                    folderSizeCache.putAll(batchSizes)
                    coverPathCache.putAll(batchCovers)
                    refreshUI()
                }
            }
        }
    }

    private fun resolveCoverPath(folder: DocumentFile?, title: String): String? {
        val coverFile = folder?.findFile("cover.jpg")
        if (coverFile != null && coverFile.exists()) return coverFile.uri.toString()
        val cachedCover = PrefManager.getCustomVal<String>("local_cover_$title", "")
        return cachedCover.takeIf { it.isNotEmpty() && it != "null" }
    }

    private fun getFolderSize(directory: DocumentFile?): Long {
        if (directory == null || !directory.exists()) return 0L
        var size = 0L
        for (file in directory.listFiles()) {
            size += if (file.isDirectory) getFolderSize(file) else file.length()
        }
        return size
    }

    private fun openAnimeFolder(title: String) {
        browsingAnimeTitle = title
        browsingAnimeMedia = null
        refreshUI()
        lifecycleScope.launch(Dispatchers.IO) {
            val downloadsManager = Injekt.get<DownloadsManager>()
            val entries = downloadsManager.animeDownloadedTypes
                .filter { it.titleName == title || it.titleName.compareName(title) }
            val loadedMedia = entries.firstOrNull()?.let { loadDownloadedMedia(it) }
            entries.forEach { entry ->
                val epDir = DownloadsManager.findSubDirectory(
                    this@DownloadQueueActivity,
                    MediaType.ANIME,
                    entry.titleName,
                    entry.chapterName,
                )
                val sizeKey = "${title.findValidName()}|${entry.chapterName.findValidName()}"
                episodeSizeCache[sizeKey] = getFolderSize(epDir)
            }
            withContext(Dispatchers.Main) {
                if (isFinishing || isDestroyed || browsingAnimeTitle != title) return@withContext
                browsingAnimeMedia = loadedMedia
                refreshUI()
            }
        }
    }

    private fun exitAnimeFolder() {
        exitSelectionMode()
        browsingAnimeTitle = null
        browsingAnimeMedia = null
        refreshUI()
    }

    private fun resolveLocalVideoFile(directory: DocumentFile?): DocumentFile? {
        val files = directory?.listFiles().orEmpty()
        return files.firstOrNull {
            it.isFile &&
                !it.name.orEmpty().contains("subtitle", ignoreCase = true) &&
                !it.name.orEmpty().startsWith(".") &&
                (it.name?.endsWith(".mp4", ignoreCase = true) == true ||
                    it.name?.endsWith(".mkv", ignoreCase = true) == true ||
                    it.name?.endsWith(".webm", ignoreCase = true) == true ||
                    it.name?.endsWith(".ts", ignoreCase = true) == true ||
                    it.type?.startsWith("video/") == true)
        } ?: files.firstOrNull {
            it.isFile &&
                !it.name.orEmpty().contains("subtitle", ignoreCase = true) &&
                !it.name.orEmpty().startsWith(".") &&
                it.name != "media.json"
        }
    }

    private fun resolveLocalSubtitles(directory: DocumentFile?): List<Subtitle> {
        return directory?.listFiles().orEmpty()
            .filter { it.isFile && it.name.orEmpty().contains("subtitle", ignoreCase = true) }
            .map { file ->
                val lower = file.name.orEmpty().lowercase()
                val subType = when {
                    lower.endsWith("ass") -> SubtitleType.ASS
                    lower.endsWith("vtt") -> SubtitleType.VTT
                    else -> SubtitleType.SRT
                }
                Subtitle("Downloaded Subtitle", file.uri.toString(), subType)
            }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun playDownloadedEpisode(title: String, episode: String) {
        val downloadsManager = Injekt.get<DownloadsManager>()
        val matchingEntries = downloadsManager.animeDownloadedTypes
            .filter { it.titleName == title || it.titleName.compareName(title) }
            .sortedBy { MediaNameAdapter.findEpisodeNumber(it.chapterName) ?: Float.MAX_VALUE }
        val clickedEntry = matchingEntries.firstOrNull { it.chapterName == episode }
        if (clickedEntry == null) {
            snackString(getString(R.string.error_loading_data, title))
            return
        }

        lifecycleScope.launch {
            val prepared = withContext(Dispatchers.IO) {
                val mediaModel = browsingAnimeMedia ?: loadDownloadedMedia(clickedEntry) ?: return@withContext null
                val existingEpisodes = mediaModel.anime?.episodes.orEmpty()
                val offlineEpisodes = linkedMapOf<String, Episode>()
                var clickedHasFile = false

                for (entry in matchingEntries) {
                    val epName = entry.chapterName
                    val epDir = DownloadsManager.findSubDirectory(
                        this@DownloadQueueActivity,
                        MediaType.ANIME,
                        entry.titleName,
                        epName,
                    )
                    val videoFile = resolveLocalVideoFile(epDir) ?: continue
                    if (epName == episode) clickedHasFile = true

                    val serverName = AnimeDownloaderService.AnimeDownloadTask.getTaskName(entry.titleName, epName)
                    val extractor = OfflineVideoExtractor(
                        VideoServer(
                            name = serverName,
                            offline = true,
                            extraData = mapOf("title" to entry.titleName, "episode" to epName),
                        )
                    ).apply {
                        videos = listOf(Video(null, VideoType.CONTAINER, videoFile.uri.toString()))
                        subtitles = resolveLocalSubtitles(epDir)
                    }
                    val existing = existingEpisodes[epName]
                    offlineEpisodes[epName] = Episode(
                        number = epName,
                        link = serverName,
                        title = existing?.title ?: epName,
                        desc = existing?.desc,
                        thumb = existing?.thumb,
                        filler = existing?.filler ?: false,
                        date = existing?.date,
                        rating = existing?.rating,
                        selectedExtractor = serverName,
                        selectedVideo = 0,
                        extractors = mutableListOf(extractor),
                        allStreams = true,
                        extra = mapOf("title" to entry.titleName, "episode" to epName),
                        sEpisode = SEpisodeImpl(),
                    )
                }

                if (!clickedHasFile || offlineEpisodes.isEmpty()) return@withContext null
                mediaModel.anime?.episodes = offlineEpisodes
                mediaModel.anime?.selectedEpisode = episode
                mediaModel
            }

            if (isFinishing || isDestroyed) return@launch
            if (prepared == null) {
                snackString(getString(R.string.error_loading_data, title))
                return@launch
            }
            PlayerActivity.media = prepared
            PlayerActivity.initialized = true
            ContextCompat.startActivity(
                this@DownloadQueueActivity,
                Intent(this@DownloadQueueActivity, PlayerActivity::class.java),
                null,
            )
        }
    }

    private fun showDeleteEpisodeDialog(title: String, episode: String) {
        customAlertDialog().apply {
            setTitle(R.string.downloads_delete_title)
            setMessage(getString(R.string.downloads_delete_episode_message, episode, title))
            setPosButton(R.string.yes) {
                val downloadsManager = Injekt.get<DownloadsManager>()
                downloadsManager.removeDownload(
                    DownloadedType(title, episode, MediaType.ANIME),
                    toast = false,
                ) {
                    val sizeKey = "${title.findValidName()}|${episode.findValidName()}"
                    episodeSizeCache.remove(sizeKey)
                    folderSizeCache.remove(DownloadsSummary.mediaCacheKey(MediaType.ANIME, title))
                    runOnUiThread {
                        if (isFinishing || isDestroyed) return@runOnUiThread
                        updateDeviceStorage()
                        measureAllDownloadedMedia()
                        refreshUI()
                    }
                }
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun openMediaDetails(title: String, type: MediaType) {
        val downloadsManager = Injekt.get<DownloadsManager>()
        val list = when (type) {
            MediaType.ANIME -> downloadsManager.animeDownloadedTypes
            MediaType.MANGA -> downloadsManager.mangaDownloadedTypes
            MediaType.NOVEL -> downloadsManager.novelDownloadedTypes
        }
        val entry = list.firstOrNull { it.titleName == title || it.titleName.compareName(title) }
        if (entry == null) {
            snackString(getString(R.string.error_loading_data, title))
            return
        }

        lifecycleScope.launch {
            val mediaModel = withContext(Dispatchers.IO) { loadDownloadedMedia(entry) }
            if (mediaModel == null) {
                snackString(getString(R.string.error_loading_data, title))
                return@launch
            }
            MediaDetailsActivity.mediaSingleton = mediaModel
            ContextCompat.startActivity(
                this@DownloadQueueActivity,
                Intent(this@DownloadQueueActivity, MediaDetailsActivity::class.java)
                    .putExtra("download", true),
                null,
            )
        }
    }

    private fun loadDownloadedMedia(downloadedType: DownloadedType): Media? {
        return try {
            val directory = DownloadsManager.findSubDirectory(
                this,
                downloadedType.type,
                downloadedType.titleName,
            )
            val gson = GsonBuilder()
                .registerTypeAdapter(SChapter::class.java, InstanceCreator<SChapter> { SChapterImpl() })
                .registerTypeAdapter(SAnime::class.java, InstanceCreator<SAnime> { SAnimeImpl() })
                .registerTypeAdapter(SEpisode::class.java, InstanceCreator<SEpisode> { SEpisodeImpl() })
                .create()
            val mediaFile = directory?.findFile("media.json")
                ?: return loadMediaCompat(downloadedType)
            val mediaJson = mediaFile.openInputStream(this)?.bufferedReader().use { it?.readText() }
                ?: return null
            gson.fromJson(mediaJson, Media::class.java)
        } catch (e: Exception) {
            Logger.log("DownloadQueueActivity: error loading media.json: ${e.message}")
            null
        }
    }

    private fun showOptionsSheet() {
        val dialog = BottomSheetDialog(this)
        val b = SheetDownloadOptionsBinding.inflate(layoutInflater)

        val animeQueue = getActiveQueueTasks(MediaType.ANIME)
        val mangaQueue = getActiveQueueTasks(MediaType.MANGA)
        val novelQueue = getActiveQueueTasks(MediaType.NOVEL)
        val active = animeQueue.count { it.isActive } +
            mangaQueue.count { it.isActive } +
            novelQueue.count { it.isActive }
        val queued = (animeQueue.size + mangaQueue.size + novelQueue.size) - active
        val hasQueue = active + queued > 0

        b.optionAutoDeleteSwitch.isChecked = PrefManager.getCustomVal("auto_delete_downloads", false)
        b.optionAutoDeleteRow.setOnClickListener {
            val now = !b.optionAutoDeleteSwitch.isChecked
            b.optionAutoDeleteSwitch.isChecked = now
            PrefManager.setCustomVal("auto_delete_downloads", now)
            b.optionAutoDeleteRow.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
        }
        ViewCompat.setAccessibilityDelegate(b.optionAutoDeleteRow, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Switch::class.java.name
                info.isCheckable = true
                info.isChecked = b.optionAutoDeleteSwitch.isChecked
            }
        })

        b.optionStorageSettingsRow.setOnClickListener {
            dialog.dismiss()
            startActivity(Intent(this, SettingsDataActivity::class.java))
        }

        b.optionClearQueueRow.isVisible = hasQueue
        if (hasQueue) {
            b.optionClearQueueSummary.text = formatInProgress(active, queued).orEmpty()
            b.optionClearQueueRow.setOnClickListener {
                dialog.dismiss()
                confirmClearQueue()
            }
        }

        SettingsCards.apply(b.optionAutoDeleteRow, first = true, last = false, onSheet = true)
        SettingsCards.apply(b.optionStorageSettingsRow, first = false, last = !hasQueue, onSheet = true)
        if (hasQueue) {
            SettingsCards.apply(b.optionClearQueueRow, first = false, last = true, onSheet = true)
        }

        dialog.setContentView(b.root)
        val baseBottom = b.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = baseBottom + nav)
            insets
        }
        dialog.show()
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(
                MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow),
            )
        ViewCompat.requestApplyInsets(b.root)
    }

    private fun confirmClearQueue() {
        customAlertDialog().apply {
            setTitle(R.string.clear_queue)
            setMessage(R.string.clear_queue_confirm)
            setPosButton(R.string.yes) {
                clearAllQueues()
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun pauseTask(item: QueueItem) {
        if (item !is QueueItem.Anime) return
        val intent = Intent(this, AnimeDownloaderService::class.java).apply {
            action = AnimeDownloaderService.ACTION_PAUSE_DOWNLOAD
            putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, item.uniqueId)
        }
        sendBroadcast(Intent(AnimeDownloaderService.ACTION_PAUSE_DOWNLOAD).apply {
            putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, item.uniqueId)
            setPackage(packageName)
        })
        if (!AnimeServiceDataSingleton.isServiceRunning) {
            ContextCompat.startForegroundService(this, intent)
        }
        startUpdating()
    }

    private fun resumeOrRetryTask(task: PersistedAnimeTask) {
        val action = if (task.status == AnimeTaskStatus.FAILED) {
            AnimeDownloaderService.ACTION_RETRY_DOWNLOAD
        } else {
            AnimeDownloaderService.ACTION_RESUME_DOWNLOAD
        }
        val intent = Intent(this, AnimeDownloaderService::class.java).apply {
            this.action = action
            putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, task.taskName)
        }
        ContextCompat.startForegroundService(this, intent)
        startUpdating()
    }

    private fun cancelPersistedTask(task: PersistedAnimeTask) {
        AnimeQueueStore.remove(task.taskName)
        val downloadsManager = Injekt.get<DownloadsManager>()
        downloadsManager.removeDownload(
            DownloadedType(task.title, task.episode, MediaType.ANIME),
            toast = false,
        ) {}
        refreshUI()
    }

    private fun cancelTask(item: QueueItem) {
        when (item) {
            is QueueItem.Anime -> {
                val intent = Intent(AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, item.uniqueId)
                }
                sendBroadcast(intent.setPackage(packageName))
            }
            is QueueItem.Manga -> {
                // Exact physical-key contract: the service receiver requires BOTH
                // chapter and title (chapter-only selects nothing by design, so a
                // title-less cancel would silently no-op).
                val command = MangaQueueCancel.commandFor(item.task)
                val intent = Intent(MangaDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(MangaDownloaderService.EXTRA_CHAPTER, command.chapter)
                    putExtra(MangaDownloaderService.EXTRA_TITLE, command.title)
                }
                sendBroadcast(intent.setPackage(packageName))
            }
            is QueueItem.Novel -> {
                val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                    putExtra(NovelDownloaderService.EXTRA_TASK_KEY, item.uniqueId)
                }
                sendBroadcast(intent.setPackage(packageName))
            }
        }
        startUpdating()
    }

    private fun showDeleteMediaDialog(title: String, type: MediaType) {
        customAlertDialog().apply {
            setTitle(R.string.downloads_delete_title)
            setMessage(getString(R.string.clear_media_confirm, title))
            setPosButton(R.string.yes) {
                if (type == MediaType.MANGA) {
                    // Authoritative title delete via the service scope barrier
                    // (live owners cancelled+joined before physical deletion).
                    val intent = Intent(this@DownloadQueueActivity, MangaDownloaderService::class.java).apply {
                        action = MangaDownloaderService.ACTION_DELETE_TITLE
                        putExtra(MangaDownloaderService.EXTRA_TITLE, title)
                    }
                    ContextCompat.startForegroundService(this@DownloadQueueActivity, intent)
                    folderSizeCache.remove(DownloadsSummary.mediaCacheKey(type, title))
                    updateDeviceStorage()
                    measureAllDownloadedMedia()
                    startUpdating()
                } else {
                    val downloadsManager = Injekt.get<DownloadsManager>()
                    lifecycleScope.launch(Dispatchers.IO) {
                        downloadsManager.removeMedia(title, type)
                        withContext(Dispatchers.Main) {
                            if (isFinishing || isDestroyed) return@withContext
                            folderSizeCache.remove(DownloadsSummary.mediaCacheKey(type, title))
                            updateDeviceStorage()
                            measureAllDownloadedMedia()
                            startUpdating()
                        }
                    }
                }
            }
            setNegButton(R.string.no)
            show()
        }
    }

    private fun clearAllQueues() {
        // Clear Queues. Anime/Novel keep their existing full-clear behavior.
        // Manga clear-all is ONE linearizable cutoff transaction owned by the
        // service (ACTION_CLEAR_MANGA).
        AnimeServiceDataSingleton.downloadQueue.clear()
        NovelServiceDataSingleton.downloadQueue.clear()
        ContextCompat.startForegroundService(
            this,
            Intent(this, MangaDownloaderService::class.java).apply {
                action = MangaDownloaderService.ACTION_CLEAR_MANGA
            },
        )
        MangaServiceDataSingleton.isServiceRunning = true

        val animeActive = synchronized(AnimeServiceDataSingleton.currentTasks) {
            AnimeServiceDataSingleton.currentTasks.toList()
        }
        for (task in animeActive) {
            val intent = Intent(AnimeDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(AnimeDownloaderService.EXTRA_TASK_NAME, task.getTaskName())
            }
            sendBroadcast(intent.setPackage(packageName))
        }

        val novelActive = synchronized(NovelServiceDataSingleton.currentTasks) {
            NovelServiceDataSingleton.currentTasks.toList()
        }
        for (task in novelActive) {
            val intent = Intent(NovelDownloaderService.ACTION_CANCEL_DOWNLOAD).apply {
                putExtra(
                    NovelDownloaderService.EXTRA_TASK_KEY,
                    ani.dantotsu.download.novel.novelTaskKey(task.title, task.chapter),
                )
            }
            sendBroadcast(intent.setPackage(packageName))
        }

        startUpdating()
    }

    private companion object {
        const val STATE_SELECTED_TYPE = "downloads_selected_type"
    }
}

sealed class QueueItem {
    abstract val title: String
    abstract val subTitle: String
    abstract val type: String
    abstract val uniqueId: String
    abstract val isActive: Boolean
    abstract val mediaType: MediaType

    data class Anime(val task: AnimeDownloaderService.AnimeDownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.episode
        override val type: String get() = "Anime"
        override val uniqueId: String get() = task.getTaskName()
        override val mediaType: MediaType get() = MediaType.ANIME
    }

    data class Manga(val task: MangaDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Manga"
        override val uniqueId: String get() = DownloadsSummary.mangaProgressKey(task.title, task.chapter)
        override val mediaType: MediaType get() = MediaType.MANGA
    }

    data class Novel(val task: NovelDownloaderService.DownloadTask, override val isActive: Boolean) : QueueItem() {
        override val title: String get() = task.title
        override val subTitle: String get() = task.chapter
        override val type: String get() = "Novel"
        override val uniqueId: String get() = ani.dantotsu.download.novel.novelTaskKey(task.title, task.chapter)
        override val mediaType: MediaType get() = MediaType.NOVEL
    }
}

sealed class DownloadsListItem {
    data class Header(val id: String, val title: String, val meta: String) : DownloadsListItem()
    data class QueueItemWrapper(
        val queueItem: QueueItem,
        val progress: Int?,
        val coverPath: String?,
    ) : DownloadsListItem()
    data class PersistedTaskItem(
        val task: PersistedAnimeTask,
        val coverPath: String?,
    ) : DownloadsListItem()
    data class DownloadedMediaItem(
        val title: String,
        val type: MediaType,
        val count: Int,
        val sizeBytes: Long?,
        val coverPath: String?,
    ) : DownloadsListItem()
    data class DownloadedEpisodeItem(
        val title: String,
        val episode: String,
        val episodeTitle: String?,
        val sizeBytes: Long?,
        val progressPercent: Int?,
        val watched: Boolean,
        val coverPath: String?,
    ) : DownloadsListItem()
}

class DownloadsDiffCallback : DiffUtil.ItemCallback<DownloadsListItem>() {
    override fun areItemsTheSame(oldItem: DownloadsListItem, newItem: DownloadsListItem): Boolean {
        return when {
            oldItem is DownloadsListItem.Header && newItem is DownloadsListItem.Header ->
                oldItem.id == newItem.id
            oldItem is DownloadsListItem.QueueItemWrapper && newItem is DownloadsListItem.QueueItemWrapper ->
                oldItem.queueItem.mediaType == newItem.queueItem.mediaType &&
                    oldItem.queueItem.uniqueId == newItem.queueItem.uniqueId
            oldItem is DownloadsListItem.PersistedTaskItem && newItem is DownloadsListItem.PersistedTaskItem ->
                oldItem.task.taskName == newItem.task.taskName
            oldItem is DownloadsListItem.DownloadedMediaItem && newItem is DownloadsListItem.DownloadedMediaItem ->
                oldItem.title == newItem.title && oldItem.type == newItem.type
            oldItem is DownloadsListItem.DownloadedEpisodeItem && newItem is DownloadsListItem.DownloadedEpisodeItem ->
                oldItem.title == newItem.title && oldItem.episode == newItem.episode
            else -> false
        }
    }

    override fun areContentsTheSame(oldItem: DownloadsListItem, newItem: DownloadsListItem): Boolean {
        return oldItem == newItem
    }

    // A progress or size change leaves the cover alone instead of loading it again every second.
    override fun getChangePayload(oldItem: DownloadsListItem, newItem: DownloadsListItem): Any? {
        val sameCover = when {
            oldItem is DownloadsListItem.QueueItemWrapper && newItem is DownloadsListItem.QueueItemWrapper ->
                oldItem.coverPath == newItem.coverPath
            oldItem is DownloadsListItem.PersistedTaskItem && newItem is DownloadsListItem.PersistedTaskItem ->
                oldItem.coverPath == newItem.coverPath
            oldItem is DownloadsListItem.DownloadedMediaItem && newItem is DownloadsListItem.DownloadedMediaItem ->
                oldItem.coverPath == newItem.coverPath
            oldItem is DownloadsListItem.DownloadedEpisodeItem && newItem is DownloadsListItem.DownloadedEpisodeItem ->
                oldItem.coverPath == newItem.coverPath
            else -> false
        }
        return if (sameCover) SAME_COVER else null
    }

    companion object {
        val SAME_COVER = Any()
    }
}

class DownloadsAdapter(
    private val onCancelQueueClick: (QueueItem) -> Unit,
    private val onPauseQueueClick: (QueueItem) -> Unit,
    private val onResumePersistedClick: (PersistedAnimeTask) -> Unit,
    private val onCancelPersistedClick: (PersistedAnimeTask) -> Unit,
    private val onDeleteMediaClick: (String, MediaType) -> Unit,
    private val onOpenMediaClick: (String, MediaType) -> Unit,
    private val onLongPressMedia: (String, MediaType) -> Unit,
    private val onPlayEpisodeClick: (String, String) -> Unit,
    private val onLongPressEpisode: (String, String) -> Unit,
    private val onDeleteEpisodeClick: (String, String) -> Unit,
) : ListAdapter<DownloadsListItem, RecyclerView.ViewHolder>(DownloadsDiffCallback()) {

    var selectionMode: Boolean = false
    var selectedKeys: Set<String> = emptySet()

    companion object {
        private const val TYPE_HEADER = 0
        private const val TYPE_QUEUE = 1
        private const val TYPE_MEDIA = 2
        private const val TYPE_PERSISTED = 3
        private const val TYPE_EPISODE = 4
    }

    override fun getItemViewType(position: Int): Int {
        return when (getItem(position)) {
            is DownloadsListItem.Header -> TYPE_HEADER
            is DownloadsListItem.QueueItemWrapper -> TYPE_QUEUE
            is DownloadsListItem.PersistedTaskItem -> TYPE_PERSISTED
            is DownloadsListItem.DownloadedEpisodeItem -> TYPE_EPISODE
            is DownloadsListItem.DownloadedMediaItem -> TYPE_MEDIA
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            TYPE_HEADER -> HeaderViewHolder(ItemDownloadsHeaderBinding.inflate(inflater, parent, false))
            TYPE_QUEUE -> QueueViewHolder(ItemDownloadQueueBinding.inflate(inflater, parent, false))
            else -> MediaViewHolder(ItemDownloadQueueBinding.inflate(inflater, parent, false))
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) =
        bind(holder, position, withCover = true)

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) =
        bind(holder, position, withCover = DownloadsDiffCallback.SAME_COVER !in payloads)

    private fun bind(holder: RecyclerView.ViewHolder, position: Int, withCover: Boolean) {
        val item = getItem(position)
        when {
            holder is HeaderViewHolder && item is DownloadsListItem.Header -> {
                holder.binding.headerTitle.text = item.title
                holder.binding.headerMeta.text = item.meta
                holder.binding.headerMeta.isVisible = item.meta.isNotEmpty()
            }
            holder is QueueViewHolder && item is DownloadsListItem.QueueItemWrapper -> {
                val queueItem = item.queueItem
                val ctx = holder.binding.root.context
                holder.binding.itemDownloadCard.isClickable = false
                holder.binding.itemDownloadCard.setOnClickListener(null)
                holder.binding.itemDownloadTitle.text = queueItem.title
                holder.binding.itemDownloadSubtitle.text = queueItem.subTitle

                if (withCover) bindCover(holder.binding, queueItem.mediaType, item.coverPath)

                // Pause button for anime queue tasks
                val canPause = queueItem is QueueItem.Anime
                holder.binding.itemDownloadAction.isVisible = canPause
                if (canPause) {
                    holder.binding.itemDownloadAction.setIconResource(R.drawable.ic_round_pause_24)
                    holder.binding.itemDownloadAction.contentDescription = ctx.getString(R.string.downloads_pause)
                    holder.binding.itemDownloadAction.setOnClickListener { onPauseQueueClick(queueItem) }
                }

                holder.binding.itemDownloadCancel.setIconResource(R.drawable.ic_round_close_24)
                holder.binding.itemDownloadCancel.contentDescription =
                    ctx.getString(R.string.downloads_cancel_cd, queueItem.title)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    holder.binding.itemDownloadCancel.tooltipText = ctx.getString(R.string.cancel)
                }

                if (queueItem.isActive) {
                    holder.binding.itemDownloadProgressLayout.isVisible = true
                    holder.binding.itemDownloadQueuedLabel.isVisible = false
                    val progress = item.progress
                    val bar = holder.binding.itemDownloadProgressBar
                    if (progress != null) {
                        bar.isIndeterminate = false
                        bar.setProgressCompat(progress, true)
                        holder.binding.itemDownloadProgressText.text = "$progress%"
                    } else {
                        if (!bar.isIndeterminate) {
                            bar.visibility = View.INVISIBLE
                            bar.isIndeterminate = true
                            bar.visibility = View.VISIBLE
                        }
                        holder.binding.itemDownloadProgressText.setText(R.string.downloads_starting)
                    }
                } else {
                    holder.binding.itemDownloadProgressLayout.isVisible = false
                    holder.binding.itemDownloadQueuedLabel.isVisible = true
                    holder.binding.itemDownloadQueuedLabel.setText(R.string.downloads_queued)
                }

                holder.binding.itemDownloadCancel.setOnClickListener {
                    onCancelQueueClick(queueItem)
                }
            }
            holder is MediaViewHolder && item is DownloadsListItem.PersistedTaskItem -> {
                val task = item.task
                val ctx = holder.binding.root.context
                holder.binding.itemDownloadCard.isClickable = false
                holder.binding.itemDownloadCard.setOnClickListener(null)
                holder.binding.itemDownloadTitle.text = task.title
                holder.binding.itemDownloadSubtitle.text = ctx.getString(R.string.downloads_episode_label, task.episode)

                if (withCover) bindCover(holder.binding, MediaType.ANIME, item.coverPath)

                val isFailed = task.status == AnimeTaskStatus.FAILED
                holder.binding.itemDownloadQueuedLabel.isVisible = true
                holder.binding.itemDownloadQueuedLabel.setText(
                    if (isFailed) R.string.downloads_failed else R.string.downloads_paused,
                )

                val showProgress = task.progress > 0 || task.downloadedBytes > 0L
                holder.binding.itemDownloadProgressLayout.isVisible = showProgress
                if (showProgress) {
                    holder.binding.itemDownloadProgressBar.isIndeterminate = false
                    holder.binding.itemDownloadProgressBar.setProgressCompat(task.progress, false)
                    holder.binding.itemDownloadProgressText.text = if (task.downloadedBytes > 0L && task.totalBytes > 0L) {
                        "${task.progress}% · ${SizeFormatter.formatBytes(task.downloadedBytes)}"
                    } else {
                        "${task.progress}%"
                    }
                }

                holder.binding.itemDownloadAction.isVisible = true
                holder.binding.itemDownloadAction.setIconResource(
                    if (isFailed) R.drawable.ic_round_refresh_24 else R.drawable.ic_round_play_arrow_24,
                )
                holder.binding.itemDownloadAction.contentDescription = ctx.getString(
                    if (isFailed) R.string.downloads_retry else R.string.downloads_resume,
                )
                holder.binding.itemDownloadAction.setOnClickListener { onResumePersistedClick(task) }

                holder.binding.itemDownloadCancel.setIconResource(R.drawable.ic_round_close_24)
                holder.binding.itemDownloadCancel.contentDescription =
                    ctx.getString(R.string.downloads_cancel_cd, task.title)
                holder.binding.itemDownloadCancel.setOnClickListener { onCancelPersistedClick(task) }
            }
            holder is MediaViewHolder && item is DownloadsListItem.DownloadedEpisodeItem -> {
                val ctx = holder.binding.root.context
                val isSelected = selectionMode && item.episode in selectedKeys
                holder.binding.itemDownloadCheckbox.isVisible = selectionMode
                holder.binding.itemDownloadCheckbox.isChecked = isSelected
                holder.binding.itemDownloadCard.isClickable = true
                holder.binding.itemDownloadCard.setOnClickListener {
                    onPlayEpisodeClick(item.title, item.episode)
                }
                holder.binding.itemDownloadCard.setOnLongClickListener { v ->
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    onLongPressEpisode(item.title, item.episode)
                    true
                }
                val baseLabel = ctx.getString(R.string.downloads_episode_label, item.episode)
                holder.binding.itemDownloadTitle.text = if (!item.episodeTitle.isNullOrBlank()) {
                    "$baseLabel · ${item.episodeTitle}"
                } else {
                    baseLabel
                }
                val sizeStr = item.sizeBytes?.let { SizeFormatter.formatBytes(it) }
                holder.binding.itemDownloadSubtitle.text = listOfNotNull(
                    sizeStr,
                    if (item.watched) ctx.getString(R.string.downloads_watched) else null,
                ).joinToString(" · ").ifEmpty { item.title }

                if (withCover) bindCover(holder.binding, MediaType.ANIME, item.coverPath)

                holder.binding.itemDownloadQueuedLabel.isVisible = false
                val progress = item.progressPercent
                holder.binding.itemDownloadProgressLayout.isVisible = progress != null
                if (progress != null) {
                    holder.binding.itemDownloadProgressBar.isIndeterminate = false
                    holder.binding.itemDownloadProgressBar.setProgressCompat(progress, false)
                    holder.binding.itemDownloadProgressText.text = "$progress%"
                }

                holder.binding.itemDownloadAction.isVisible = !selectionMode
                holder.binding.itemDownloadAction.setIconResource(R.drawable.ic_round_play_arrow_24)
                holder.binding.itemDownloadAction.contentDescription = ctx.getString(R.string.downloads_play)
                holder.binding.itemDownloadAction.setOnClickListener {
                    onPlayEpisodeClick(item.title, item.episode)
                }

                holder.binding.itemDownloadCancel.isVisible = !selectionMode
                holder.binding.itemDownloadCancel.setIconResource(R.drawable.ic_round_delete_24)
                holder.binding.itemDownloadCancel.contentDescription =
                    ctx.getString(R.string.downloads_delete_cd, item.episode)
                holder.binding.itemDownloadCancel.setOnClickListener {
                    onDeleteEpisodeClick(item.title, item.episode)
                }
            }
            holder is MediaViewHolder && item is DownloadsListItem.DownloadedMediaItem -> {
                val ctx = holder.binding.root.context
                val key = "${item.type.name}|${item.title}"
                val isSelected = selectionMode && key in selectedKeys
                holder.binding.itemDownloadCheckbox.isVisible = selectionMode
                holder.binding.itemDownloadCheckbox.isChecked = isSelected
                holder.binding.itemDownloadCard.isClickable = true
                holder.binding.itemDownloadCard.setOnClickListener {
                    onOpenMediaClick(item.title, item.type)
                }
                holder.binding.itemDownloadCard.setOnLongClickListener { v ->
                    v.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
                    onLongPressMedia(item.title, item.type)
                    true
                }
                holder.binding.itemDownloadTitle.text = item.title

                val countText = when (item.type) {
                    MediaType.ANIME -> ctx.resources.getQuantityString(
                        R.plurals.downloads_episode_count,
                        item.count,
                        item.count,
                    )
                    else -> ctx.resources.getQuantityString(
                        R.plurals.downloads_chapter_count,
                        item.count,
                        item.count,
                    )
                }
                holder.binding.itemDownloadSubtitle.text = if (item.sizeBytes != null) {
                    "$countText · ${SizeFormatter.formatBytes(item.sizeBytes)}"
                } else {
                    countText
                }

                if (withCover) bindCover(holder.binding, item.type, item.coverPath)

                holder.binding.itemDownloadAction.isVisible = false
                holder.binding.itemDownloadCancel.isVisible = !selectionMode
                holder.binding.itemDownloadCancel.setIconResource(R.drawable.ic_round_delete_24)
                holder.binding.itemDownloadCancel.contentDescription =
                    ctx.getString(R.string.downloads_delete_cd, item.title)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                    holder.binding.itemDownloadCancel.tooltipText = ctx.getString(R.string.delete)
                }
                holder.binding.itemDownloadCancel.setOnClickListener {
                    onDeleteMediaClick(item.title, item.type)
                }

                holder.binding.itemDownloadProgressLayout.isVisible = false
                holder.binding.itemDownloadQueuedLabel.isVisible = false
            }
        }
    }

    private fun bindCover(b: ItemDownloadQueueBinding, type: MediaType, coverPath: String?) {
        val placeholderIcon = when (type) {
            MediaType.ANIME -> R.drawable.ic_round_movie_filter_24
            MediaType.MANGA -> R.drawable.ic_round_import_contacts_24
            MediaType.NOVEL -> R.drawable.ic_round_book_24
        }
        b.itemDownloadPlaceholder.setImageResource(placeholderIcon)
        if (coverPath != null) {
            b.itemDownloadImage.isVisible = true
            val density = b.itemDownloadImage.resources.displayMetrics.density
            val targetW = (56f * density).toInt()
            val targetH = (80f * density).toInt()
            com.bumptech.glide.Glide.with(b.itemDownloadImage)
                .load(coverPath)
                .override(targetW, targetH)
                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.RESOURCE)
                .format(com.bumptech.glide.load.DecodeFormat.PREFER_RGB_565)
                .dontAnimate()
                .into(b.itemDownloadImage)
        } else {
            b.itemDownloadImage.setImageDrawable(null)
            b.itemDownloadImage.isVisible = false
        }
    }

    class HeaderViewHolder(val binding: ItemDownloadsHeaderBinding) : RecyclerView.ViewHolder(binding.root)
    class QueueViewHolder(val binding: ItemDownloadQueueBinding) : RecyclerView.ViewHolder(binding.root)
    class MediaViewHolder(val binding: ItemDownloadQueueBinding) : RecyclerView.ViewHolder(binding.root)
}
