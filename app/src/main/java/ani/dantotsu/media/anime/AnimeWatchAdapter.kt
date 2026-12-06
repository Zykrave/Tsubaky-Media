package ani.dantotsu.media.anime

import android.content.Intent
import android.net.Uri
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.NumberPicker
import androidx.core.content.ContextCompat
import androidx.core.content.ContextCompat.getString
import androidx.core.content.ContextCompat.startActivity
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.currContext
import ani.dantotsu.databinding.CustomDialogLayoutBinding
import ani.dantotsu.databinding.DialogLayoutBinding
import ani.dantotsu.databinding.ItemMediaSourceBinding
import ani.dantotsu.displayTimer
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.SourceSearchDialogFragment
import ani.dantotsu.openSettings
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.others.webview.CookieCatcher
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.OfflineAnimeParser
import ani.dantotsu.parsers.WatchSources
import ani.dantotsu.px
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.toast
import ani.dantotsu.torrent.TorrentWatchEntry
import ani.dantotsu.util.customAlertDialog
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import eu.kanade.tachiyomi.data.notification.Notifications.CHANNEL_SUBSCRIPTION_CHECK
import eu.kanade.tachiyomi.util.system.WebViewUtil
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch


class AnimeWatchAdapter(
    private val media: Media,
    private val fragment: AnimeWatchFragment,
    private val watchSources: WatchSources
) : RecyclerView.Adapter<AnimeWatchAdapter.ViewHolder>() {
    private var autoSelect = true
    var subscribe: MediaDetailsActivity.PopImageButton? = null
    private var _binding: ItemMediaSourceBinding? = null
    private var lastContinueImageUrl: String? = null

    var options: List<String> = listOf()
        set(value) {
            field = value
            updateScanlatorDropdown()
        }
    var hiddenScanlators: MutableList<String> = mutableListOf()
    var scanlatorSelectionListener: ScanlatorSelectionListener? = null

    interface ScanlatorSelectionListener {
        fun onScanlatorsSelected()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val bind =
            ItemMediaSourceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(bind)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val binding = holder.binding
        _binding = binding
        lastContinueImageUrl = null

        binding.faqbutton.setOnClickListener {
            startActivity(
                fragment.requireContext(),
                Intent(fragment.requireContext(), FAQActivity::class.java),
                null
            )
        }
        // Youtube
        if (media.anime?.youtube != null && PrefManager.getVal(PrefName.ShowYtButton)) {
            binding.animeSourceYT.visibility = View.VISIBLE
            binding.animeSourceYT.setOnClickListener {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(media.anime.youtube))
                fragment.requireContext().startActivity(intent)
            }
        }
        binding.animeSourceDubbed.isChecked = media.selected!!.preferDub
        binding.animeSourceDubbedText.text =
            if (media.selected!!.preferDub) binding.root.context.getString(R.string.dubbed) else binding.root.context.getString(
                R.string.subbed
            )

        // PreferDub
        var changing = false
        binding.animeSourceDubbed.setOnCheckedChangeListener { _, isChecked ->
            binding.animeSourceDubbedText.text =
                if (isChecked) binding.root.context.getString(R.string.dubbed) else binding.root.context.getString(
                    R.string.subbed
                )
            if (!changing) fragment.onDubClicked(isChecked)
        }

        // Wrong Title
        binding.mediaSourceSearch.setOnClickListener {
            SourceSearchDialogFragment().show(
                fragment.requireActivity().supportFragmentManager,
                null
            )
        }
        val offline = !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)

        binding.mediaSourceNameContainer.isGone = offline
        binding.mediaSourceSettings.isGone = offline
        binding.mediaSourceSearch.isGone = offline
        binding.mediaSourceTitle.isGone = offline

        // Source Selection
        var source =
            media.selected!!.sourceIndex.let { if (it >= watchSources.names.size) 0 else it }
        setLanguageList(media.selected!!.langIndex, source)
        updateScanlatorDropdown()
        if (watchSources.names.isNotEmpty() && source in 0 until watchSources.names.size) {
            binding.mediaSource.setText(watchSources.names[source])
            watchSources[source].apply {
                this.selectDub = media.selected!!.preferDub
                binding.mediaSourceTitle.text = showUserText
                showUserTextListener = { _binding?.root?.post { _binding?.mediaSourceTitle?.text = it } }
                binding.animeSourceDubbedCont.isVisible = isDubAvailableSeparately()
            }
        }

        val displayNames = watchSources.names.filter { it != "Local" }
        binding.mediaSource.setAdapter(
            ArrayAdapter(
                fragment.requireContext(),
                R.layout.item_dropdown,
                displayNames
            )
        )
        ani.dantotsu.media.SourcePicker.attach(
            binding.mediaSourceNameContainer,
            binding.mediaSourceIcon,
            binding.mediaSource,
            fragment.getString(R.string.source),
            icon = { i ->
                watchSources.names.indexOf(displayNames.getOrNull(i)).takeIf { it >= 0 }
                    ?.let { (watchSources[it] as? DynamicAnimeParser)?.extension?.icon }
            },
            onOpen = { autoSelect = false },
        )
        binding.mediaSourceTitle.isSelected = true
        binding.mediaSource.setOnItemClickListener { _, _, i, _ ->
            val actualIndex = watchSources.names.indexOf(displayNames[i])
            val isOffline = watchSources.isDownloadedSource(actualIndex)
            fragment.onSourceChange(actualIndex).apply {
                binding.mediaSourceTitle.text = showUserText
                showUserTextListener = { _binding?.root?.post { _binding?.mediaSourceTitle?.text = it } }
                changing = true
                binding.animeSourceDubbed.isChecked = selectDub
                changing = false
                binding.animeSourceDubbedCont.isVisible = isDubAvailableSeparately()
                source = actualIndex
                setLanguageList(0, actualIndex)
            }
            subscribeButton(false)
            fragment.loadEpisodes(actualIndex, isOffline)
        }

        ani.dantotsu.media.SourcePicker.attachSheet(
            binding.mediaSourceLanguageContainer,
            binding.mediaSourceLanguage,
            { binding.mediaSourceLanguageLabel.text },
        )
        ani.dantotsu.media.SourcePicker.attachSheet(
            binding.mediaSourceScanlatorContainer,
            binding.mediaSourceScanlator,
            { binding.mediaSourceScanlatorLabel.text },
        )
        binding.mediaSourceLanguage.setOnItemClickListener { _, _, i, _ ->
            // Check if 'extension' and 'selected' properties exist and are accessible
            (watchSources[source] as? DynamicAnimeParser)?.let { ext ->
                ext.sourceLanguage = i
                fragment.onLangChange(i)
                fragment.onSourceChange(media.selected!!.sourceIndex).apply {
                    binding.mediaSourceTitle.text = showUserText
                    showUserTextListener =
                        { MainScope().launch { binding.mediaSourceTitle.text = it } }
                    changing = true
                    binding.animeSourceDubbed.isChecked = selectDub
                    changing = false
                    binding.animeSourceDubbedCont.isVisible = isDubAvailableSeparately()
                    setLanguageList(i, source)
                }
                subscribeButton(false)
                fragment.loadEpisodes(media.selected!!.sourceIndex, true)
            } ?: run { }
        }

        // Settings
        binding.mediaSourceSettings.setOnClickListener {
            (watchSources[source] as? DynamicAnimeParser)?.let { ext ->
                fragment.openSettings(ext.extension)
            }
        }

        // Icons

        // Subscribe
        subscribe = MediaDetailsActivity.PopImageButton(
            fragment.lifecycleScope,
            binding.mediaSourceSubscribe,
            R.drawable.ic_round_notifications_active_24,
            R.drawable.ic_round_notifications_none_24,
            R.color.bg_opp,
            R.color.violet_400,
            fragment.subscribed,
            true
        ) {
            fragment.onNotificationPressed(it, binding.mediaSource.text.toString())
        }

        subscribeButton(false)

        binding.mediaSourceSubscribe.setOnLongClickListener {
            openSettings(fragment.requireContext(), CHANNEL_SUBSCRIPTION_CHECK)
        }

        // Play via Torrent / Magnet (upstream placement). Opens Editotsu's
        // ManualTorrentBottomSheet anchored to the Continue episode.
        updateTorrentButton()
        binding.mediaTorrentButton.setOnClickListener {
            fragment.openManualTorrent(continueEpisodeKey)
        }
        binding.mediaTorrentButton.setOnLongClickListener {
            toast(fragment.getString(R.string.play_via_torrent_magnet))
            true
        }

        // Nested Button
        binding.mediaNestedButton.setOnClickListener {
            val dialogBinding = DialogLayoutBinding.inflate(fragment.layoutInflater)
            dialogBinding.apply {
                var refresh = false
                var run = false
                var reversed = media.selected!!.recyclerReversed
                var style =
                    media.selected!!.recyclerStyle ?: PrefManager.getVal(PrefName.AnimeDefaultView)

                mediaSourceTop.rotation = if (reversed) -90f else 90f
                sortText.text = if (reversed) "Down to up" else "Up to down"
                mediaSourceTop.setOnClickListener {
                    reversed = !reversed
                    mediaSourceTop.rotation = if (reversed) -90f else 90f
                    sortText.text = if (reversed) "Down to up" else "Up to down"
                    run = true
                }

                var metadataApi = PrefManager.getVal<Int>(PrefName.EpisodeMetadataSource) // 0 or 1
                metadataApiText.text = if (metadataApi == 0) "Kitsu" else "AniZip"
                metadataApiTop.setOnClickListener {
                    metadataApi = if (metadataApi == 0) 1 else 0
                    metadataApiText.text = if (metadataApi == 0) "Kitsu" else "AniZip"
                    PrefManager.setVal(PrefName.EpisodeMetadataSource, metadataApi)
                    
                    if (metadataApi == 0) {
                        fragment.loadKitsuEpisodesAsync()
                    }
                    refresh = true
                }
                
                // Grids: icon-only M3 segmented toggle (keeps icon when selected)
                mediaSourceLayoutToggle.check(
                    when (style) {
                        1 -> R.id.mediaSourceGrid
                        2 -> R.id.mediaSourceCompact
                        else -> R.id.mediaSourceList
                    }
                )
                layoutText.setText(
                    when (style) {
                        1 -> R.string.grid
                        2 -> R.string.compact
                        else -> R.string.list
                    }
                )
                mediaSourceLayoutToggle.addOnButtonCheckedListener { _, checkedId, isChecked ->
                    if (!isChecked) return@addOnButtonCheckedListener
                    val nextStyle = when (checkedId) {
                        R.id.mediaSourceGrid -> 1
                        R.id.mediaSourceCompact -> 2
                        else -> 0
                    }
                    if (nextStyle != style) {
                        style = nextStyle
                        layoutText.setText(
                            when (style) {
                                1 -> R.string.grid
                                2 -> R.string.compact
                                else -> R.string.list
                            }
                        )
                        run = true
                    }
                }
                mediaWebviewContainer.setOnClickListener {
                    if (!WebViewUtil.supportsWebView(fragment.requireContext())) {
                        toast(R.string.webview_not_installed)
                    }
                    // Start CookieCatcher activity
                    if (watchSources.names.isNotEmpty() && source in 0 until watchSources.names.size) {
                        val sourceAHH = watchSources[source] as? DynamicAnimeParser
                        val sourceHttp =
                            sourceAHH?.extension?.sources?.firstOrNull() as? AnimeHttpSource
                        val url = sourceHttp?.baseUrl
                        url?.let {
                            refresh = true
                            val headersMap = try {
                                sourceHttp.headers.toMultimap()
                                    .mapValues { it.value.getOrNull(0) ?: "" }
                            } catch (e: Exception) {
                                emptyMap()
                            }
                            val intent =
                                Intent(fragment.requireContext(), CookieCatcher::class.java)
                                    .putExtra("url", url)
                                    .putExtra("headers", headersMap as HashMap<String, String>)
                            startActivity(fragment.requireContext(), intent, null)
                        }
                    }
                }

                //implement Multi download
                downloadNo.setText("0")
                if (media.format == "LOCAL") {
                    animeDownloadContainer.visibility = View.GONE
                    mediaWebviewContainer.visibility = View.GONE
                }
                mediaDownloadTop.setOnClickListener {
                    // Alert dialog asking for the number of Episodes to download
                    fragment.requireContext().customAlertDialog().apply {
                        setTitle("Multi Episode Downloader")
                        setMessage("Enter the number of episodes to download")
                        val input = NumberPicker(currContext())
                        input.minValue = 1
                        input.maxValue = 20
                        input.value = 1
                        setCustomView(input)
                        setPosButton(R.string.ok) {
                            downloadNo.setText("${input.value}")
                        }
                        setNegButton(R.string.cancel)
                        show()
                    }
                }

                resetProgress.setOnClickListener {
                    fragment.requireContext().customAlertDialog().apply {
                        setTitle(" Delete Progress for all episodes of ${media.nameRomaji}")
                        setMessage("This will delete all the locally stored progress for all episodes")
                        setPosButton(R.string.ok) {
                            val prefix = "${media.id}_"
                            val regex = Regex("^${prefix}\\d+$")

                            PrefManager.getAllCustomValsForMedia(prefix)
                                .keys
                                .filter { it.matches(regex) }
                                .onEach { key -> PrefManager.removeCustomVal(key) }
                            snackString("Deleted the progress of all Episodes for ${media.nameRomaji}")
                        }
                        setNegButton(R.string.no)
                        show()
                    }
                }

                resetProgressDef.text = getString(currContext()!!, R.string.clear_stored_episode)

                //animeDownloadContainer.visibility = View.GONE
                fragment.requireContext().customAlertDialog().apply {
                    setTitle("Options")
                    setCustomView(dialogBinding.root)
                    setPosButton("OK") {
                        if (run) fragment.onIconPressed(style, reversed)
                        if (downloadNo.text.toString() != "0") {
                            fragment.multiDownload(n = downloadNo.text.toString().toInt())
                        }
                        if (refresh) fragment.loadEpisodes(source, true)
                    }
                    setNegButton("Cancel") {
                        if (refresh) fragment.loadEpisodes(source, true)
                    }
                    show()
                }
            }
        }
        // Episode Handling
        handleEpisodes()

        //clear progress
        binding.sourceTitle.setOnLongClickListener {
            fragment.requireContext().customAlertDialog().apply {
                setTitle(" Delete Progress for all episodes of ${media.nameRomaji}")
                setMessage("This will delete all the locally stored progress for all episodes")
                setPosButton(R.string.ok) {
                    val prefix = "${media.id}_"
                    val regex = Regex("^${prefix}\\d+$")

                    PrefManager.getAllCustomValsForMedia(prefix)
                        .keys
                        .filter { it.matches(regex) }
                        .onEach { key -> PrefManager.removeCustomVal(key) }
                    snackString("Deleted the progress of all Episodes for ${media.nameRomaji}")
                }
                setNegButton(R.string.no)
                show()
            }
            true
        }
    }

    fun subscribeButton(enabled: Boolean) {
        subscribe?.enabled(enabled)
    }

    // Chips
    fun updateChips(buckets: List<IntRange>, names: Array<String>, selected: Int = 0) {
        val binding = _binding
        if (binding != null) {
            ani.dantotsu.util.PaginationChipHelper.buildChips(
                context = fragment.requireContext(),
                chipGroup = binding.mediaSourceChipGroup,
                scrollView = binding.mediaWatchChipScroll,
                buckets = buckets,
                names = names,
                selected = selected,
                numberOf = MediaNameAdapter::findEpisodeNumber,
                onChipClicked = fragment::onChipClicked,
            )
        }
    }

    /**
     * Key of the episode the Continue card currently shows, or null when the
     * card is hidden. The torrent button anchors to exactly this episode.
     */
    var continueEpisodeKey: String? = null
        private set

    /** Shows the torrent button only while the Torrent add-on is available. */
    fun updateTorrentButton() {
        _binding?.mediaTorrentButton?.isVisible = TorrentWatchEntry.isButtonVisible(
            android.os.Build.VERSION.SDK_INT,
            PrefManager.getVal(PrefName.TorrentEnabled)
        )
    }

    fun clearChips() {
        _binding?.mediaSourceChipGroup?.removeAllViews()
    }

    fun handleEpisodes() {
        val binding = _binding
        continueEpisodeKey = null
        if (binding != null) {
            if (media.anime?.episodes != null && media.anime.episodes!!.isNotEmpty()) {
                val episodes = media.anime.episodes!!.keys.toTypedArray()

                val anilistEp = (media.userProgress ?: 0).plus(1)
                val appEp = PrefManager.getCustomVal<String?>(
                    "${media.id}_current_ep", ""
                )?.let { MediaNameAdapter.findEpisodeNumber(it)?.toInt() ?: it.toIntOrNull() } ?: 1

                val maxAvailableEp = episodes.maxOfOrNull { key ->
                    MediaNameAdapter.findEpisodeNumber(key) ?: media.anime?.episodes?.get(key)?.number?.let { MediaNameAdapter.findEpisodeNumber(it) } ?: 0f
                } ?: episodes.size.toFloat()

                // If user progress already completed all available episodes, hide continue button
                if (media.userProgress != null && media.userProgress!!.toFloat() >= maxAvailableEp && (media.userProgress ?: 0) >= appEp) {
                    binding.sourceContinue.visibility = View.GONE
                    binding.sourceProgressBar.visibility = View.GONE
                    return
                }

                val targetEpNum = (if (anilistEp > appEp) anilistEp else appEp).toFloat()

                // Find matching episode key in media.anime.episodes
                var matchingKey: String? = episodes.find { key ->
                    val epObj = media.anime.episodes?.get(key)
                    MediaNameAdapter.findEpisodeNumber(key) == targetEpNum ||
                    (epObj?.number != null && MediaNameAdapter.findEpisodeNumber(epObj.number) == targetEpNum)
                }

                if (matchingKey == null) {
                    val targetIdx = targetEpNum.toInt() - 1
                    if (targetIdx in episodes.indices) {
                        matchingKey = episodes[targetIdx]
                    }
                }

                var continueEp = matchingKey
                if (continueEp != null && episodes.contains(continueEp)) {
                    handleProgress(
                        binding.itemMediaProgressCont,
                        binding.itemMediaProgress,
                        binding.itemMediaProgressEmpty,
                        media.id,
                        continueEp
                    )
                    val progressWeight = (binding.itemMediaProgress.layoutParams as LinearLayout.LayoutParams).weight
                    if (progressWeight > PrefManager.getVal<Float>(PrefName.WatchPercentage)) {
                        val e = episodes.indexOf(continueEp)
                        if (e != -1 && e + 1 < episodes.size) {
                            continueEp = episodes[e + 1]
                            handleProgress(
                                binding.itemMediaProgressCont,
                                binding.itemMediaProgress,
                                binding.itemMediaProgressEmpty,
                                media.id,
                                continueEp
                            )
                        } else {
                            // User watched the last available episode
                            continueEp = null
                        }
                    }

                    if (continueEp != null && episodes.contains(continueEp)) {
                        continueEpisodeKey = continueEp
                        binding.sourceContinue.visibility = View.VISIBLE
                        val ep = media.anime.episodes!![continueEp]!!

                        val cleanedTitle = ep.title?.let { MediaNameAdapter.removeEpisodeNumber(it) }

                        val continueThumb = ep.thumb ?: FileUrl[media.banner ?: media.cover]
                        if (continueThumb?.url != lastContinueImageUrl) {
                            lastContinueImageUrl = continueThumb?.url
                            binding.itemMediaImage.loadImage(continueThumb, 0)
                        }
                        binding.itemEpisodeFillerView.isVisible = ep.filler
                        binding.itemContinueFiller.isVisible = ep.filler

                        binding.mediaSourceContinueText.text =
                            binding.root.context.getString(
                                R.string.continue_episode, ep.number, "", cleanedTitle
                            )
                        binding.sourceContinue.setOnClickListener {
                            fragment.onEpisodeClick(continueEp)
                        }
                        if (fragment.continueEp) {
                            if (
                                (binding.itemMediaProgress.layoutParams as LinearLayout.LayoutParams)
                                    .weight < PrefManager.getVal<Float>(PrefName.WatchPercentage)
                            ) {
                                binding.sourceContinue.performClick()
                                fragment.continueEp = false
                            }
                        }
                    } else {
                        binding.sourceContinue.visibility = View.GONE
                    }
                } else {
                    binding.sourceContinue.visibility = View.GONE
                }

                binding.sourceProgressBar.visibility = View.GONE

                val sourceFound = media.anime.episodes!!.isNotEmpty()
                val isDownloadedSource =
                    watchSources[media.selected!!.sourceIndex] is OfflineAnimeParser

                if (isDownloadedSource) {
                    binding.sourceNotFound.text = if (sourceFound) {
                        binding.root.context.getString(R.string.source_not_found)
                    } else {
                        binding.root.context.getString(R.string.download_not_found)
                    }
                } else {
                    binding.sourceNotFound.text =
                        binding.root.context.getString(R.string.source_not_found)
                }

                binding.sourceNotFound.isGone = sourceFound
                binding.tryAnotherSourceButton.isVisible = !sourceFound && watchSources.names.count { it != "Local" } > 1
                binding.tryAnotherSourceButton.setOnClickListener {
                    binding.mediaSourceNameContainer.performClick()
                }
                binding.faqbutton.isGone = sourceFound

                if (!sourceFound && PrefManager.getVal(PrefName.SearchSources) && autoSelect) {
                    // indexes into watchSources.names; the dropdown list leaves out "Local"
                    val nextIndex = ani.dantotsu.media.anime.selector.SourceSearchOrder
                        .next(watchSources.names, media.selected!!.sourceIndex)
                    if (nextIndex != null) {
                        binding.mediaSource.setText(watchSources.names[nextIndex], false)
                        fragment.onSourceChange(nextIndex).apply {
                            binding.mediaSourceTitle.text = showUserText
                            showUserTextListener =
                                { _binding?.root?.post { _binding?.mediaSourceTitle?.text = it } }
                            binding.animeSourceDubbed.isChecked = selectDub
                            binding.animeSourceDubbedCont.isVisible = isDubAvailableSeparately()
                            setLanguageList(0, nextIndex)
                        }
                        subscribeButton(false)
                        fragment.loadEpisodes(nextIndex, false)
                    }
                }
            } else if (media.anime?.episodes != null) {
                // loaded and empty: the source has nothing for this title. Null is "still loading".
                binding.sourceContinue.visibility = View.GONE
                clearChips()
                binding.sourceProgressBar.visibility = View.GONE
                binding.sourceNotFound.setText(
                    if (watchSources[media.selected!!.sourceIndex] is OfflineAnimeParser) R.string.download_not_found else R.string.source_not_found
                )
                binding.sourceNotFound.visibility = View.VISIBLE
                binding.tryAnotherSourceButton.isVisible = watchSources.names.count { it != "Local" } > 1
                binding.tryAnotherSourceButton.setOnClickListener {
                    binding.mediaSourceNameContainer.performClick()
                }
                binding.faqbutton.visibility = View.VISIBLE
            } else {
                binding.sourceContinue.visibility = View.GONE
                binding.sourceNotFound.visibility = View.GONE
                binding.tryAnotherSourceButton.visibility = View.GONE
                binding.faqbutton.visibility = View.GONE
                clearChips()
                binding.sourceProgressBar.visibility = View.VISIBLE
            }
        }
    }

    private fun setLanguageList(lang: Int, source: Int) {
        val binding = _binding
        if (watchSources is AnimeSources) {
            val parser = watchSources[source] as? DynamicAnimeParser
            if (parser != null) {
                (watchSources[source] as? DynamicAnimeParser)?.let { ext ->
                    ext.sourceLanguage = lang
                }
                val langs = parser.extension.sources.map { LanguageMapper.getLanguageName(it.lang) }
                val labels = ani.dantotsu.media.SourcePicker.variantLabels(
                    langs, parser.extension.sources.map { it.name })
                val shown = lang.takeIf { it in labels.indices } ?: 0
                binding?.mediaSourceLanguage?.tag = shown
                binding?.mediaSourceLanguage?.setText(labels.getOrNull(shown) ?: "", false)
                binding?.mediaSourceLanguageLabel?.setText(
                    if (labels == langs) R.string.language else R.string.source_variant
                )
                binding?.mediaSourceLanguageIcon?.setImageResource(
                    if (labels == langs) R.drawable.ic_round_translate_24 else R.drawable.ic_round_source_24
                )
                val adapter = ArrayAdapter(fragment.requireContext(), R.layout.item_dropdown, labels)
                val items = adapter.count

                binding?.mediaSourceLanguageContainer?.visibility =
                    if (items > 1) View.VISIBLE else View.GONE
                binding?.mediaSourceLanguage?.setAdapter(adapter)

            }
        }
    }

    fun updateScanlatorDropdown() {
        val binding = _binding ?: return
        if (options.size > 1) {
            binding.mediaSourceScanlatorContainer.visibility = View.VISIBLE
            val label = currActivity()?.getString(R.string.season)
            binding.mediaSourceScanlatorLabel.text = label
            binding.mediaSourceScanlatorContainer.contentDescription = label

            val allText = currActivity()?.getString(R.string.all_seasons) ?: "All seasons"
            val dropdownItems = listOf(allText) + options

            if (media.selected?.scanlators == null && hiddenScanlators.isEmpty()) {
                val defaultSeason = options.firstOrNull()
                if (defaultSeason != null) {
                    hiddenScanlators.addAll(options.filter { it != defaultSeason })
                }
            }

            val selectedText = if (hiddenScanlators.isEmpty() || hiddenScanlators.size >= options.size) {
                allText
            } else {
                val shown = options.firstOrNull { it !in hiddenScanlators }
                shown ?: allText
            }

            binding.mediaSourceScanlator.setText(selectedText, false)
            val adapter = ArrayAdapter(
                fragment.requireContext(),
                R.layout.item_dropdown,
                dropdownItems
            )
            binding.mediaSourceScanlator.setAdapter(adapter)
            binding.mediaSourceScanlator.setOnItemClickListener { _, _, i, _ ->
                if (i == 0) {
                    hiddenScanlators.clear()
                } else {
                    val selectedOption = options.getOrNull(i - 1)
                    hiddenScanlators.clear()
                    if (selectedOption != null) {
                        hiddenScanlators.addAll(options.filter { it != selectedOption })
                    }
                }
                fragment.onScanlatorChange(hiddenScanlators)
                scanlatorSelectionListener?.onScanlatorsSelected()
            }
        } else {
            binding.mediaSourceScanlatorContainer.visibility = View.GONE
        }
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(val binding: ItemMediaSourceBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            displayTimer(media, binding.animeSourceContainer)
        }
    }
}
