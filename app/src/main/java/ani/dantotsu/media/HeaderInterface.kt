package ani.dantotsu.media

import android.content.res.ColorStateList
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.others.NeighbourSwipe
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.databinding.ActivitySearchBinding
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.color.MaterialColors

/**
 * Shared controller for the pinned search top bar, filter chip strip, and idle view (recents + idle prompt).
 */
abstract class HeaderInterface(protected val binding: ActivitySearchBinding) {
    var search: ((Long) -> Unit)? = null
    var requestFocus: Runnable? = null
    protected var textWatcher: TextWatcher? = null
    private var historySwipe: ItemTouchHelper? = null
    private var clearWatcher: TextWatcher? = null
    private var incognitoLiveData: LiveData<Boolean>? = null
    private var incognitoObserver: Observer<Boolean>? = null
    private var adultLiveData: LiveData<Boolean>? = null
    private var adultObserver: Observer<Boolean>? = null
    private val allKnownGenres = linkedMapOf<String, String>()
    private var lastAdultOnly: Boolean? = null
    protected var programmaticTextChange: Boolean = false
    protected lateinit var searchHistoryAdapter: SearchHistoryAdapter
    protected var showsGenres: Boolean = false

    abstract fun bind()

    /** Lets go of the shared search field before another type's header takes it over. */
    fun unbind() {
        binding.searchBarText.removeTextChangedListener(textWatcher)
        binding.searchBarText.removeTextChangedListener(clearWatcher)
        incognitoObserver?.let { observer -> incognitoLiveData?.removeObserver(observer) }
        incognitoObserver = null
        incognitoLiveData = null
        adultObserver?.let { observer -> adultLiveData?.removeObserver(observer) }
        adultObserver = null
        adultLiveData = null
        historySwipe?.attachToRecyclerView(null)
    }

    /** Optional scrollable header placed above the results grid/list (grid/list switcher for media). */
    open fun resultsHeaderAdapter(): RecyclerView.Adapter<*>? = null

    open fun hasActiveFilters(): Boolean = false

    open fun resetFilters() {}

    /** What every search type shares: back, the pill's hint and clear button, incognito state, and recents. */
    protected fun bindChrome(host: SearchHost, type: SearchType, onPick: (String) -> Unit) {
        val activity = host.hostActivity
        binding.searchBack.setOnClickListener { activity.onBackPressedDispatcher.onBackPressed() }

        val hintText = if (type == SearchType.ALL) {
            activity.getString(R.string.search_hint_all)
        } else {
            val typeName = activity.getString(
                when (type) {
                    SearchType.ALL -> R.string.all
                    SearchType.ANIME -> R.string.anime
                    SearchType.MANGA -> R.string.manga
                    SearchType.CHARACTER -> R.string.characters
                    SearchType.STAFF -> R.string.staff
                    SearchType.STUDIO -> R.string.studios
                    SearchType.USER -> R.string.users
                }
            ).lowercase()
            activity.getString(R.string.search_hint, typeName)
        }
        binding.searchBarText.hint = hintText
        binding.searchIdlePromptTitle.text = hintText

        incognitoObserver?.let { observer -> incognitoLiveData?.removeObserver(observer) }
        val updateLeadIcon: (Boolean) -> Unit = { isIncognito ->
            if (isIncognito) {
                binding.searchLeadIcon.setImageResource(R.drawable.ic_incognito_24)
                ImageViewCompat.setImageTintList(
                    binding.searchLeadIcon,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.searchLeadIcon, androidx.appcompat.R.attr.colorPrimary)
                    )
                )
                binding.searchLeadIcon.contentDescription = activity.getString(R.string.incognito_mode)
                binding.searchLeadIcon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
            } else {
                binding.searchLeadIcon.setImageResource(R.drawable.ic_round_search_24)
                ImageViewCompat.setImageTintList(
                    binding.searchLeadIcon,
                    ColorStateList.valueOf(
                        MaterialColors.getColor(binding.searchLeadIcon, com.google.android.material.R.attr.colorOnSurface)
                    )
                )
                binding.searchLeadIcon.contentDescription = null
                binding.searchLeadIcon.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
        }
        updateLeadIcon(PrefManager.getVal(PrefName.Incognito))
        val live = PrefManager.getLiveVal(PrefName.Incognito, false)
        val observer = Observer<Boolean> { updateLeadIcon(it == true) }
        live.observe(host.hostLifecycleOwner, observer)
        incognitoLiveData = live
        incognitoObserver = observer

        binding.searchClear.isVisible = !binding.searchBarText.text.isNullOrEmpty()
        clearWatcher = binding.searchBarText.doAfterTextChanged { binding.searchClear.isVisible = !it.isNullOrEmpty() }
        binding.searchClear.setOnClickListener {
            binding.searchBarText.setText("")
            binding.searchBarText.requestFocus()
        }

        searchHistoryAdapter = SearchHistoryAdapter(type, host.hostLifecycleOwner, onPick)
        searchHistoryAdapter.onListChanged = { updateIdleSections() }
        binding.searchHistoryList.layoutManager = LinearLayoutManager(binding.root.context)
        binding.searchHistoryList.adapter = searchHistoryAdapter
        historySwipe = ItemTouchHelper(NeighbourSwipe(searchHistoryAdapter::removeAt))
            .also { it.attachToRecyclerView(binding.searchHistoryList) }
        binding.searchHistoryList.itemAnimator = null
        binding.clearHistory.setOnClickListener { searchHistoryAdapter.clearHistory() }
    }

    /**
     * The idle screen's artwork tiles: one per genre, banner from a trending show in it.
     * Switching the search type keeps them, so their pictures stay.
     */
    protected fun bindGenres(host: SearchHost, onPick: (String) -> Unit) {
        val activity = host.hostActivity
        val kept = binding.searchGenreList.adapter as? GenreAdapter
        val adapter = kept ?: GenreAdapter("ANIME", big = true)
        adapter.onPick = onPick

        fun applyAdultFilter(adultOnly: Boolean) {
            lastAdultOnly = adultOnly
            val filtered = allKnownGenres.filterKeys { adultOnly || !it.equals("hentai", true) }
            adapter.genres = filtered.toMutableMap()
            adapter.pos = ArrayList(filtered.keys)
            @Suppress("NotifyDataSetChanged")
            adapter.notifyDataSetChanged()
            updateIdleSections()
        }

        val currentAdult = PrefManager.getVal<Boolean>(PrefName.AdultOnly)
        val known = host.loadGenres { pair ->
            allKnownGenres[pair.first] = pair.second
            val allow = PrefManager.getVal<Boolean>(PrefName.AdultOnly) || !pair.first.equals("hentai", true)
            if (allow && !adapter.genres.containsKey(pair.first)) {
                adapter.addGenre(pair)
                updateIdleSections()
            }
        }
        known?.let { allKnownGenres.putAll(it) }

        adultObserver?.let { obs -> adultLiveData?.removeObserver(obs) }
        val liveAdult = PrefManager.getLiveVal(PrefName.AdultOnly, false)
        val obsAdult = Observer<Boolean> { enabled ->
            val adultNow = enabled == true
            if (lastAdultOnly != adultNow) {
                applyAdultFilter(adultNow)
            }
        }
        liveAdult.observe(host.hostLifecycleOwner, obsAdult)
        adultLiveData = liveAdult
        adultObserver = obsAdult

        if (kept != null) {
            if (lastAdultOnly != currentAdult) {
                applyAdultFilter(currentAdult)
            }
            return
        }
        lastAdultOnly = currentAdult
        allKnownGenres.filterKeys { currentAdult || !it.equals("hentai", true) }.let {
            adapter.genres = it.toMutableMap()
            adapter.pos = ArrayList(it.keys)
        }
        val width = activity.resources.displayMetrics.run { widthPixels / density }
        binding.searchGenreList.layoutManager = GridLayoutManager(activity, (width / 180f).toInt().coerceAtLeast(2))
        binding.searchGenreList.adapter = adapter
    }

    /** The chip row: type, then (anime/manga) sort and filters. Rebuilt whenever a filter changes. */
    protected fun bindChips(
        host: SearchHost,
        type: SearchType,
        filters: AniMangaSearchResults?,
        onChanged: () -> Unit,
    ): SearchFilterChips =
        SearchFilterChips(
            host,
            binding.searchChips,
            type,
            { binding.searchBarText.text?.toString().orEmpty() },
            filters,
            onChanged,
        ).also { it.build() }

    protected fun setQueryText(text: String?) {
        programmaticTextChange = true
        binding.searchBarText.setText(text.orEmpty())
        if (!text.isNullOrEmpty()) {
            binding.searchBarText.setSelection(text.length)
        }
        binding.searchClear.isVisible = !text.isNullOrEmpty()
        programmaticTextChange = false
    }

    fun currentQuery(): String = binding.searchBarText.text?.toString().orEmpty()

    fun updateIdleSections() {
        val hasHistory = ::searchHistoryAdapter.isInitialized && searchHistoryAdapter.itemCount > 0
        binding.searchHistoryHeader.isVisible = hasHistory
        binding.searchHistoryList.isVisible = hasHistory
        val hasGenres = showsGenres && (binding.searchGenreList.adapter?.itemCount ?: 0) > 0
        binding.searchGenreHeader.isVisible = hasGenres
        binding.searchGenreList.isVisible = hasGenres
        binding.searchIdlePrompt.isVisible = !hasHistory && !hasGenres
    }

    fun addHistory() {
        if (::searchHistoryAdapter.isInitialized) {
            val query = binding.searchBarText.text?.toString().orEmpty()
            if (query.isNotBlank()) searchHistoryAdapter.add(query)
        }
    }

    fun hideKeyboard(host: SearchHost) {
        binding.searchBarText.clearFocus()
        val imm = host.hostActivity.getSystemService(AppCompatActivity.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.searchBarText.windowToken, 0)
    }
}
