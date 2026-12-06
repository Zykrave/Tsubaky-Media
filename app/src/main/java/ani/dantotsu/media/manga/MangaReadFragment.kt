package ani.dantotsu.media.manga

import android.Manifest
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Toast
import androidx.cardview.widget.CardView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.math.MathUtils.clamp
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentMediaSourceBinding
import ani.dantotsu.download.DownloadsManager
import ani.dantotsu.download.DownloadsManager.Companion.compareName
import ani.dantotsu.download.manga.MangaDownloaderService
import ani.dantotsu.download.manga.MangaServiceDataSingleton
import ani.dantotsu.dp
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.mangareader.ChapterLoaderDialog
import ani.dantotsu.navBarHeight
import ani.dantotsu.setBaseline
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.notifications.subscription.SubscriptionHelper.Companion.saveSubscription
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.MangaParser
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.setNavigationTheme
import ani.dantotsu.settings.extensionprefs.MangaSourcePreferencesFragment
import ani.dantotsu.settings.extensionprefs.sourceChoiceLabels
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import ani.dantotsu.util.StoragePermissions.Companion.accessAlertDialog
import ani.dantotsu.util.StoragePermissions.Companion.hasDirAccess
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.appbar.AppBarLayout
import eu.kanade.tachiyomi.extension.manga.model.MangaExtension
import eu.kanade.tachiyomi.source.ConfigurableSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

open class MangaReadFragment : Fragment(), ScanlatorSelectionListener, ani.dantotsu.others.TabScrollable {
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

    private lateinit var headerAdapter: MangaReadAdapter
    private lateinit var chapterAdapter: MangaChapterAdapter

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

        // Batch 2 correction (Blocker 2): after removeExtra, a recreated
        // activity may bail before binding exists; restored fragments must
        // not touch uninitialized binding (upstream 8966c9bd crash).
        val mediaDetailsActivity = activity as? MediaDetailsActivity
        if (mediaDetailsActivity?.bindingReady == true) {
            val actBinding = mediaDetailsActivity.binding
            val baselineAnchor = actBinding.mediaBottomBarContainer ?: actBinding.commentMessageContainer
            baselineAnchor?.let {
                val includeSystemPaddings = it != actBinding.mediaBottomBarContainer
                binding.mediaSourceRecycler.setBaseline(it, includeSystemNavBar = includeSystemPaddings)
                binding.mediaSourceRecycler.clipToPadding = false
            }
        }
        screenWidth = resources.displayMetrics.widthPixels.dp

        var maxGridSize = (screenWidth / 100f).roundToInt()
        maxGridSize = max(4, maxGridSize - (maxGridSize % 2))

        val gridLayoutManager = GridLayoutManager(requireContext(), maxGridSize)

        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val style = chapterAdapter.getItemViewType(position)

                return when (position) {
                    0 -> maxGridSize
                    else -> when (style) {
                        0 -> maxGridSize
                        1 -> 1
                        else -> maxGridSize
                    }
                }
            }
        }

        binding.mediaSourceRecycler.layoutManager = gridLayoutManager

        binding.mediaSourceSwipeRefresh.apply {
            holdWhileRefreshing = true
            setOnRefreshListener {
                if (!this@MangaReadFragment::media.isInitialized) {
                    isRefreshing = false
                    return@setOnRefreshListener
                }
                lifecycleScope.launch(Dispatchers.IO) {
                    val offline = !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)
                    if (offline && media.format != "LOCAL") {
                        media.selected!!.sourceIndex = model.mangaReadSources!!.list.lastIndex
                    }
                    model.loadMangaChapters(media, media.selected!!.sourceIndex, invalidate = true)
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
            }
        })
        model.scrolledToTop.observe(viewLifecycleOwner) {
            if (it) binding.mediaSourceRecycler.scrollToPosition(0)
        }

        continueEp = model.continueMedia ?: false
        model.getMedia().observe(viewLifecycleOwner) {
            if (it != null) {
                if (this::media.isInitialized) {
                    if (it.manga != null && it.manga?.chapters == null) {
                        it.manga?.chapters = media.manga?.chapters
                    }
                }
                media = it
                progress = View.GONE
                binding.mediaInfoProgressBar.visibility = progress

                if (media.format in setOf("MANGA", "ONE SHOT", "MANHWA", "MANHUA", "ONE_SHOT", "DOUJINSHI") || (media.format == "LOCAL" && media.manga != null)) {
                    // For LOCAL
                    if (media.format != "LOCAL" || media.selected == null) {
                        media.selected = model.loadSelected(media)
                    }

                    subscribed =
                        SubscriptionHelper.isSubscribedOn(media.id, currentSourceName())

                    style = media.selected!!.recyclerStyle
                    reverse = media.selected!!.recyclerReversed

                    if (!loaded) {
                        model.mangaReadSources = if (media.isAdult) HMangaSources else MangaSources

                        headerAdapter = MangaReadAdapter(it, this, model.mangaReadSources!!)
                        headerAdapter.scanlatorSelectionListener = this
                        chapterAdapter =
                            MangaChapterAdapter(
                                style ?: PrefManager.getVal(PrefName.MangaDefaultView), media, this
                            )

                        binding.mediaSourceRecycler.adapter =
                            ConcatAdapter(headerAdapter, chapterAdapter)

                        val adapter = chapterAdapter
                        lifecycleScope.launch(Dispatchers.IO) {
                            // One SAF query per downloaded chapter: off the main thread,
                            // and still before the chapter list loads.
                            downloadManager.reconcileIncompleteDownloads()
                            val downloaded = downloadManager.mangaDownloadedTypes
                                .filter { download -> media.compareName(download.titleName) }
                            withContext(Dispatchers.Main) {
                                downloaded.forEach { adapter.stopDownload(it.uniqueName) }
                            }
                            val offline =
                                !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)
                            if (offline && media.format != "LOCAL") media.selected!!.sourceIndex =
                                model.mangaReadSources!!.list.lastIndex
                            model.loadMangaChapters(media, media.selected!!.sourceIndex)
                        }
                        loaded = true
                    } else {
                        reload()
                    }
                } else {
                    binding.mediaNotSupported.visibility = View.VISIBLE
                    binding.mediaNotSupported.text =
                        getString(R.string.not_supported, media.format ?: "")
                }
            }
        }

        model.getMangaChapters().observe(viewLifecycleOwner) { _ ->
            updateChapters()
        }
    }

    override fun onScanlatorsSelected() {
        updateChapters()
    }

    fun multiDownload(n: Int) {
        // MAX MERGE M3: trigger-layer Wi-Fi gate (bulk path; per-chapter
        // service gate re-checks).
        if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
            snackString(getString(R.string.download_wifi_only_warning))
            return
        }
        lifecycleScope.launch {
            // Get the last viewed chapter
            val selected = media.userProgress ?: 0
            val chapters = media.manga?.chapters?.values?.toList()
            // Ensure chapters are available in the extensions
            if (chapters.isNullOrEmpty() || n < 1) return@launch
            // Find the index of the last viewed chapter
            val progressChapterIndex = (chapters.indexOfFirst {
                MediaNameAdapter.findChapterNumber(it.number)?.toInt() == selected
            } + 1).coerceAtLeast(0)
            // Calculate the end value for the range of chapters to download
            val endIndex = (progressChapterIndex + n).coerceAtMost(chapters.size)
            // Get the list of chapters to download
            val chaptersToDownload = chapters.subList(progressChapterIndex, endIndex)
            // Trigger the download for each chapter sequentially
            for (chapter in chaptersToDownload) {
                try {
                    downloadChapterSequentially(chapter)
                } catch (e: Exception) {
                    context?.let { ctx ->
                        Toast.makeText(ctx, "Failed to download chapter: ${chapter.title ?: chapter.number}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            context?.let { ctx ->
                Toast.makeText(ctx, "All downloads completed!", Toast.LENGTH_SHORT).show()
            }
        }
    }
    private suspend fun downloadChapterSequentially(chapter: MangaChapter) {
        withContext(Dispatchers.Main) {
            if (isAdded) onMangaChapterDownloadClick(chapter)
        }
        delay(2000) // Stagger multi-chapter enqueue
    }


    private fun updateChapters() {
        val loadedChapters = model.getMangaChapters().value
        if (loadedChapters != null) {
            val chapters = loadedChapters[media.selected!!.sourceIndex]
            if (chapters != null) {
                headerAdapter.options = getScanlators(chapters)
                val filteredChapters =
                    if (model.mangaReadSources?.get(media.selected!!.sourceIndex) is OfflineMangaParser) {
                        chapters
                    } else {
                        chapters.filterNot { (_, chapter) ->
                            chapter.scanlator in headerAdapter.hiddenScanlators
                        }
                    }

                media.manga?.chapters = filteredChapters.toMutableMap()

                //CHIP GROUP
                val total = filteredChapters.size
                start = 0
                end = null
                val buckets = ani.dantotsu.util.PaginationChipHelper.computeBuckets(total)
                headerAdapter.clearChips()
                if (buckets.isNotEmpty()) {
                    val arr = filteredChapters.keys.toTypedArray()
                    val position = clamp(media.selected!!.chip, 0, buckets.lastIndex)
                    val range = buckets[position]
                    start = range.first
                    end = range.last
                    headerAdapter.updateChips(buckets, arr, position)
                }

                headerAdapter.subscribeButton(true)
                reload()
            }
        }
    }

    private fun getScanlators(chap: MutableMap<String, MangaChapter>?): List<String> {
        val scanlators = mutableListOf<String>()
        if (chap != null) {
            val chapters = chap.values
            for (chapter in chapters) {
                scanlators.add(chapter.scanlator ?: "Unknown")
            }
        }
        return scanlators.distinct()
    }

    fun onSourceChange(i: Int): MangaParser {
        media.manga?.chapters = null
        reload()
        val selected = model.loadSelected(media)
        model.mangaReadSources?.get(selected.sourceIndex)?.showUserTextListener = null
        selected.sourceIndex = i
        selected.server = null
        model.saveSelected(media.id, selected, media)
        // The subscription keeps its own source; the bell shows whether it uses this one.
        subscribed = SubscriptionHelper.isSubscribedOn(media.id, model.mangaReadSources?.names?.getOrNull(i))
        if (this::headerAdapter.isInitialized) headerAdapter.subscribe?.setState(subscribed)
        media.selected = selected
        return model.mangaReadSources?.get(i)!!
    }

    fun onLangChange(i: Int, saveName: String) {
        val selected = model.loadSelected(media)
        selected.langIndex = i
        model.saveSelected(media.id, selected, media)
        media.selected = selected
        PrefManager.removeCustomVal("${saveName}_${media.id}")
    }

    fun onScanlatorChange(list: List<String>) {
        val selected = model.loadSelected(media)
        selected.scanlators = list
        model.saveSelected(media.id, selected, media)
        media.selected = selected
    }

    fun loadChapters(i: Int, invalidate: Boolean) {
        lifecycleScope.launch(Dispatchers.IO) { model.loadMangaChapters(media, i, invalidate) }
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
        media.selected?.sourceIndex?.let { model.mangaReadSources?.names?.getOrNull(it) }

    fun onNotificationPressed(subscribed: Boolean, source: String) {
        this.subscribed = subscribed
        saveSubscription(media, subscribed)
        if (subscribed) {
            SubscriptionHelper.saveSource(media.id, source)
            // Only what comes after the list shown now counts as new.
            SubscriptionHelper.saveLatest(
                media.id,
                maxOf(media.manga?.chapters?.values?.maxOfOrNull { MediaNameAdapter.findChapterNumber(it.number) ?: 0f } ?: 0f, media.userProgress?.toFloat() ?: 0f)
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

    fun openSettings(pkg: MangaExtension.Installed) {
        val changeUIVisibility: (Boolean) -> Unit = { show ->
            if (isAdded) (activity as? MediaDetailsActivity)?.setSourcePrefsVisible(!show)
        }
        val allSettings = pkg.sources.filterIsInstance<ConfigurableSource>()
        if (allSettings.isEmpty()) {
            Toast.makeText(requireContext(), getString(R.string.extensions_not_configurable), Toast.LENGTH_SHORT)
                .show()
            return
        }
        val open: (ConfigurableSource) -> Unit = { source ->
            changeUIVisibility(false)
            val fragment = MangaSourcePreferencesFragment().getInstance(source.id, pkg.name) {
                changeUIVisibility(true)
                loadChapters(media.selected!!.sourceIndex, true)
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

    fun onMangaChapterClick(i: MangaChapter) {
        model.continueMedia = false
        media.manga?.chapters?.get(i.uniqueNumber())?.let {
            media.manga?.selectedChapter = i
            model.saveSelected(media.id, media.selected!!, media)
            ChapterLoaderDialog.newInstance(it, true)
                .show(requireActivity().supportFragmentManager, "dialog")
        }
    }

    fun onMangaChapterDownloadClick(i: MangaChapter) {
        activity?.let {
            if (!isNotificationPermissionGranted()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ActivityCompat.requestPermissions(
                        it,
                        arrayOf(Manifest.permission.POST_NOTIFICATIONS),
                        1
                    )
                }
            }
            fun continueDownload() {
                // MAX MERGE M3 (upstream 3dbce385): trigger-layer Wi-Fi gate.
                if (PrefManager.getVal<Boolean>(PrefName.DownloadWifiOnly) && !ani.dantotsu.isWifiConnected(requireContext())) {
                    snackString(getString(R.string.download_wifi_only_warning))
                    return
                }
                val uniqueNum = i.uniqueNumber()
                if (chapterAdapter.isDownloading(uniqueNum) || chapterAdapter.isDownloaded(uniqueNum)) {
                    return
                }
                chapterAdapter.startDownload(uniqueNum)
                model.continueMedia = false
                media.manga?.chapters?.get(uniqueNum)?.let { chapter ->
                    val appContext = context?.applicationContext ?: return
                    val chapterName = chapter.title ?: chapter.number
                    val parser =
                        model.mangaReadSources?.get(media.selected!!.sourceIndex) as? DynamicMangaParser
                    parser?.let {
                        CoroutineScope(Dispatchers.IO).launch {
                            try {
                                val images = parser.imageList(chapter.sChapter)

                                // Create a download task
                                val downloadTask = MangaDownloaderService.DownloadTask(
                                    title = media.mainName(),
                                    chapter = chapterName,
                                    scanlator = chapter.scanlator ?: "Unknown",
                                    imageData = images,
                                    sourceMedia = media,
                                    retries = 25,
                                    simultaneousDownloads = 2
                                )

                                val isAlreadyQueued = MangaServiceDataSingleton.downloadQueue.any { it.title == media.mainName() && it.chapter == chapterName } ||
                                    synchronized(MangaServiceDataSingleton.currentTasks) {
                                        MangaServiceDataSingleton.currentTasks.any { it.title == media.mainName() && it.chapter == chapterName }
                                    }
                                if (!isAlreadyQueued) {
                                    // Assign a monotonic attempt id at enqueue time so that
                                    // a later cancellation can classify this attempt as old
                                    // (<= cutoff) vs a fresh retry (> cutoff) atomically.
                                    downloadTask.attemptId = MangaServiceDataSingleton.downloadOwnership.issueAttemptId()
                                    MangaServiceDataSingleton.downloadQueue.offer(downloadTask)
                                }

                                val intent = Intent(appContext, MangaDownloaderService::class.java)
                                withContext(Dispatchers.Main) {
                                    ContextCompat.startForegroundService(appContext, intent)
                                }
                                MangaServiceDataSingleton.isServiceRunning = true
                            } catch (e: Exception) {
                                withContext(Dispatchers.Main) {
                                    if (isAdded) chapterAdapter.purgeDownload(uniqueNum)
                                }
                            }
                        }
                    }
                }
            }
            if (!hasDirAccess(it)) {
                (it as MediaDetailsActivity).accessAlertDialog(it.launcher) { success ->
                    if (success) {
                        continueDownload()
                    } else {
                        snackString(getString(R.string.download_permission_required))
                    }
                }
            } else {
                continueDownload()
            }
        }
    }

    private fun isNotificationPermissionGranted(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ActivityCompat.checkSelfPermission(
                requireContext(),
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }


    /**
     * Sends the authoritative serialized delete as an EXPLICIT command to the
     * non-exported [MangaDownloaderService]. `startForegroundService` starts the
     * service when needed (a completed chapter is usually deleted long after the
     * service stopped), and `onStartCommand` handles the command however the service
     * was started — so delete works even with no live service/receiver. Never a
     * dynamic broadcast: destructive delete must not be externally invokable, and a
     * broadcast would silently no-op when the service is stopped.
     */
    private fun sendDeleteChapterCommand(i: MangaChapter) {
        val intent = Intent(requireContext(), MangaDownloaderService::class.java).apply {
            action = MangaDownloaderService.ACTION_DELETE_CHAPTER
            putExtra(MangaDownloaderService.EXTRA_CHAPTER, i.number)
            putExtra(MangaDownloaderService.EXTRA_TITLE, media.mainName())
            putExtra(MangaDownloaderService.EXTRA_UNIQUE_NUMBER, i.uniqueNumber())
        }
        ContextCompat.startForegroundService(requireContext(), intent)
    }

    fun onMangaChapterRemoveDownloadClick(i: MangaChapter) {
        // Authoritative serialized delete: the service reserves the delete
        // synchronously at invocation, cancels/joins any live owner for this physical
        // key, retires old queue/job bookkeeping, then runs the synchronous metadata +
        // physical deletion inside the takeover barrier, reporting success vs failure
        // honestly. The UI (purge + offline reload, or failure notice) happens on the
        // ordered delete-result broadcast.
        sendDeleteChapterCommand(i)
    }

        fun onMangaChapterStopDownloadClick(i: MangaChapter) {
        // Authoritative serialized Stop/Delete: exactly one service transaction per
        // physical key (invocation-time reservation, old-owner cancel+join, queue/job
        // retirement, synchronous metadata + physical deletion inside the takeover
        // barrier, honest result). No independent immediate
        // downloadManager.removeDownload() here: that call used to delete files outside
        // the barrier while the old owner could still commit COMPLETE from a cached
        // valid snapshot afterwards. The UI purge happens on the ordered
        // delete-result broadcast below.
        sendDeleteChapterCommand(i)
    }

    private val downloadStatusReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!this@MangaReadFragment::chapterAdapter.isInitialized) return
            when (intent.action) {
                ACTION_DOWNLOAD_STARTED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let { chapterAdapter.startDownload(it) }
                }

                ACTION_DOWNLOAD_FINISHED -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let { chapterAdapter.stopDownload(it) }
                }

                ACTION_DOWNLOAD_FAILED -> {
                    // Ordered delete FAILURE: the physical deletion did not happen, so
                    // files + metadata are intact. Never purge — surface the failure so
                    // the user can retry.
                    if (intent.getBooleanExtra(
                            MangaDownloaderService.EXTRA_MANGA_DELETE_FAILED,
                            false
                        )
                    ) {
                        snackString("Failed to delete chapter")
                        return@onReceive
                    }
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    chapterNumber?.let {
                        // purgeDownload covers both in-progress (Stop) and completed
                        // (Remove) entries: it clears active + downloaded state.
                        chapterAdapter.purgeDownload(it)
                    }
                    // Ordered delete completion (sent only after the authoritative
                    // service transaction finished its synchronous deletion): refresh
                    // an offline listing, preserving the old Remove-path behavior now
                    // for every authoritative delete.
                    if (intent.getBooleanExtra(
                            MangaDownloaderService.EXTRA_MANGA_DELETED,
                            false
                        )
                    ) {
                        runCatching {
                            val isOffline =
                                model.mangaReadSources?.get(media.selected?.sourceIndex ?: 0) is OfflineMangaParser
                            if (isOffline) {
                                model.invalidateMangaSource(media.selected?.sourceIndex ?: 0)
                                loadChapters(media.selected?.sourceIndex ?: 0, true)
                            }
                        }
                    }
                }

                ACTION_DOWNLOAD_PROGRESS -> {
                    val chapterNumber = intent.getStringExtra(EXTRA_CHAPTER_NUMBER)
                    val progress = intent.getIntExtra("progress", 0)
                    val downloadedBytes = intent.getLongExtra(EXTRA_DOWNLOADED_BYTES, -1L)
                    val estimatedTotalBytes = intent.getLongExtra(EXTRA_ESTIMATED_TOTAL_BYTES, -1L)
                    chapterNumber?.let {
                        chapterAdapter.updateDownloadProgress(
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

        // Find latest chapter for subscription
        selected.latest =
            media.manga?.chapters?.values?.maxOfOrNull {
                MediaNameAdapter.findChapterNumber(it.number) ?: 0f
            } ?: 0f
        selected.latest =
            media.userProgress?.toFloat()?.takeIf { selected.latest < it } ?: selected.latest

        model.saveSelected(media.id, selected, media)
        headerAdapter.handleChapters()
        val oldCount = chapterAdapter.arr.size
        val oldType = chapterAdapter.layoutType
        var arr: ArrayList<MangaChapter> = arrayListOf()
        if (media.manga!!.chapters != null) {
            val end = if (end != null && end!! < media.manga!!.chapters!!.size) end else null
            arr.addAll(
                media.manga!!.chapters!!.values.toList()
                    .slice(start..(end ?: (media.manga!!.chapters!!.size - 1)))
            )
            if (reverse)
                arr = (arr.reversed() as? ArrayList<MangaChapter>) ?: arr
        }
        val newType: Int = style ?: PrefManager.getVal(PrefName.MangaDefaultView)
        if (oldCount > 0 && oldCount == arr.size && oldType == newType && chapterAdapter.arr.first().uniqueNumber() == arr.first().uniqueNumber()) {
            // same rows, same layout (late thumbnail or filler data): rebind in place, the scroll stays
            chapterAdapter.arr = arr
            chapterAdapter.notifyItemRangeChanged(0, arr.size, Unit) // a payload: no change crossfade
        } else {
            chapterAdapter.arr = arrayListOf()
            chapterAdapter.notifyItemRangeRemoved(0, oldCount)
            chapterAdapter.arr = arr
            chapterAdapter.updateType(newType)
            chapterAdapter.notifyItemRangeInserted(0, arr.size)
        }
    }

    override fun onDestroyView() {
        runCatching { requireContext().unregisterReceiver(downloadStatusReceiver) }
        super.onDestroyView()
        _binding = null
    }

    override fun onDestroy() {
        model.mangaReadSources?.flushText()
        super.onDestroy()
    }

    private var state: Parcelable? = null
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
        const val EXTRA_CHAPTER_NUMBER = "extra_chapter_number"
        const val EXTRA_DOWNLOADED_BYTES = "extra_downloaded_bytes"
        const val EXTRA_ESTIMATED_TOTAL_BYTES = "extra_estimated_total_bytes"
    }
}
