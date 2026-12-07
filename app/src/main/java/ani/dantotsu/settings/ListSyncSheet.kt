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
import ani.dantotsu.databinding.ItemListSyncHeaderBinding
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.checkbox.MaterialCheckBox
import com.google.android.material.chip.Chip
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-height M3E list sync sheet: pick direction, filter by Anime / Manga / Missing / Out of sync,
 * collapse sections, uncheck entries to skip, and sync the rest.
 */
class ListSyncSheet : BottomSheetDialogFragment() {
    private enum class Filter { ALL, ANIME, MANGA, MISSING, CHANGED }
    private data class SectionHeader(val key: String, val title: String)

    private var _binding: BottomSheetListSyncBinding? = null
    private val binding get() = _binding!!
    private var main = Side.ANILIST
    private var changes: List<MalListSync.Change> = emptyList()
    private val skipped = HashSet<MalListSync.Change>()
    private val collapsedSections = HashSet<String>()
    private var activeFilter = Filter.ALL
    private var writing = false
    private var retrying = false
    private var job: Job? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetListSyncBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        main = if (PrefManager.getVal<Int>(PrefName.ListSyncMain) == 1) Side.MAL else Side.ANILIST
        binding.listSyncChanges.layoutManager = LinearLayoutManager(requireContext())
        binding.listSyncSwap.setOnClickListener {
            if (writing) return@setOnClickListener
            it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            main = other
            PrefManager.setVal(PrefName.ListSyncMain, if (main == Side.MAL) 1 else 0)
            compare()
        }
        binding.listSyncAuto.isChecked = PrefManager.getVal(PrefName.ListSyncAuto)
        binding.listSyncAuto.setOnCheckedChangeListener { _, on ->
            PrefManager.setVal(PrefName.ListSyncAuto, on)
            ListSyncWorker.apply(requireContext().applicationContext)
        }
        binding.listSyncAutoRow.setOnClickListener { binding.listSyncAuto.toggle() }
        binding.listSyncSelect.setOnClickListener {
            if (writing) return@setOnClickListener
            val visible = filteredChanges()
            val allVisibleSelected = visible.isNotEmpty() && visible.none { it in skipped }
            if (allVisibleSelected) skipped.addAll(visible) else skipped.removeAll(visible.toSet())
            binding.listSyncChanges.adapter?.notifyDataSetChanged()
            showSelection()
        }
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
        val sheetHeight = (resources.displayMetrics.heightPixels * 0.88f).toInt()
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
        activeFilter = Filter.ALL
        collapsedSections.clear()
        binding.listSyncFrom.text = name(main)
        binding.listSyncTo.text = name(other)
        binding.listSyncExplain.text = getString(R.string.list_sync_explain, name(other), name(main))
        binding.listSyncStatus.setText(R.string.list_sync_comparing)
        binding.listSyncApply.visibility = View.GONE
        binding.listSyncDivider.visibility = View.GONE
        binding.listSyncSelect.visibility = View.GONE
        binding.listSyncFilterScroll.visibility = View.GONE
        binding.listSyncLoading.visibility = View.VISIBLE
        show(emptyList())
        job = viewLifecycleOwner.lifecycleScope.launch {
            val side = main
            val loaded = withContext(Dispatchers.IO) {
                val anime = MalListSync.load(true, side)
                val manga = MalListSync.load(false, side)
                if (anime == null || manga == null) null else anime + manga
            }
            if (_binding == null) return@launch
            binding.listSyncLoading.visibility = View.GONE
            if (loaded == null) {
                binding.listSyncStatus.setText(R.string.list_sync_read_failed)
                return@launch
            }
            show(loaded)
            if (loaded.isEmpty()) {
                binding.listSyncStatus.text = getString(R.string.list_sync_same, name(other), name(main))
            } else {
                binding.listSyncSelect.visibility = View.VISIBLE
                binding.listSyncDivider.visibility = View.VISIBLE
                binding.listSyncApply.visibility = View.VISIBLE
                showSelection()
            }
        }
    }

    private fun showSelection() {
        val count = selected.size
        val total = changes.size
        if (!retrying) binding.listSyncStatus.text = getString(R.string.list_sync_selected, count, total)
        val visible = filteredChanges()
        val visibleSelected = visible.count { it !in skipped }
        binding.listSyncSelect.checkedState = when {
            visible.isEmpty() || visibleSelected == 0 -> MaterialCheckBox.STATE_UNCHECKED
            visibleSelected == visible.size -> MaterialCheckBox.STATE_CHECKED
            else -> MaterialCheckBox.STATE_INDETERMINATE
        }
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
        binding.listSyncSelect.visibility = View.GONE
        binding.listSyncFilterScroll.visibility = View.GONE
        isCancelable = false
        job = viewLifecycleOwner.lifecycleScope.launch {
            val failed = ArrayList<MalListSync.Change>()
            todo.forEachIndexed { i, change ->
                binding.listSyncStatus.text = getString(R.string.list_sync_progress, i + 1, todo.size)
                val ok = withContext(Dispatchers.IO) { MalListSync.write(change, side) }
                if (!ok) failed += change
                if (_binding == null) return@launch
            }
            writing = false
            isCancelable = true
            activeFilter = Filter.ALL
            collapsedSections.clear()
            show(failed)
            if (failed.isEmpty()) {
                binding.listSyncStatus.text = getString(R.string.list_sync_done, todo.size, name(other))
                binding.listSyncApply.visibility = View.GONE
                binding.listSyncDivider.visibility = View.GONE
            } else {
                retrying = true
                binding.listSyncStatus.text =
                    getString(R.string.list_sync_done_failed, todo.size - failed.size, failed.size)
                binding.listSyncSelect.visibility = View.VISIBLE
                showSelection()
            }
        }
    }

    private fun show(list: List<MalListSync.Change>) {
        changes = list
        skipped.clear()
        updateFilterChips()
        rebuildList()
    }

    private fun updateFilterChips() {
        val group = binding.listSyncFilterGroup
        group.removeAllViews()
        if (changes.isEmpty()) {
            binding.listSyncFilterScroll.visibility = View.GONE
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
            binding.listSyncFilterScroll.visibility = View.GONE
            return
        }
        binding.listSyncFilterScroll.visibility = View.VISIBLE
        val ctx = requireContext()
        options.forEach { (filter, label) ->
            val chip = Chip(ctx, null, com.google.android.material.R.attr.chipStyle).apply {
                id = View.generateViewId()
                text = label
                isCheckable = true
                isChecked = filter == activeFilter
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (activeFilter != filter) {
                        activeFilter = filter
                        rebuildList()
                        showSelection()
                    }
                }
            }
            group.addView(chip)
        }
    }

    private fun rebuildList() {
        val list = filteredChanges()
        binding.listSyncChanges.visibility = if (list.isEmpty()) View.GONE else View.VISIBLE
        val missing = list.filter { it.target == null }
        val different = list.filter { it.target != null }
        val rows = ArrayList<Any>()
        if (missing.isNotEmpty()) {
            rows.add(SectionHeader("missing", getString(R.string.list_sync_group_missing, name(other), missing.size)))
            if ("missing" !in collapsedSections) rows.addAll(missing)
        }
        if (different.isNotEmpty()) {
            rows.add(SectionHeader("changed", getString(R.string.list_sync_group_changed, different.size)))
            if ("changed" !in collapsedSections) rows.addAll(different)
        }
        binding.listSyncChanges.adapter = Adapter(rows)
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

    /** [rows] holds collapsible [SectionHeader]s and [MalListSync.Change] entries in display order. */
    private inner class Adapter(private val rows: List<Any>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        inner class Row(val b: ItemListSyncChangeBinding) : RecyclerView.ViewHolder(b.root)
        inner class Header(val b: ItemListSyncHeaderBinding) : RecyclerView.ViewHolder(b.root)

        override fun getItemViewType(position: Int) = if (rows[position] is SectionHeader) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == 0) Header(ItemListSyncHeaderBinding.inflate(inflater, parent, false))
            else Row(ItemListSyncChangeBinding.inflate(inflater, parent, false))
        }

        override fun getItemCount() = rows.size

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val row = rows[position]
            if (holder is Header) {
                val section = row as SectionHeader
                val collapsed = section.key in collapsedSections
                holder.b.listSyncHeaderTitle.text = section.title
                holder.b.listSyncHeaderChevron.rotation = if (collapsed) -90f else 0f
                holder.b.root.setOnClickListener {
                    it.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                    if (!collapsedSections.remove(section.key)) collapsedSections.add(section.key)
                    rebuildList()
                }
                return
            }
            val change = row as MalListSync.Change
            val b = (holder as Row).b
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

    override fun onDestroyView() {
        job?.cancel()
        _binding = null
        super.onDestroyView()
    }
}
