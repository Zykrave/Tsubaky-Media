package ani.dantotsu.profile

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.databinding.FragmentStatisticsBinding
import ani.dantotsu.others.ChipRowTransition
import ani.dantotsu.others.foldingNextValue
import ani.dantotsu.others.foldingVisibleOptions
import ani.dantotsu.others.setClearableText
import ani.dantotsu.others.sharedAxisDirection
import ani.dantotsu.others.sharedAxisX
import ani.dantotsu.profile.ChartBuilder.MediaType
import ani.dantotsu.profile.ChartBuilder.StatType
import ani.dantotsu.setBaseline
import ani.dantotsu.settings.rows.markSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import com.google.android.material.chip.Chip
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StatsRetained : androidx.lifecycle.ViewModel() {
    var primary: Query.StatisticsUser? = null
    var compare: Query.StatisticsUser? = null
    var comparing = false
    var loadedOnce = false
}

class StatsFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        _binding?.statisticList?.let { ani.dantotsu.others.scrollToTop(it) }
    }
    private var _binding: FragmentStatisticsBinding? = null
    private val binding get() = _binding!!

    private lateinit var activity: ProfileActivity
    private lateinit var user: Query.UserProfile
    private lateinit var adapter: StatsAdapter

    // the fetched statistics and the compare toggle live in the activity's view model, so a page
    // rebuilt over them (recreate, rotation) shows them at once instead of fetching again
    private val retained: StatsRetained by activityViewModels()
    private var primaryStats: Query.StatisticsUser?
        get() = retained.primary
        set(value) { retained.primary = value }
    private var compareStats: Query.StatisticsUser?
        get() = retained.compare
        set(value) { retained.compare = value }
    private var isComparing: Boolean
        get() = retained.comparing
        set(value) { retained.comparing = value }
    private var hasLoadedOnce: Boolean
        get() = retained.loadedOnce
        set(value) { retained.loadedOnce = value }

    private var mediaType: MediaType = MediaType.ANIME
    private var statType: StatType = StatType.COUNT

    private var fetchJob: Job? = null
    private var buildJob: Job? = null
    private var compareJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentStatisticsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        activity = requireActivity() as ProfileActivity
        user = arguments?.getSerializableCompat<Query.UserProfile>("user") as Query.UserProfile

        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        mediaType = if (mangaDisabled) {
            MediaType.ANIME
        } else {
            MediaType.fromOrdinal(PrefManager.getVal(PrefName.StatsMediaType))
        }
        statType = StatType.fromOrdinal(PrefManager.getVal(PrefName.StatsMetric))

        adapter = StatsAdapter()

        binding.statisticList.apply {
            layoutManager = LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false)
            adapter = this@StatsFragment.adapter
            itemAnimator = null
            isNestedScrollingEnabled = true
            setBaseline(activity.binding.profileNavBarContainer)
        }

        setupControls()

        binding.statsSwipeRefresh.setOnRefreshListener {
            fetchStatistics(forceRefresh = true)
        }

        fetchStatistics(forceRefresh = false)
    }

    private fun setupControls() {
        val b = binding
        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        b.segmentManga.isVisible = !mangaDisabled
        val initialSegmentId = if (mediaType == MediaType.ANIME || mangaDisabled) R.id.segmentAnime else R.id.segmentManga
        b.mediaTypeGroup.check(initialSegmentId)
        listOf(b.segmentAnime, b.segmentManga).forEach { markSegment(it, null) }

        b.mediaTypeGroup.addOnButtonCheckedListener { group, checkedId, isChecked ->
            group.findViewById<com.google.android.material.button.MaterialButton>(checkedId)?.let {
                markSegment(it, null)
            }
            if (!isChecked) return@addOnButtonCheckedListener
            val next = if (checkedId == R.id.segmentManga) MediaType.MANGA else MediaType.ANIME
            if (next != mediaType) {
                val direction = sharedAxisDirection(mediaType.ordinal, next.ordinal)
                mediaType = next
                PrefManager.setVal(PrefName.StatsMediaType, mediaType.ordinal)
                updateMetricChipLabel()
                rebuildCharts(slideDirection = direction)
            }
        }

        updateMetricChipLabel()
    }

    private fun metricLabel(metric: StatType): String = when (metric) {
        StatType.COUNT -> getString(R.string.stats_metric_count)
        StatType.TIME -> getString(
            if (mediaType == MediaType.ANIME) R.string.stats_metric_hours
            else R.string.stats_metric_chapters
        )
        StatType.AVG_SCORE -> getString(R.string.stats_metric_score)
    }

    private fun updateMetricChipLabel() {
        val row = binding.metricChipRow
        val options = StatType.entries.map { it to metricLabel(it) }
        val folded = statType != StatType.COUNT
        val visible = foldingVisibleOptions(options, statType, StatType.COUNT)
        val transition = ChipRowTransition(row)
        val inflater = LayoutInflater.from(row.context)

        visible.forEach { (value, label) ->
            val isSelected = value == statType
            val chip = transition.chip("choice:$value") {
                inflater.inflate(R.layout.item_search_chip, row, false)
            } as Chip
            if (folded) chip.setClearableText(label) else chip.text = label
            chip.contentDescription = label
            chip.isCheckedIconVisible = false
            chip.isChecked = isSelected
            chip.setOnClickListener {
                chip.isChecked = isSelected
                val next = foldingNextValue(value, statType, StatType.COUNT)
                if (next != statType) {
                    statType = next
                    PrefManager.setVal(PrefName.StatsMetric, statType.ordinal)
                    updateMetricChipLabel()
                    rebuildCharts()
                }
            }
        }

        val canCompare = Anilist.userid != null && user.id != Anilist.userid
        if (canCompare) {
            val label = getString(R.string.stats_compare_chip)
            val compareChip = transition.chip("compare") {
                inflater.inflate(R.layout.item_search_chip, row, false)
            } as Chip
            if (isComparing) compareChip.setClearableText(label) else compareChip.text = label
            compareChip.contentDescription = label
            compareChip.isCheckedIconVisible = false
            compareChip.isChecked = isComparing
            compareChip.setOnClickListener {
                compareChip.isChecked = isComparing
                if (!isComparing) {
                    enableCompare()
                } else {
                    compareJob?.cancel()
                    isComparing = false
                    updateMetricChipLabel()
                    rebuildCharts()
                }
            }
        }

        transition.commit(toStart = true)
    }

    private fun fetchStatistics(forceRefresh: Boolean) {
        if (!forceRefresh && hasLoadedOnce && primaryStats != null) {
            binding.filterContainer.isVisible = true
            binding.statisticProgressBar.isVisible = false
            rebuildCharts()
            return
        }
        fetchJob?.cancel()
        binding.statisticProgressBar.isVisible = true
        binding.statsEmptyContainer.isVisible = false
        if (forceRefresh) binding.statisticList.visibility = View.INVISIBLE
        fetchJob = viewLifecycleOwner.lifecycleScope.launch {
            val fetchedPrimary = withContext(Dispatchers.IO) {
                runCatching { Anilist.query.getUserStatistics(user.id)?.data?.user }.getOrNull()
            }
            val fetchedCompare = if (isComparing && Anilist.userid != null && Anilist.userid != user.id) {
                withContext(Dispatchers.IO) {
                    runCatching { Anilist.query.getUserStatistics(Anilist.userid!!)?.data?.user }.getOrNull()
                }
            } else {
                compareStats
            }
            val b = _binding ?: return@launch
            b.statsSwipeRefresh.isRefreshing = false
            b.statisticProgressBar.isVisible = false
            b.statisticList.isVisible = true
            hasLoadedOnce = true

            if (fetchedPrimary != null) {
                primaryStats = fetchedPrimary
                if (isComparing) compareStats = fetchedCompare
                b.filterContainer.isVisible = true
                rebuildCharts()
            } else if (primaryStats == null) {
                b.filterContainer.isVisible = false
                showErrorState()
            } else {
                snackString(R.string.stats_error_title)
            }
        }
    }

    private fun enableCompare() {
        val selfId = Anilist.userid ?: return
        if (compareStats != null) {
            isComparing = true
            updateMetricChipLabel()
            rebuildCharts()
            return
        }
        compareJob?.cancel()
        binding.statisticProgressBar.isVisible = true
        compareJob = viewLifecycleOwner.lifecycleScope.launch {
            val selfStats = withContext(Dispatchers.IO) {
                runCatching { Anilist.query.getUserStatistics(selfId)?.data?.user }.getOrNull()
            }
            val b = _binding ?: return@launch
            b.statisticProgressBar.isVisible = false
            if (selfStats != null) {
                compareStats = selfStats
                isComparing = true
                updateMetricChipLabel()
                rebuildCharts()
            } else {
                isComparing = false
                updateMetricChipLabel()
                snackString(R.string.stats_compare_failed)
            }
        }
    }

    private fun rebuildCharts(slideDirection: Int = 0) {
        val primary = primaryStats ?: return
        val compare = if (isComparing) compareStats else null
        val activeMedia = mediaType
        val activeMetric = statType
        val youLabel = getString(R.string.stats_compare_you)

        buildJob?.cancel()
        buildJob = viewLifecycleOwner.lifecycleScope.launch {
            val payload = withContext(Dispatchers.Default) {
                ChartBuilder.buildProfileStats(
                    users = listOfNotNull(primary, compare),
                    mediaType = activeMedia,
                    statType = activeMetric,
                    compareLabelOverride = youLabel,
                )
            }
            val b = _binding ?: return@launch
            if (payload.isEmpty) {
                adapter.submit(null, emptyList())
                b.statisticList.isVisible = false
                showEmptyMediaState(payload.hasOtherMediaStats)
                if (slideDirection != 0) b.statsEmptyContainer.sharedAxisX(slideDirection)
            } else {
                b.statsEmptyContainer.isVisible = false
                b.statisticList.isVisible = true
                adapter.submit(payload.summary, payload.sections)
                if (slideDirection != 0) b.statisticList.sharedAxisX(slideDirection)
            }
        }
    }

    private fun showEmptyMediaState(hasOtherMediaStats: Boolean) {
        val b = binding
        val isAnime = mediaType == MediaType.ANIME
        b.statsEmptyTitle.setText(if (isAnime) R.string.stats_empty_anime_title else R.string.stats_empty_manga_title)
        b.statsEmptyBody.setText(R.string.stats_empty_body)
        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        val canSwitch = hasOtherMediaStats && !mangaDisabled
        b.statsEmptyAction.isVisible = canSwitch
        if (canSwitch) {
            b.statsEmptyAction.setText(if (isAnime) R.string.stats_switch_to_manga else R.string.stats_switch_to_anime)
            b.statsEmptyAction.setOnClickListener {
                b.mediaTypeGroup.check(if (isAnime) R.id.segmentManga else R.id.segmentAnime)
            }
        }
        b.statsEmptyContainer.isVisible = true
    }

    private fun showErrorState() {
        val b = binding
        b.statisticList.isVisible = false
        b.statsEmptyTitle.setText(R.string.stats_error_title)
        b.statsEmptyBody.setText(R.string.stats_error_body)
        b.statsEmptyAction.setText(R.string.stats_retry)
        b.statsEmptyAction.isVisible = true
        b.statsEmptyAction.setOnClickListener { fetchStatistics(forceRefresh = true) }
        b.statsEmptyContainer.isVisible = true
    }

    override fun onResume() {
        super.onResume()
        _binding?.statisticList?.setBaseline(activity.binding.profileNavBarContainer)
    }

    override fun onDestroyView() {
        fetchJob?.cancel()
        buildJob?.cancel()
        compareJob?.cancel()
        _binding = null
        super.onDestroyView()
    }

    companion object {
        fun newInstance(user: Query.UserProfile): StatsFragment {
            val args = Bundle().apply {
                putSerializable("user", user)
            }
            return StatsFragment().apply {
                arguments = args
            }
        }
    }
}
