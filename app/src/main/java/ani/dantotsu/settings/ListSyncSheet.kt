package ani.dantotsu.settings

import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.connections.mal.ListSyncWorker
import ani.dantotsu.connections.mal.MalListSync
import ani.dantotsu.connections.mal.MalListSync.Side
import ani.dantotsu.connections.mal.MalListSync.What
import ani.dantotsu.databinding.BottomSheetListSyncBinding
import ani.dantotsu.databinding.ItemListSyncChangeBinding
import ani.dantotsu.databinding.ItemListSyncControlsBinding
import ani.dantotsu.databinding.ItemListSyncHeaderBinding
import ani.dantotsu.loadImage
import ani.dantotsu.others.ExpressiveChip
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.checkbox.MaterialCheckBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-height M3 Expressive list sync sheet: direction & daily sync sit in a grouped M3E card
 * that scrolls smoothly with the list, M3E spring filter chips narrow by type/status, sections
 * collapse/expand, and entries render as grouped M3E cards above the pinned Sync button.
 */
class ListSyncSheet : BottomSheetDialogFragment() {
    private enum class Filter { ALL, ANIME, MANGA, MISSING, CHANGED }

    private sealed class ListItem {
        data object Controls : ListItem()
        data class Header(val key: String, val title: String) : ListItem()
        data class Entry(
            val change: MalListSync.Change,
            val first: Boolean,
            val last: Boolean,
        ) : ListItem()
    }

    private var _binding: BottomSheetListSyncBinding? = null
    private val binding get() = _binding!!
    private var controlsBinding: ItemListSyncControlsBinding? = null
    private var main = Side.ANILIST
    private var changes: List<MalListSync.Change> = emptyList()
    private val skipped = HashSet<MalListSync.Change>()
    private val collapsedSections = HashSet<String>()
    private var activeFilter = Filter.ALL
    private var loading = false
    private var statusText: String = ""
    private var writing = false
    private var retrying = false
    private var job: Job? = null
    private val listAdapter = Adapter()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetListSyncBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        main = if (PrefManager.getVal<Int>(PrefName.ListSyncMain) == 1) Side.MAL else Side.ANILIST
        binding.listSyncChanges.layoutManager = LinearLayoutManager(requireContext())
        binding.listSyncChanges.adapter = listAdapter
        binding.listSyncApply.setOnClickListener { write() }
        val base = binding.listSyncRoot.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.listSyncRoot) { v, insets ->
            v.updatePadding(bottom = base + insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
            insets
        }
        compare()
    }

    override fun onStart() {
        super.onStart()
        val sheetHeight = (resources.displayMetrics.heightPixels * 0.90f).toInt()
        (view?.parent as? View)?.let { sheet ->
            sheet.layoutParams = sheet.layoutParams.apply { height = sheetHeight }
            val behavior = BottomSheetBehavior.from(sheet)
            behavior.peekHeight = sheetHeight
            behavior.skipCollapsed = true
            behavior.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    private fun name(side: Side) = getString(if (side == Side.MAL) R.string.myanimelist else R.string.anilist)
    private val other get() = if (main == Side.MAL) Side.ANILIST else Side.MAL
    private val selected get() = changes.filterNot { it in skipped }

    private fun filteredChanges(): List<MalListSync.Change> = when (activeFilter) {
        Filter.ALL -> changes
        Filter.ANIME -> changes.filter { it.isAnime }
        Filter.MANGA -> changes.filter { !it.isAnime }
        Filter.MISSING -> changes.filter { it.target == null }
        Filter.CHANGED -> changes.filter { it.target != null }
    }

    private fun compare() {
        job?.cancel()
        retrying = false
        loading = true
        activeFilter = Filter.ALL
        collapsedSections.clear()
        changes = emptyList()
        skipped.clear()
        statusText = getString(R.string.list_sync_comparing)
        binding.listSyncApply.visibility = View.GONE
        binding.listSyncDivider.visibility = View.GONE
        rebuildRows()
        job = viewLifecycleOwner.lifecycleScope.launch {
            val side = main
            val loaded = withContext(Dispatchers.IO) {
                val anime = MalListSync.load(true, side)
                val manga = MalListSync.load(false, side)
                if (anime == null || manga == null) null else anime + manga
            }
            if (_binding == null) return@launch
            loading = false
            if (loaded == null) {
                statusText = getString(R.string.list_sync_read_failed)
                rebuildRows()
                return@launch
            }
            changes = loaded
            skipped.clear()
            if (loaded.isEmpty()) {
                statusText = getString(R.string.list_sync_same, name(other), name(main))
                binding.listSyncApply.visibility = View.GONE
                binding.listSyncDivider.visibility = View.GONE
                rebuildRows()
            } else {
                binding.listSyncDivider.visibility = View.VISIBLE
                binding.listSyncApply.visibility = View.VISIBLE
                rebuildRows()
                showSelection()
            }
        }
    }

    private fun showSelection() {
        val count = selected.size
        val total = changes.size
        if (!retrying) statusText = getString(R.string.list_sync_selected, count, total)
        controlsBinding?.let { bindControlsState(it) }
        binding.listSyncApply.isEnabled = count > 0 && !writing
        binding.listSyncApply.text = when {
            count == 0 -> getString(R.string.list_sync_nothing_selected)
            retrying -> getString(R.string.list_sync_retry)
            else -> getString(R.string.list_sync_update, name(other))
        }
    }

    private fun write() {
        val side = main
        val todo = selected
        if (todo.isEmpty()) return
        writing = true
        binding.listSyncApply.isEnabled = false
        isCancelable = false
        controlsBinding?.let { bindControlsState(it) }
        job = viewLifecycleOwner.lifecycleScope.launch {
            val failed = ArrayList<MalListSync.Change>()
            todo.forEachIndexed { i, change ->
                statusText = getString(R.string.list_sync_progress, i + 1, todo.size)
                controlsBinding?.listSyncStatus?.text = statusText
                val ok = withContext(Dispatchers.IO) { MalListSync.write(change, side) }
                if (!ok) failed += change
                if (_binding == null) return@launch
            }
            writing = false
            isCancelable = true
            activeFilter = Filter.ALL
            collapsedSections.clear()
            changes = failed
            skipped.clear()
            if (failed.isEmpty()) {
                statusText = getString(R.string.list_sync_done, todo.size, name(other))
                binding.listSyncApply.visibility = View.GONE
                binding.listSyncDivider.visibility = View.GONE
                rebuildRows()
            } else {
                retrying = true
                statusText = getString(R.string.list_sync_done_failed, todo.size - failed.size, failed.size)
                rebuildRows()
                showSelection()
            }
        }
    }

    private fun rebuildRows() {
        val rows = ArrayList<ListItem>()
        rows.add(ListItem.Controls)
        if (!loading && changes.isNotEmpty()) {
            val list = filteredChanges()
            val missing = list.filter { it.target == null }
            val different = list.filter { it.target != null }
            if (missing.isNotEmpty()) {
                rows.add(ListItem.Header("missing", getString(R.string.list_sync_group_missing, name(other), missing.size)))
                if ("missing" !in collapsedSections) {
                    missing.forEachIndexed { idx, c ->
                        rows.add(ListItem.Entry(c, first = idx == 0, last = idx == missing.lastIndex))
                    }
                }
            }
            if (different.isNotEmpty()) {
                rows.add(ListItem.Header("changed", getString(R.string.list_sync_group_changed, different.size)))
                if ("changed" !in collapsedSections) {
                    different.forEachIndexed { idx, c ->
                        rows.add(ListItem.Entry(c, first = idx == 0, last = idx == different.lastIndex))
                    }
                }
            }
        }
        listAdapter.submit(rows)
    }

    private fun bindControls(b: ItemListSyncControlsBinding) {
        controlsBinding = b
        SettingsCards.apply(b.listSyncDirectionCard, first = true, last = false, onSheet = true)
        SettingsCards.apply(b.listSyncAutoRow, first = false, last = true, onSheet = true)

        b.listSyncSwap.setOnClickListener {
            if (writing) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            main = other
            PrefManager.setVal(PrefName.ListSyncMain, if (main == Side.MAL) 1 else 0)
            compare()
        }
        b.listSyncAuto.setOnCheckedChangeListener(null)
        b.listSyncAuto.isChecked = PrefManager.getVal(PrefName.ListSyncAuto)
        b.listSyncAuto.setOnCheckedChangeListener { _, on ->
            PrefManager.setVal(PrefName.ListSyncAuto, on)
            ListSyncWorker.apply(requireContext().applicationContext)
        }
        b.listSyncAutoRow.setOnClickListener { b.listSyncAuto.toggle() }
        b.listSyncSelect.setOnClickListener {
            if (writing) return@setOnClickListener
            val visible = filteredChanges()
            val allVisibleSelected = visible.isNotEmpty() && visible.none { it in skipped }
            if (allVisibleSelected) skipped.addAll(visible) else skipped.removeAll(visible.toSet())
            listAdapter.notifyDataSetChanged()
            showSelection()
        }
        bindControlsState(b)
    }

    private fun bindControlsState(b: ItemListSyncControlsBinding) {
        b.listSyncFrom.text = name(main)
        b.listSyncTo.text = name(other)
        b.listSyncExplain.text = getString(R.string.list_sync_explain, name(other), name(main))
        b.listSyncStatus.text = statusText
        b.listSyncLoading.visibility = if (loading) View.VISIBLE else View.GONE
        b.listSyncSelect.visibility = if (!loading && !writing && changes.isNotEmpty()) View.VISIBLE else View.GONE
        if (b.listSyncSelect.visibility == View.VISIBLE) {
            val visible = filteredChanges()
            val visibleSelected = visible.count { it !in skipped }
            b.listSyncSelect.checkedState = when {
                visible.isEmpty() || visibleSelected == 0 -> MaterialCheckBox.STATE_UNCHECKED
                visibleSelected == visible.size -> MaterialCheckBox.STATE_CHECKED
                else -> MaterialCheckBox.STATE_INDETERMINATE
            }
        }
        bindFilterChips(b)
    }

    private fun bindFilterChips(b: ItemListSyncControlsBinding) {
        val group = b.listSyncFilterGroup
        if (loading || writing || changes.isEmpty()) {
            b.listSyncFilterScroll.visibility = View.GONE
            return
        }
        val animeCount = changes.count { it.isAnime }
        val mangaCount = changes.size - animeCount
        val missingCount = changes.count { it.target == null }
        val changedCount = changes.size - missingCount

        val options = buildList {
            add(Filter.ALL to "${getString(R.string.all)} (${changes.size})")
            if (animeCount > 0 && mangaCount > 0) {
                add(Filter.ANIME to "${getString(R.string.anime)} ($animeCount)")
                add(Filter.MANGA to "${getString(R.string.manga)} ($mangaCount)")
            }
            if (missingCount > 0 && changedCount > 0) {
                add(Filter.MISSING to "Missing ($missingCount)")
                add(Filter.CHANGED to "Out of sync ($changedCount)")
            }
        }
        if (options.size <= 1) {
            b.listSyncFilterScroll.visibility = View.GONE
            return
        }
        b.listSyncFilterScroll.visibility = View.VISIBLE
        val signature = options.joinToString("|") { "${it.first}:${it.second}" }
        if (group.tag == signature) {
            for (i in 0 until group.childCount) {
                val chip = group.getChildAt(i) as? ExpressiveChip ?: continue
                chip.isChecked = chip.tag == activeFilter
            }
            return
        }
        group.tag = signature
        group.removeAllViews()
        val inflater = LayoutInflater.from(b.root.context)
        options.forEach { (filter, label) ->
            val chip = (inflater.inflate(R.layout.item_picker_filter_chip, group, false) as ExpressiveChip).apply {
                id = View.generateViewId()
                tag = filter
                text = label
                isChecked = filter == activeFilter
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (activeFilter != filter) {
                        activeFilter = filter
                        rebuildRows()
                        showSelection()
                    }
                }
            }
            group.addView(chip)
        }
    }

    private fun status(status: String, isAnime: Boolean) = getString(
        when (status) {
            "CURRENT" -> if (isAnime) R.string.list_sync_watching else R.string.list_sync_reading
            "PLANNING" -> R.string.list_sync_planning
            "COMPLETED" -> R.string.list_sync_completed
            "PAUSED" -> R.string.list_sync_paused
            "DROPPED" -> R.string.list_sync_dropped
            else -> if (isAnime) R.string.list_sync_rewatching else R.string.list_sync_rereading
        },
    )

    private fun detail(change: MalListSync.Change): String {
        if (change.target == null) {
            val st = status(change.main.status, change.isAnime)
            return if (change.main.score > 0) getString(R.string.list_sync_missing_scored, st, change.progress, change.main.score)
            else getString(R.string.list_sync_missing, st, change.progress)
        }
        return change.fields.joinToString(" · ") { f ->
            val (from, to) = if (f.what == What.STATUS) status(f.from, change.isAnime) to status(f.to, change.isAnime)
            else f.from to f.to
            val label = getString(
                when (f.what) {
                    What.STATUS -> R.string.list_sync_field_status
                    What.PROGRESS -> R.string.list_sync_field_progress
                    What.SCORE -> R.string.list_sync_field_score
                    What.START -> R.string.list_sync_field_start
                    What.END -> R.string.list_sync_field_end
                },
            )
            getString(R.string.list_sync_field, label, from, to)
        }
    }

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows: List<ListItem> = emptyList()

        fun submit(newRows: List<ListItem>) {
            rows = newRows
            notifyDataSetChanged()
        }

        inner class ControlsHolder(val b: ItemListSyncControlsBinding) : RecyclerView.ViewHolder(b.root)
        inner class HeaderHolder(val b: ItemListSyncHeaderBinding) : RecyclerView.ViewHolder(b.root)
        inner class EntryHolder(val b: ItemListSyncChangeBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemViewType(position: Int) = when (rows[position]) {
            is ListItem.Controls -> 0
            is ListItem.Header -> 1
            is ListItem.Entry -> 2
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return when (viewType) {
                0 -> ControlsHolder(ItemListSyncControlsBinding.inflate(inflater, parent, false))
                1 -> HeaderHolder(ItemListSyncHeaderBinding.inflate(inflater, parent, false))
                else -> EntryHolder(ItemListSyncChangeBinding.inflate(inflater, parent, false))
            }
        }

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = rows[position]) {
                is ListItem.Controls -> bindControls((holder as ControlsHolder).b)
                is ListItem.Header -> {
                    val b = (holder as HeaderHolder).b
                    val collapsed = item.key in collapsedSections
                    b.listSyncHeaderTitle.text = item.title
                    b.listSyncHeaderChevron.rotation = if (collapsed) -90f else 0f
                    b.root.setOnClickListener {
                        it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        if (!collapsedSections.remove(item.key)) collapsedSections.add(item.key)
                        rebuildRows()
                    }
                }
                is ListItem.Entry -> {
                    val b = (holder as EntryHolder).b
                    val change = item.change
                    SettingsCards.apply(b.root, first = item.first, last = item.last, onSheet = true)
                    b.listSyncTitle.text = change.main.title
                    b.listSyncDetail.text = detail(change)
                    b.listSyncCover.loadImage(change.main.cover ?: change.target?.cover)
                    b.listSyncCheck.isChecked = change !in skipped
                    b.root.contentDescription = "${change.main.title}, ${b.listSyncDetail.text}"
                    b.root.setOnClickListener {
                        if (writing) return@setOnClickListener
                        if (!skipped.remove(change)) skipped += change
                        b.listSyncCheck.isChecked = change !in skipped
                        showSelection()
                    }
                }
            }
        }
    }

    override fun onDestroyView() {
        job?.cancel()
        controlsBinding = null
        _binding = null
        super.onDestroyView()
    }
}
