package ani.dantotsu.media

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Paint
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.core.graphics.ColorUtils
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.LinearSmoothScroller
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemGenreTagSectionBinding
import ani.dantotsu.databinding.SheetGenreTagBinding
import ani.dantotsu.media.GenreTagGroups.Entry
import ani.dantotsu.media.GenreTagGroups.Group
import ani.dantotsu.media.GenreTagGroups.Kind
import ani.dantotsu.media.GenreTagGroups.Mark
import ani.dantotsu.others.ChipRowTransition
import ani.dantotsu.others.ExpressiveChip
import ani.dantotsu.others.setClearableText
import ani.dantotsu.others.useChoiceChips
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as MR

/**
 * Genres and tags in one sheet. The mode above the list says what a tap does (include or exclude);
 * tag categories show their first few and unfold; the strip jumps between them; what is picked sits
 * at the bottom with the way out.
 */
object GenreTagSheet {

    fun show(
        context: Context,
        filters: AniMangaSearchResults,
        rescue: Boolean = PrefManager.getVal(PrefName.RescueMode),
        availableGenres: List<String>? = null,
        availableTags: List<String>? = null,
        onChanged: () -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val genres = (availableGenres ?: Anilist.genres.orEmpty()).filter { PrefManager.getVal<Boolean>(PrefName.AdultOnly) || !it.equals("hentai", true) }
        val tags = if (rescue) emptyList() else (availableTags ?: Anilist.tags?.get(filters.isAdult).orEmpty())
        val categories = Anilist.tagCategories.ifEmpty {
            GenreTagGroups.decodeCategories(PrefManager.getVal(PrefName.TagCategories))
        }
        val groups = GenreTagGroups.groups(
            genres = genres,
            tags = tags,
            categories = categories,
            genresTitle = context.getString(R.string.genres),
            otherTitle = context.getString(R.string.tags),
        )
        if (groups.isEmpty()) return null

        val incGenres = filters.genres.orEmpty().toMutableList()
        val excGenres = filters.excludedGenres.orEmpty().toMutableList()
        val incTags = filters.tags.orEmpty().toMutableList()
        val excTags = filters.excludedTags.orEmpty().toMutableList()
        var mode = Mark.INCLUDE

        val dialog = BottomSheetDialog(context)
        val inflater = LayoutInflater.from(context)
        val b = SheetGenreTagBinding.inflate(inflater)
        if (rescue) {
            val genresWord = context.getString(R.string.genres)
            b.genreTagTitle.text = genresWord
            b.genreTagSearchText.hint = context.getString(R.string.search_hint, genresWord.lowercase())
        }

        fun markOf(entry: Entry): Mark = when (entry.kind) {
            Kind.GENRE -> GenreTagGroups.markOf(entry.name, incGenres, excGenres)
            Kind.TAG -> GenreTagGroups.markOf(entry.name, incTags, excTags)
        }

        fun setMark(entry: Entry, mark: Mark) = when (entry.kind) {
            Kind.GENRE -> GenreTagGroups.set(entry.name, mark, incGenres, excGenres)
            Kind.TAG -> GenreTagGroups.set(entry.name, mark, incTags, excTags)
        }

        lateinit var adapter: SectionAdapter
        lateinit var changed: () -> Unit

        fun renderDock() {
            val selected = GenreTagGroups.selected(incGenres, excGenres, incTags, excTags)
            if (b.genreTagSelectedScroll.isVisible != selected.isNotEmpty() && b.root.isLaidOut) {
                b.genreTagSelectedSlot.smoothNext()
            }
            b.genreTagSelectedScroll.isVisible = selected.isNotEmpty()
            val row = ChipRowTransition(b.genreTagSelectedRow)
            for (item in selected) {
                val chip = row.chip("${item.entry.kind}:${item.entry.name}") {
                    inflater.inflate(R.layout.item_genre_tag_chip, b.genreTagSelectedRow, false).also {
                        it.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                            marginEnd = (8 * context.resources.displayMetrics.density).toInt()
                        }
                    }
                } as ExpressiveChip
                paint(chip, item.entry, item.mark, docked = true)
                chip.setClearableText(if (item.mark == Mark.EXCLUDE) "\u2212 ${item.entry.name}" else item.entry.name)
                chip.contentDescription = context.getString(R.string.remove_filter, item.entry.name)
                chip.setOnClickListener {
                    setMark(item.entry, Mark.NONE)
                    changed()
                    adapter.refresh()
                }
            }
            row.commit()
            b.genreTagCount.isVisible = selected.isNotEmpty()
            b.genreTagReset.isEnabled = selected.isNotEmpty()
            if (selected.isNotEmpty()) {
                b.genreTagCount.text = selected.size.toString()
                b.genreTagCount.contentDescription = context.resources.getQuantityString(
                    R.plurals.search_filters_active_count_cd, selected.size, selected.size,
                )
            }
        }

        changed = {
            filters.genres = incGenres.toMutableList()
            filters.excludedGenres = excGenres.toMutableList()
            filters.tags = incTags.toMutableList()
            filters.excludedTags = excTags.toMutableList()
            renderDock()
            onChanged()
        }

        adapter = SectionAdapter(
            groups = groups,
            markOf = ::markOf,
            countOf = { GenreTagGroups.selectedCountInGroup(it, incGenres, excGenres, incTags, excTags) },
            totalSelected = { incGenres.size + excGenres.size + incTags.size + excTags.size },
            onTap = { entry ->
                val next = markOf(entry).tapped(mode)
                setMark(entry, next)
                changed()
                next
            },
        )
        val layoutManager = LinearLayoutManager(context)
        b.genreTagList.layoutManager = layoutManager
        b.genreTagList.adapter = adapter
        b.genreTagList.itemAnimator = null

        val sections = groups.map { it.section }.distinct()
        val jumpChips = if (sections.size < 2) emptyList() else sections.map { section ->
            (inflater.inflate(R.layout.item_jump_chip, b.genreTagJump, false) as Chip).apply {
                id = View.generateViewId()
                text = section
                b.genreTagJump.addView(this)
            }
        }
        b.genreTagJump.useChoiceChips()
        b.genreTagJumpScroll.isVisible = jumpChips.isNotEmpty()
        // while a tap on the strip is still scrolling, the list doesn't move the choice
        var jumping = false
        var shownSection = sections.first()
        fun follow(section: String) {
            val chip = jumpChips.getOrNull(sections.indexOf(section)) ?: return
            if (shownSection == section) return
            shownSection = section
            b.genreTagJump.check(chip.id)
            b.genreTagJumpScroll.post {
                b.genreTagJumpScroll.smoothScrollTo(chip.left - (b.genreTagJumpScroll.width - chip.width) / 2, 0)
            }
        }
        jumpChips.forEachIndexed { i, chip ->
            chip.setOnClickListener {
                jumping = true
                follow(sections[i])
                val scroller = object : LinearSmoothScroller(context) {
                    override fun getVerticalSnapPreference() = SNAP_TO_START
                }
                scroller.targetPosition = groups.indexOfFirst { it.section == sections[i] }
                layoutManager.startSmoothScroll(scroller)
            }
        }
        jumpChips.firstOrNull()?.let { b.genreTagJump.check(it.id) }
        b.genreTagList.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(list: RecyclerView, state: Int) {
                if (state != RecyclerView.SCROLL_STATE_SETTLING) jumping = false
            }

            override fun onScrolled(list: RecyclerView, dx: Int, dy: Int) {
                if (jumping || dy == 0) return
                val last = !list.canScrollVertically(1)
                val at = if (last) layoutManager.findLastVisibleItemPosition() else layoutManager.findFirstVisibleItemPosition()
                adapter.groupAt(at)?.let { follow(it.section) }
            }
        })

        fun color(attr: Int) = MaterialColors.getColor(b.root, attr)
        b.genreTagMode.setSegmentColors(
            b.genreTagExclude,
            container = checkedColors(color(MR.attr.colorErrorContainer), color(MR.attr.colorSurfaceContainerHigh)),
            content = checkedColors(color(MR.attr.colorOnErrorContainer), color(MR.attr.colorOnSurfaceVariant)),
        )
        b.genreTagMode.addOnButtonCheckedListener { _, id, checked ->
            if (checked) mode = if (id == R.id.genreTagExclude) Mark.EXCLUDE else Mark.INCLUDE
        }

        renderDock()
        b.genreTagReset.setOnClickListener {
            listOf(incGenres, excGenres, incTags, excTags).forEach { it.clear() }
            changed()
            adapter.refresh()
        }
        b.genreTagDone.setOnClickListener { dialog.dismiss() }

        b.genreTagEmpty.emptyIcon.setImageResource(R.drawable.ic_round_search_24)
        b.genreTagEmpty.emptyText.setText(R.string.genre_tag_empty)
        b.genreTagSearchText.doAfterTextChanged { text ->
            val query = text?.toString().orEmpty().trim()
            b.genreTagSearchClear.isVisible = query.isNotEmpty()
            b.genreTagJumpScroll.isVisible = query.isEmpty() && jumpChips.isNotEmpty()
            val found = GenreTagGroups.search(groups, query)
            val none = query.isNotEmpty() && found.isEmpty()
            b.genreTagEmpty.root.isVisible = none
            b.genreTagList.isVisible = !none
            adapter.show(query, found)
            b.genreTagList.scrollToPosition(0)
            follow(sections.first())
        }
        b.genreTagSearchClear.setOnClickListener {
            b.genreTagSearchText.setText("")
            b.genreTagSearchText.requestFocus()
        }

        dialog.setContentView(b.root)
        val dockPadding = b.genreTagDock.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            b.genreTagDock.updatePadding(bottom = dockPadding + insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom)
            // typing: the room goes to the matches
            b.genreTagDock.isVisible = !insets.isVisible(WindowInsetsCompat.Type.ime())
            insets
        }
        dialog.setTitle(b.genreTagTitle.text)
        dialog.behavior.skipCollapsed = true
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.show()
        dialog.findViewById<View>(MR.id.design_bottom_sheet)?.let { sheet ->
            sheet.backgroundTintList = ColorStateList.valueOf(color(MR.attr.colorSurfaceContainerLow))
            sheet.updateLayoutParams { height = (context.resources.displayMetrics.heightPixels * 0.92f).toInt() }
        }
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    private fun checkedColors(on: Int, off: Int) = ColorStateList(
        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
        intArrayOf(on, off),
    )

    /** Outlined, filled pill or struck-through error pill. Width never changes, so nothing reflows under the finger; docked, a minus reads better. */
    private fun paint(chip: ExpressiveChip, entry: Entry, mark: Mark, docked: Boolean = false) {
        fun color(attr: Int) = MaterialColors.getColor(chip, attr)
        val excluded = mark == Mark.EXCLUDE
        if (mark != Mark.NONE) {
            val text = color(if (excluded) MR.attr.colorOnErrorContainer else MR.attr.colorOnSecondaryContainer)
            val fill = color(if (excluded) MR.attr.colorErrorContainer else MR.attr.colorSecondaryContainer)
            chip.setFill(
                checkedColors(fill, ColorUtils.setAlphaComponent(fill, 0)),
                checkedColors(Color.TRANSPARENT, color(MR.attr.colorOutline)),
            )
            chip.setTextColor(checkedColors(text, color(MR.attr.colorOnSurfaceVariant)))
        }
        chip.paintFlags = if (excluded && !docked) chip.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        else chip.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        chip.isChecked = mark != Mark.NONE
        chip.contentDescription = when (mark) {
            Mark.NONE -> entry.name
            Mark.INCLUDE -> chip.context.getString(R.string.genre_tag_included, entry.name)
            Mark.EXCLUDE -> chip.context.getString(R.string.genre_tag_excluded, entry.name)
        }
    }

    private class SectionHolder(val binding: ItemGenreTagSectionBinding) : RecyclerView.ViewHolder(binding.root)

    private class SectionAdapter(
        private val groups: List<Group>,
        private val markOf: (Entry) -> Mark,
        private val countOf: (Group) -> Int,
        private val totalSelected: () -> Int,
        private val onTap: (Entry) -> Mark,
    ) : RecyclerView.Adapter<SectionHolder>() {
        private var query = ""
        private var matches = emptyList<Group>()
        private val open = HashSet<String>()

        fun show(query: String, matches: List<Group>) {
            this.query = query
            this.matches = matches
            notifyDataSetChanged()
        }

        /** Marks changed from elsewhere (the dock, reset): chips on screen animate, nothing is rebuilt. */
        fun refresh() = notifyItemRangeChanged(0, itemCount, MARKS)

        fun groupAt(position: Int) = if (query.isEmpty()) groups.getOrNull(position) else null

        private val shown get() = if (query.isEmpty()) groups else matches

        override fun getItemCount() = shown.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            SectionHolder(ItemGenreTagSectionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: SectionHolder, position: Int, payloads: MutableList<Any>) {
            if (payloads.isEmpty()) return super.onBindViewHolder(holder, position, payloads)
            val b = holder.binding
            for (i in 0 until b.genreTagChipGroup.childCount) {
                val chip = b.genreTagChipGroup.getChildAt(i) as ExpressiveChip
                (chip.tag as? Entry)?.let { paint(chip, it, markOf(it)) }
            }
            shown.getOrNull(position)?.let { count(b, it) }
        }

        override fun onBindViewHolder(holder: SectionHolder, position: Int) {
            val b = holder.binding
            val group = shown[position]
            b.genreTagSectionHeader.isVisible = group.title.isNotEmpty()
            b.genreTagChipGroup.removeAllViews()
            b.genreTagSectionTitle.text = group.title
            count(b, group)
            val visible = if (query.isNotEmpty() || group.title in open) group.entries else GenreTagGroups.preview(group) { markOf(it) != Mark.NONE }
            visible.forEach { add(b, it, group) }
            if (visible.size < group.entries.size) addMore(b, group, group.entries - visible.toSet())
        }

        private fun count(b: ItemGenreTagSectionBinding, group: Group) {
            val n = countOf(group)
            // Avoid duplicating the sheet header's total count directly below it on the top Genres section.
            val redundant = groups.size == 1 || (group === groups.firstOrNull() && n == totalSelected())
            b.genreTagSectionCount.isVisible = n > 0 && !redundant
            b.genreTagSectionCount.text = n.toString()
            b.genreTagSectionHeader.contentDescription =
                if (n > 0) b.root.context.getString(R.string.genre_tag_category_selected, group.title, n) else group.title
        }

        private fun add(b: ItemGenreTagSectionBinding, entry: Entry, group: Group): View {
            val chip = LayoutInflater.from(b.root.context)
                .inflate(R.layout.item_genre_tag_chip, b.genreTagChipGroup, false) as ExpressiveChip
            chip.tag = entry
            chip.text = label(chip, entry)
            paint(chip, entry, markOf(entry))
            chip.setOnClickListener {
                paint(chip, entry, onTap(entry))
                chip.text = label(chip, entry)
                count(b, group)
                if (group !== groups.firstOrNull()) notifyItemChanged(0, MARKS)
                chip.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
            }
            b.genreTagChipGroup.addView(chip)
            return chip
        }

        /** The part that matches the search, in the accent colour. */
        private fun label(chip: Chip, entry: Entry): CharSequence {
            val at = if (query.isEmpty()) -1 else entry.name.indexOf(query, ignoreCase = true)
            if (at < 0 || markOf(entry) != Mark.NONE) return entry.name
            return SpannableString(entry.name).apply {
                setSpan(
                    ForegroundColorSpan(MaterialColors.getColor(chip, androidx.appcompat.R.attr.colorPrimary)),
                    at, at + query.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }

        /** "+23": the rest of the category unfolds in place. */
        private fun addMore(b: ItemGenreTagSectionBinding, group: Group, rest: List<Entry>) {
            val more = LayoutInflater.from(b.root.context)
                .inflate(R.layout.item_genre_tag_chip, b.genreTagChipGroup, false) as ExpressiveChip
            more.text = b.root.context.getString(R.string.genre_tag_more, rest.size)
            more.contentDescription = b.root.context.getString(R.string.genre_tag_more_cd, rest.size, group.title)
            more.isCheckable = false
            more.chipStrokeWidth = 0f
            more.chipBackgroundColor =
                ColorStateList.valueOf(MaterialColors.getColor(more, MR.attr.colorSurfaceContainerHighest))
            more.setTextColor(MaterialColors.getColor(more, androidx.appcompat.R.attr.colorPrimary))
            ViewCompat.setAccessibilityDelegate(more, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.Button::class.java.name
                }
            })
            more.setOnClickListener {
                open += group.title
                b.genreTagChipSlot.smoothNext()
                b.genreTagChipGroup.removeView(more)
                rest.forEachIndexed { i, entry ->
                    add(b, entry, group).apply {
                        alpha = 0f
                        scaleX = 0.8f
                        scaleY = 0.8f
                        animate().alpha(1f).scaleX(1f).scaleY(1f)
                            .setStartDelay(minOf(i * 12L, 180L)).setDuration(180L).start()
                    }
                }
            }
            b.genreTagChipGroup.addView(more)
        }

        private companion object {
            val MARKS = Any()
        }
    }
}
