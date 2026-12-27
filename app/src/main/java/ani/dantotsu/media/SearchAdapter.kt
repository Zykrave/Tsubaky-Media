package ani.dantotsu.media

import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.net.toUri
import androidx.core.view.isVisible
import androidx.core.view.updatePaddingRelative
import ani.dantotsu.px
import ani.dantotsu.others.bindLayoutToggle
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.databinding.ItemSearchHeaderBinding
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.imagesearch.ImageSearchActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Controller for anime and manga search: pinned bar, filter chips, reset button, recents + genre tiles, and results header. */
class SearchAdapter(private val host: SearchHost, private val type: SearchType) :
    HeaderInterface(host.binding) {

    private var chips: SearchFilterChips? = null
    private val resultsHeader = ResultsHeaderAdapter(host)

    override fun resultsHeaderAdapter(): RecyclerView.Adapter<*> = resultsHeader

    override fun hasActiveFilters(): Boolean =
        SearchStatePolicy.hasActiveFilters(host.aniMangaResult)

    override fun resetFilters() {
        SearchStatePolicy.clearFilters(host.aniMangaResult)
        applyFiltersChanged()
    }

    private fun refreshChips() {
        chips?.build()
    }

    private fun searchTitle(debounceMs: Long) {
        val raw = binding.searchBarText.text?.toString().orEmpty()
        val normalized = raw.trim().lowercase()
        val isEasterEgg = normalized.contains("hentai") || normalized.contains("overflow")
        if (isEasterEgg && !PrefManager.getVal<Boolean>(PrefName.AdultOnly, false)) {
            val intent = Intent(Intent.ACTION_VIEW, VERGIL_STATUS_URL.toUri())
            runCatching { host.hostActivity.startActivity(intent) }
                .onFailure { openLinkInBrowser(VERGIL_STATUS_URL) }
            return
        }
        host.aniMangaResult.search = raw.takeIf { it.isNotEmpty() }
        if (raw.equals("ciapciap", true)) {
            openLinkInBrowser("https://www.tiktok.com/@hejsiematuedi")
        }
        host.search(debounceMs)
    }

    private fun applyFiltersChanged() {
        refreshChips()
        if (binding.searchBarText.text.toString().isBlank() && !hasActiveFilters()) {
            host.aniMangaResult.search = null
            host.showIdle()
        } else {
            searchTitle(debounceMs = 0L)
        }
    }

    override fun bind() {
        if (host.searchType != SearchType.MANGA && host.searchType != SearchType.ANIME) {
            throw IllegalArgumentException("Invalid search type (wrong adapter)")
        }
        showsGenres = true

        bindChrome(host, type) { picked ->
            setQueryText(picked)
            hideKeyboard(host)
            addHistory()
            searchTitle(debounceMs = 0L)
        }

        binding.searchBarText.removeTextChangedListener(textWatcher)
        setQueryText(host.aniMangaResult.search)

        chips = bindChips(host, type, host.aniMangaResult) { applyFiltersChanged() }
        host.updateChips = { refreshChips() }

        binding.searchByImage.isVisible = host.aniMangaResult.type == "ANIME"
        binding.searchByImage.setOnClickListener {
            val activity = host.hostActivity
            activity.startActivity(Intent(activity, ImageSearchActivity::class.java))
        }

        textWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable) {}

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                if (programmaticTextChange) return
                val trimmed = s.toString().trim()
                if (trimmed.isEmpty() && !hasActiveFilters()) {
                    host.aniMangaResult.search = null
                    host.showIdle()
                } else if (trimmed.length >= 2 || (trimmed.isEmpty() && hasActiveFilters())) {
                    searchTitle(debounceMs = 400L)
                }
            }
        }
        binding.searchBarText.addTextChangedListener(textWatcher)

        binding.searchBarText.setOnEditorActionListener { _, actionId, _ ->
            when (actionId) {
                EditorInfo.IME_ACTION_SEARCH -> {
                    addHistory()
                    if (binding.searchBarText.text.toString().isNotBlank() || hasActiveFilters()) {
                        searchTitle(debounceMs = 0L)
                    }
                    hideKeyboard(host)
                    true
                }

                else -> false
            }
        }

        bindGenres(host) { genre ->
            host.aniMangaResult.genres = mutableListOf(genre)
            host.aniMangaResult.isAdult =
                genre.equals("hentai", ignoreCase = true) && PrefManager.getVal<Boolean>(PrefName.AdultOnly)
            host.aniMangaResult.sort = Anilist.sortBy[2]
            refreshChips()
            hideKeyboard(host)
            searchTitle(debounceMs = 0L)
        }
        updateIdleSections()

        search = { debounceMs -> searchTitle(debounceMs) }
        requestFocus = Runnable { binding.searchBarText.requestFocus() }
    }

    /** Scrollable row above anime/manga results: end-aligned M3 segmented grid/list switcher. */
    private class ResultsHeaderAdapter(private val host: SearchHost) :
        RecyclerView.Adapter<ResultsHeaderAdapter.ViewHolder>() {

        override fun getItemCount(): Int = 1

        override fun getItemViewType(position: Int): Int = VIEW_TYPE

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
            val binding = ItemSearchHeaderBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false,
            )
            return ViewHolder(binding)
        }

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val toggle = holder.binding.searchViewToggle.root
            fun keyline() {
                val grid = host.style == 0
                val side = if (grid) 6f.px else 0
                // list cards have 4dp top margin vs 6dp cover inset on grid; pad 2dp so both sit 10dp under the toggle
                val bottom = if (grid) 0 else 2f.px
                holder.binding.root.updatePaddingRelative(start = side, end = side, bottom = bottom)
            }
            keyline()
            toggle.bindLayoutToggle(grid = host.style == 0) { grid ->
                host.style = if (grid) 0 else 1
                PrefManager.setVal(PrefName.SearchStyle, host.style)
                keyline()
                host.recycler()
            }
        }

        class ViewHolder(val binding: ItemSearchHeaderBinding) :
            RecyclerView.ViewHolder(binding.root)

        companion object {
            private const val VIEW_TYPE = 6969
        }
    }

    companion object {
        private const val VERGIL_STATUS_URL = "https://www.youtube.com/watch?v=GgJrEOo0QoA"
    }
}
