package ani.dantotsu.media

import android.annotation.SuppressLint
import android.os.Bundle
import android.os.Parcelable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType.Companion.toAnilistString
import ani.dantotsu.connections.anilist.CharacterSearchResults
import ani.dantotsu.connections.anilist.GenresViewModel
import ani.dantotsu.connections.anilist.MixedSearchResults
import ani.dantotsu.connections.anilist.StaffSearchResults
import ani.dantotsu.connections.anilist.StudioSearchResults
import ani.dantotsu.connections.anilist.UserSearchResults
import ani.dantotsu.databinding.ActivitySearchBinding
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.fadeInContent
import ani.dantotsu.profile.UsersAdapter
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import com.google.android.material.color.MaterialColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Full search screen, usable both inside standalone [SearchActivity] and embedded as a
 * top-level tab in [ani.dantotsu.MainActivity].
 */
class SearchFragment : Fragment(), SearchHost {
    private var _binding: ActivitySearchBinding? = null
    override val binding: ActivitySearchBinding get() = _binding!!

    override val hostActivity: AppCompatActivity get() = requireActivity() as AppCompatActivity
    override val hostLifecycleOwner: LifecycleOwner get() = viewLifecycleOwner
    override val embedded: Boolean get() = currentArgs.getBoolean(ARG_EMBEDDED, false)

    val model: AnilistSearch by viewModels()
    private val genresModel: GenresViewModel by viewModels()

    override var style: Int = 0
    override lateinit var searchType: SearchType
    private var screenWidth: Float = 0f

    private lateinit var mixedAdaptor: MixedSearchAdapter
    private lateinit var mediaAdaptor: MediaAdaptor
    private lateinit var characterAdaptor: CharacterAdapter
    private lateinit var studioAdaptor: StudioAdapter
    private lateinit var staffAdaptor: AuthorAdapter
    private lateinit var usersAdapter: UsersAdapter

    private lateinit var contentAdapter: RecyclerView.Adapter<*>
    private lateinit var progressAdapter: ProgressAdapter
    private lateinit var concatAdapter: ConcatAdapter
    private lateinit var headerAdaptor: HeaderInterface
    private var resultsHeaderAdapter: RecyclerView.Adapter<*>? = null

    override lateinit var mixedResult: MixedSearchResults
    override lateinit var aniMangaResult: AniMangaSearchResults
    override lateinit var characterResult: CharacterSearchResults
    override lateinit var studioResult: StudioSearchResults
    override lateinit var staffResult: StaffSearchResults
    override lateinit var userResult: UserSearchResults

    override lateinit var updateChips: (() -> Unit)

    private enum class UiState { IDLE, LOADING, RESULTS, EMPTY, ERROR }

    private var uiState: UiState = UiState.IDLE
    private var topBarScrolled: Boolean = false
    private var searchInFlight: Boolean = false
    private var loadingNextPage: Boolean = false

    private var currentArgs: Bundle = Bundle()
    private var allScroll: Parcelable? = null
    private var state: Parcelable? = null
    private var genresPendingLoad = false
    private var pendingFocus = false
    private var lastSearchCategoriesMask: Int? = null

    private fun searchCategoriesMask(): Int {
        var mask = 0
        if (PrefManager.getVal(PrefName.SearchIncludeAnime)) mask = mask or 1
        if (PrefManager.getVal<Boolean>(PrefName.SearchIncludeManga) && !PrefManager.getVal<Boolean>(PrefName.DisableAllManga)) {
            mask = mask or 2
        }
        if (PrefManager.getVal(PrefName.SearchIncludeCharacters)) mask = mask or 4
        if (PrefManager.getVal(PrefName.SearchIncludeStaff)) mask = mask or 8
        if (PrefManager.getVal(PrefName.SearchIncludeStudios)) mask = mask or 16
        if (PrefManager.getVal(PrefName.SearchIncludeUsers)) mask = mask or 32
        return mask
    }

    /** Standalone search that started on All goes back to All first; its results are still there. */
    private val backToAll = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = switchToType(
            SearchType.ALL,
            query = headerAdaptor.currentQuery(),
            autoSearch = headerAdaptor.currentQuery().isNotBlank(),
        )
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = ActivitySearchBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        currentArgs = Bundle(arguments ?: Bundle())
        savedInstanceState?.getString(STATE_TYPE)?.let { type ->
            if (type != currentArgs.getString("type")) currentArgs.putString("type", type)
        }
        screenWidth = resources.displayMetrics.run { widthPixels / density }

        val extraBottom = if (embedded) 104f.px else 80f.px
        val idleBottom = if (embedded) 104f.px else 32f.px
        binding.searchTopBar.updatePaddingRelative(top = statusBarHeight)
        binding.searchRecyclerView.updatePaddingRelative(bottom = navBarHeight + extraBottom)
        binding.searchIdleScroll.updatePaddingRelative(bottom = navBarHeight + idleBottom)

        ViewCompat.setOnApplyWindowInsetsListener(binding.searchRoot) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            if (bars.top > 0) binding.searchTopBar.updatePaddingRelative(top = bars.top)
            val nav = if (bars.bottom > 0) bars.bottom else navBarHeight
            binding.searchRecyclerView.updatePaddingRelative(bottom = nav + extraBottom)
            binding.searchIdleScroll.updatePaddingRelative(bottom = nav + idleBottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.searchRoot)

        if (embedded) {
            binding.searchBack.isVisible = false
            (binding.searchBar.parent as View).updatePaddingRelative(start = 16f.px, end = 16f.px)
            binding.searchBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = 0
            }
        }

        setUpRecycler()
        observeResults()
        bindType(initial = true)
        if (!embedded) {
            requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner, backToAll)
        }
    }

    /** Handles back press when embedded as a tab: narrows back to All, clears active search, or yields to MainActivity. */
    fun handleTabBack(): Boolean {
        if (_binding == null || !::headerAdaptor.isInitialized) return false
        if (searchType != SearchType.ALL) {
            switchToType(
                SearchType.ALL,
                query = headerAdaptor.currentQuery(),
                autoSearch = headerAdaptor.currentQuery().isNotBlank(),
            )
            return true
        }
        if (uiState != UiState.IDLE || headerAdaptor.currentQuery().isNotBlank()) {
            binding.searchBarText.setText("")
            headerAdaptor.hideKeyboard(this)
            showIdle()
            return true
        }
        return false
    }

    /** Focuses the search bar and brings up the soft keyboard (used by Search tab re-tap / double-tap). */
    fun focusSearchInput() {
        val b = _binding
        if (b == null || !isAdded) {
            pendingFocus = true
            return
        }
        pendingFocus = false
        b.searchBarText.post {
            val cur = _binding ?: return@post
            cur.searchBarText.requestFocus()
            cur.searchBarText.setSelection(cur.searchBarText.text?.length ?: 0)
            val imm = context?.getSystemService(AppCompatActivity.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.showSoftInput(cur.searchBarText, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** Builds everything that depends on the search type, from [currentArgs]. */
    private fun bindType(initial: Boolean) {
        val notSet = model.notSet
        searchType = SearchType.fromString(currentArgs.getString("type") ?: "ANIME")
        style = 0
        when (searchType) {
            SearchType.ALL -> {
                if (model.notSet) {
                    model.notSet = false
                    model.startMixedSearch(currentArgs.getString("query"))
                }
                mixedResult = model.mixedSearchResults
                mixedAdaptor = MixedSearchAdapter(requireActivity()) { targetType ->
                    val q = headerAdaptor.currentQuery()
                    switchToType(
                        nextType = targetType,
                        query = q.takeIf { it.isNotBlank() },
                        autoSearch = q.isNotBlank(),
                    )
                }
                lastSearchCategoriesMask = searchCategoriesMask()
                mixedAdaptor.submit(model.mixedSearchResults)
            }

            SearchType.ANIME, SearchType.MANGA -> {
                style = PrefManager.getVal(PrefName.SearchStyle)
                var listOnly: Boolean? = currentArgs.getBoolean("listOnly", false)
                if (!listOnly!!) listOnly = null

                if (model.notSet) {
                    model.notSet = false
                    model.aniMangaSearchResults = AniMangaSearchResults(
                        currentArgs.getString("type") ?: "ANIME",
                        isAdult = if (PrefManager.getVal<Boolean>(PrefName.AdultOnly)) currentArgs.getBoolean(
                            "hentai",
                            false
                        ) else false,
                        onList = listOnly,
                        search = currentArgs.getString("query"),
                        genres = currentArgs.getString("genre")?.let { mutableListOf(it) },
                        tags = currentArgs.getString("tag")?.let { mutableListOf(it) },
                        sort = currentArgs.getString("sortBy"),
                        status = currentArgs.getString("status"),
                        source = currentArgs.getString("source"),
                        countryOfOrigin = currentArgs.getString("country"),
                        season = currentArgs.getString("season"),
                        seasonYear = if (currentArgs.getString("type") == "ANIME") currentArgs.getString(
                            "seasonYear"
                        )
                            ?.toIntOrNull() else null,
                        startYear = if (currentArgs.getString("type") == "MANGA") currentArgs.getString(
                            "seasonYear"
                        )
                            ?.toIntOrNull() else null,
                        results = mutableListOf(),
                        hasNextPage = false
                    )
                }

                aniMangaResult = model.aniMangaSearchResults
                mediaAdaptor =
                    MediaAdaptor(
                        style,
                        model.aniMangaSearchResults.results,
                        requireActivity(),
                        matchParent = true
                    )
            }

            SearchType.CHARACTER -> {
                if (model.notSet) {
                    model.notSet = false
                    model.characterSearchResults = CharacterSearchResults(
                        search = currentArgs.getString("query"),
                        results = mutableListOf(),
                        hasNextPage = false
                    )
                }
                characterResult = model.characterSearchResults
                characterAdaptor = CharacterAdapter(model.characterSearchResults.results)
            }

            SearchType.STUDIO -> {
                if (model.notSet) {
                    model.notSet = false
                    model.studioSearchResults = StudioSearchResults(
                        search = currentArgs.getString("query"),
                        results = mutableListOf(),
                        hasNextPage = false
                    )
                }
                studioResult = model.studioSearchResults
                studioAdaptor = StudioAdapter(model.studioSearchResults.results)
            }

            SearchType.STAFF -> {
                if (model.notSet) {
                    model.notSet = false
                    model.staffSearchResults = StaffSearchResults(
                        search = currentArgs.getString("query"),
                        results = mutableListOf(),
                        hasNextPage = false
                    )
                }
                staffResult = model.staffSearchResults
                staffAdaptor = AuthorAdapter(model.staffSearchResults.results)
            }

            SearchType.USER -> {
                if (model.notSet) {
                    model.notSet = false
                    model.userSearchResults = UserSearchResults(
                        search = currentArgs.getString("query"),
                        results = mutableListOf(),
                        hasNextPage = false
                    )
                }
                userResult = model.userSearchResults
                usersAdapter = UsersAdapter(model.userSearchResults.results, grid = true)
            }
        }

        progressAdapter = ProgressAdapter(searched = model.searched)
        headerAdaptor = if (searchType == SearchType.ANIME || searchType == SearchType.MANGA) {
            SearchAdapter(this, searchType)
        } else {
            SupportingSearchAdapter(this, searchType)
        }
        headerAdaptor.bind()
        resultsHeaderAdapter = headerAdaptor.resultsHeaderAdapter()

        contentAdapter = when (searchType) {
            SearchType.ALL -> mixedAdaptor
            SearchType.ANIME, SearchType.MANGA -> mediaAdaptor
            SearchType.CHARACTER -> characterAdaptor
            SearchType.STUDIO -> studioAdaptor
            SearchType.STAFF -> staffAdaptor
            SearchType.USER -> usersAdapter
        }
        concatAdapter = resultsHeaderAdapter?.let {
            ConcatAdapter(it, contentAdapter, progressAdapter)
        } ?: ConcatAdapter(contentAdapter, progressAdapter)

        binding.searchRecyclerView.adapter = concatAdapter
        applyKeyline()
        syncSkeletonMode()

        runInitialSearchActions(notSet, initial)
    }

    /** Content starts at 16dp whatever the layout: grid covers carry 6dp of their own. */
    private fun applyKeyline() {
        val grid = style == 0 && (searchType == SearchType.ANIME || searchType == SearchType.MANGA)
        val side = when {
            searchType == SearchType.ALL -> 0
            grid -> 10f.px
            else -> 16f.px
        }
        val top = if (searchType == SearchType.USER) 2f.px else 4f.px
        binding.searchRecyclerView.updatePaddingRelative(start = side, top = top, end = side)
    }

    private fun setUpRecycler() {
        val gridSize = (screenWidth / 120f).toInt().coerceAtLeast(2)
        val gridLayoutManager = GridLayoutManager(requireContext(), gridSize)
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                val hasHeader = resultsHeaderAdapter != null
                return when {
                    searchType == SearchType.ALL -> gridSize
                    hasHeader && position == 0 -> gridSize
                    position == concatAdapter.itemCount - 1 -> gridSize
                    else -> when (style) {
                        0 -> 1
                        else -> gridSize
                    }
                }
            }
        }

        binding.searchRecyclerView.layoutManager = gridLayoutManager

        binding.searchIdleScroll.setOnScrollChangeListener(
            androidx.core.widget.NestedScrollView.OnScrollChangeListener { _, _, scrollY, _, _ ->
                if (uiState == UiState.IDLE) {
                    updateTopBarSurface(scrollY > 0)
                    if (scrollY > 16 && binding.searchBarText.hasFocus()) {
                        headerAdaptor.hideKeyboard(this)
                    }
                }
            }
        )

        binding.searchRecyclerView.addOnScrollListener(object :
            RecyclerView.OnScrollListener() {
            override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
                if (newState == RecyclerView.SCROLL_STATE_DRAGGING && binding.searchBarText.hasFocus()) {
                    headerAdaptor.hideKeyboard(this@SearchFragment)
                }
            }

            override fun onScrolled(v: RecyclerView, dx: Int, dy: Int) {
                if (uiState == UiState.RESULTS) {
                    updateTopBarSurface(v.canScrollVertically(-1))
                }
                if (!v.canScrollVertically(1)) {
                    if (model.hasNextPage(searchType) && model.resultsIsNotEmpty(searchType) && !loading) {
                        loading = true
                        loadingNextPage = true
                        progressAdapter.bar?.isVisible = true
                        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
                            try {
                                model.loadNextPage(searchType)
                            } finally {
                                loading = false
                            }
                        }
                    }
                }
                super.onScrolled(v, dx, dy)
            }
        })
    }

    /** One observer per result stream; only the current type's is acted on. */
    private fun observeResults() {
        model.getSearch<MixedSearchResults>(SearchType.ALL).observe(viewLifecycleOwner) {
            if (searchType != SearchType.ALL) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.mixedSearchResults.apply {
                search = it.search
                clear()
                anime.addAll(it.anime)
                manga.addAll(it.manga)
                characters.addAll(it.characters)
                staff.addAll(it.staff)
                studios.addAll(it.studios)
                users.addAll(it.users)
            }
            mixedAdaptor.submit(model.mixedSearchResults)
            val visibleCount = if (mixedAdaptor.itemCount > 0) model.mixedSearchResults.totalCount() else 0
            finishEmission(visibleCount, hasNextPage = false)
        }

        model.getSearch<AniMangaSearchResults>(SearchType.ANIME).observe(viewLifecycleOwner) {
            if (searchType != SearchType.ANIME && searchType != SearchType.MANGA) return@observe
            if (it != null && it.type != model.aniMangaSearchResults.type) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.aniMangaSearchResults.apply {
                onList = it.onList
                isAdult = it.isAdult
                perPage = it.perPage
                search = it.search
                sort = it.sort
                genres = it.genres
                excludedGenres = it.excludedGenres
                excludedTags = it.excludedTags
                tags = it.tags
                season = it.season
                startYear = it.startYear
                seasonYear = it.seasonYear
                status = it.status
                source = it.source
                format = it.format
                countryOfOrigin = it.countryOfOrigin
                page = it.page
                hasNextPage = it.hasNextPage
            }

            val newResults = it.results.distinctBy { item -> item.id }
            if (pendingReplace) {
                model.aniMangaSearchResults.results.clear()
                model.aniMangaSearchResults.results.addAll(newResults)
                mediaAdaptor.dispatchDiffUpdates()
                binding.searchRecyclerView.scrollToPosition(0)
            } else {
                val prev = model.aniMangaSearchResults.results.size
                val added = newResults
                    .filter { newItem -> model.aniMangaSearchResults.results.none { oldItem -> oldItem.id == newItem.id } }
                if (added.isNotEmpty()) {
                    model.aniMangaSearchResults.results.addAll(added)
                    mediaAdaptor.notifyItemRangeInserted(prev, added.size)
                }
            }
            finishEmission(model.aniMangaSearchResults.results.size, it.hasNextPage)
        }

        model.getSearch<CharacterSearchResults>(SearchType.CHARACTER).observe(viewLifecycleOwner) {
            if (searchType != SearchType.CHARACTER) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.characterSearchResults.apply {
                search = it.search
                page = it.page
                hasNextPage = it.hasNextPage
            }

            val newResults = it.results.distinctBy { item -> item.id }
            if (pendingReplace) {
                model.characterSearchResults.results.clear()
                model.characterSearchResults.results.addAll(newResults)
                @SuppressLint("NotifyDataSetChanged")
                characterAdaptor.notifyDataSetChanged()
                binding.searchRecyclerView.scrollToPosition(0)
            } else {
                val prev = model.characterSearchResults.results.size
                val added = newResults
                    .filter { newItem -> model.characterSearchResults.results.none { oldItem -> oldItem.id == newItem.id } }
                if (added.isNotEmpty()) {
                    model.characterSearchResults.results.addAll(added)
                    characterAdaptor.notifyItemRangeInserted(prev, added.size)
                }
            }
            finishEmission(model.characterSearchResults.results.size, it.hasNextPage)
        }

        model.getSearch<StudioSearchResults>(SearchType.STUDIO).observe(viewLifecycleOwner) {
            if (searchType != SearchType.STUDIO) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.studioSearchResults.apply {
                search = it.search
                page = it.page
                hasNextPage = it.hasNextPage
            }

            val newResults = it.results.distinctBy { item -> item.id }
            if (pendingReplace) {
                model.studioSearchResults.results.clear()
                model.studioSearchResults.results.addAll(newResults)
                @SuppressLint("NotifyDataSetChanged")
                studioAdaptor.notifyDataSetChanged()
                binding.searchRecyclerView.scrollToPosition(0)
            } else {
                val prev = model.studioSearchResults.results.size
                val added = newResults
                    .filter { newItem -> model.studioSearchResults.results.none { oldItem -> oldItem.id == newItem.id } }
                if (added.isNotEmpty()) {
                    model.studioSearchResults.results.addAll(added)
                    studioAdaptor.notifyItemRangeInserted(prev, added.size)
                }
            }
            finishEmission(model.studioSearchResults.results.size, it.hasNextPage)
        }

        model.getSearch<StaffSearchResults>(SearchType.STAFF).observe(viewLifecycleOwner) {
            if (searchType != SearchType.STAFF) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.staffSearchResults.apply {
                search = it.search
                page = it.page
                hasNextPage = it.hasNextPage
            }

            val newResults = it.results.distinctBy { item -> item.id }
            if (pendingReplace) {
                model.staffSearchResults.results.clear()
                model.staffSearchResults.results.addAll(newResults)
                @SuppressLint("NotifyDataSetChanged")
                staffAdaptor.notifyDataSetChanged()
                binding.searchRecyclerView.scrollToPosition(0)
            } else {
                val prev = model.staffSearchResults.results.size
                val added = newResults
                    .filter { newItem -> model.staffSearchResults.results.none { oldItem -> oldItem.id == newItem.id } }
                if (added.isNotEmpty()) {
                    model.staffSearchResults.results.addAll(added)
                    staffAdaptor.notifyItemRangeInserted(prev, added.size)
                }
            }
            finishEmission(model.staffSearchResults.results.size, it.hasNextPage)
        }

        model.getSearch<UserSearchResults>(SearchType.USER).observe(viewLifecycleOwner) {
            if (searchType != SearchType.USER) return@observe
            if (it == null) {
                handleNullEmission()
                return@observe
            }
            if (uiState == UiState.IDLE) return@observe
            model.userSearchResults.apply {
                search = it.search
                page = it.page
                hasNextPage = it.hasNextPage
            }

            val newResults = it.results.distinctBy { item -> item.id }
            if (pendingReplace) {
                model.userSearchResults.results.clear()
                model.userSearchResults.results.addAll(newResults)
                @SuppressLint("NotifyDataSetChanged")
                usersAdapter.notifyDataSetChanged()
                binding.searchRecyclerView.scrollToPosition(0)
            } else {
                val prev = model.userSearchResults.results.size
                val added = newResults
                    .filter { newItem -> model.userSearchResults.results.none { oldItem -> oldItem.id == newItem.id } }
                if (added.isNotEmpty()) {
                    model.userSearchResults.results.addAll(added)
                    usersAdapter.notifyItemRangeInserted(prev, added.size)
                }
            }
            finishEmission(model.userSearchResults.results.size, it.hasNextPage)
        }
    }

    private fun handleNullEmission() {
        when {
            searchInFlight -> {
                searchInFlight = false
                pendingReplace = false
                binding.searchRefreshIndicator.isVisible = false
                if (!model.resultsIsNotEmpty(searchType)) renderState(UiState.ERROR)
            }

            loadingNextPage -> {
                loadingNextPage = false
                progressAdapter.bar?.isVisible = false
            }
        }
    }

    private fun finishEmission(totalCount: Int, hasNextPage: Boolean) {
        searchInFlight = false
        pendingReplace = false
        loadingNextPage = false
        binding.searchRefreshIndicator.isVisible = false
        progressAdapter.bar?.isVisible = hasNextPage
        renderState(if (totalCount == 0) UiState.EMPTY else UiState.RESULTS)
    }

    private fun updateTopBarSurface(scrolled: Boolean) {
        if (scrolled == topBarScrolled) return
        topBarScrolled = scrolled
        val attr = if (scrolled) {
            com.google.android.material.R.attr.colorSurfaceContainer
        } else {
            com.google.android.material.R.attr.colorSurface
        }
        binding.searchTopBar.setBackgroundColor(MaterialColors.getColor(binding.searchTopBar, attr))
        binding.searchTopDivider.animate().alpha(if (scrolled) 1f else 0f).setDuration(150).start()
    }

    private fun syncSkeletonMode() {
        val isMediaList = searchType == SearchType.ALL ||
            (style == 1 && (searchType == SearchType.ANIME || searchType == SearchType.MANGA))
        binding.searchLoading.setMode(if (isMediaList) "media_list" else "grid")
    }

    private fun renderState(state: UiState) {
        val changed = state != uiState
        uiState = state
        binding.searchIdleScroll.isVisible = state == UiState.IDLE
        binding.searchLoading.isVisible = state == UiState.LOADING
        binding.searchRecyclerView.isVisible = state == UiState.RESULTS
        binding.searchEmptyState.isVisible = state == UiState.EMPTY || state == UiState.ERROR
        if (changed) {
            val panel = when (state) {
                UiState.IDLE -> binding.searchIdleScroll
                UiState.LOADING -> binding.searchLoading
                UiState.RESULTS -> binding.searchRecyclerView
                UiState.EMPTY, UiState.ERROR -> binding.searchEmptyState
            }
            panel.fadeInContent()
        }

        when (state) {
            UiState.IDLE -> {
                headerAdaptor.updateIdleSections()
                updateTopBarSurface(binding.searchIdleScroll.scrollY > 0)
            }

            UiState.RESULTS -> {
                updateTopBarSurface(binding.searchRecyclerView.canScrollVertically(-1))
            }

            UiState.LOADING -> {
                syncSkeletonMode()
                updateTopBarSurface(false)
            }

            UiState.EMPTY -> {
                updateTopBarSurface(false)
                binding.searchEmptyTitle.setText(R.string.search_empty_title)
                if (headerAdaptor.hasActiveFilters()) {
                    binding.searchEmptyMessage.setText(R.string.search_empty_filtered)
                    binding.searchEmptyAction.isVisible = true
                    binding.searchEmptyAction.setText(R.string.reset_filters)
                    binding.searchEmptyAction.setOnClickListener { headerAdaptor.resetFilters() }
                } else {
                    binding.searchEmptyMessage.setText(R.string.search_empty_query)
                    binding.searchEmptyAction.isVisible = false
                }
            }

            UiState.ERROR -> {
                updateTopBarSurface(false)
                binding.searchEmptyTitle.setText(R.string.search_empty_title)
                binding.searchEmptyMessage.setText(R.string.search_failed)
                binding.searchEmptyAction.isVisible = true
                binding.searchEmptyAction.setText(R.string.picker_retry)
                binding.searchEmptyAction.setOnClickListener { search(debounceMs = 0L) }
            }
        }
    }

    /**
     * Genre tiles for the idle screen. Returns what's already loaded; [onEach] gets the rest as they arrive.
     * When embedded in MainActivity, defers the background load until this tab is actually resumed.
     */
    override fun loadGenres(onEach: (Pair<String, String>) -> Unit): Map<String, String>? {
        onGenre = onEach
        genresModel.genres?.let { return it }
        if (embedded && !isResumed) {
            genresPendingLoad = true
            return null
        }
        startGenreLoad()
        return null
    }

    private fun startGenreLoad() {
        genresPendingLoad = false
        if (genresModel.genres != null) {
            genresModel.genres?.forEach { (k, v) -> onGenre?.invoke(k to v) }
            return
        }
        viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            val names = Anilist.genres ?: PrefManager.getVal<Set<String>>(PrefName.GenresList).sorted().let { ArrayList(it) }
            genresModel.loadGenres(names) { pair ->
                activity?.runOnUiThread {
                    if (_binding != null) onGenre?.invoke(pair)
                }
            }
        }
    }

    private var onGenre: ((Pair<String, String>) -> Unit)? = null

    override fun showIdle() {
        emptyMediaAdapter()
        renderState(UiState.IDLE)
    }

    fun emptyMediaAdapter() {
        searchJob?.cancel()
        model.cancelPendingSearch(searchType)
        searchGeneration++
        loading = false
        searchInFlight = false
        pendingReplace = false
        loadingNextPage = false
        binding.searchRefreshIndicator.isVisible = false
        clearCurrentResults()
        progressAdapter.bar?.visibility = View.GONE
    }

    private fun clearCurrentResults() {
        when (searchType) {
            SearchType.ALL -> {
                model.mixedSearchResults.clear()
                mixedAdaptor.submit(null)
            }

            SearchType.ANIME, SearchType.MANGA -> {
                val count = model.aniMangaSearchResults.results.size
                model.aniMangaSearchResults.results.clear()
                model.aniMangaSearchResults.page = 1
                model.aniMangaSearchResults.hasNextPage = false
                if (count > 0) mediaAdaptor.notifyItemRangeRemoved(0, count)
            }

            SearchType.CHARACTER -> {
                val count = model.characterSearchResults.results.size
                model.characterSearchResults.results.clear()
                model.characterSearchResults.page = 1
                model.characterSearchResults.hasNextPage = false
                if (count > 0) characterAdaptor.notifyItemRangeRemoved(0, count)
            }

            SearchType.STUDIO -> {
                val count = model.studioSearchResults.results.size
                model.studioSearchResults.results.clear()
                model.studioSearchResults.page = 1
                model.studioSearchResults.hasNextPage = false
                if (count > 0) studioAdaptor.notifyItemRangeRemoved(0, count)
            }

            SearchType.STAFF -> {
                val count = model.staffSearchResults.results.size
                model.staffSearchResults.results.clear()
                model.staffSearchResults.page = 1
                model.staffSearchResults.hasNextPage = false
                if (count > 0) staffAdaptor.notifyItemRangeRemoved(0, count)
            }

            SearchType.USER -> {
                val count = model.userSearchResults.results.size
                model.userSearchResults.results.clear()
                model.userSearchResults.page = 1
                model.userSearchResults.hasNextPage = false
                if (count > 0) usersAdapter.notifyItemRangeRemoved(0, count)
            }
        }
    }

    private var searchJob: Job? = null
    private var searchGeneration: Int = 0
    private var pendingReplace: Boolean = false
    @Volatile
    private var loading = false

    override fun search(debounceMs: Long) {
        searchJob?.cancel()
        model.cancelPendingSearch(searchType)
        val generation = ++searchGeneration
        val keepVisible = model.resultsIsNotEmpty(searchType)
        progressAdapter.bar?.visibility = View.GONE
        loadingNextPage = false
        searchInFlight = true
        model.searched = true

        if (keepVisible) {
            pendingReplace = true
            binding.searchRefreshIndicator.isVisible = true
            renderState(UiState.RESULTS)
        } else {
            pendingReplace = false
            binding.searchRefreshIndicator.isVisible = false
            binding.searchRecyclerView.scrollToPosition(0)
            renderState(UiState.LOADING)
        }

        load(debounceMs, generation)
    }

    /** The results All found are on screen at once; the full search adds the rest behind them. */
    private fun searchSeeded() {
        searchJob?.cancel()
        model.cancelPendingSearch(searchType)
        val generation = ++searchGeneration
        pendingReplace = false
        when (searchType) {
            SearchType.ANIME, SearchType.MANGA -> mediaAdaptor.dispatchDiffUpdates()
            else -> contentAdapter.notifyDataSetChanged()
        }
        binding.searchRecyclerView.scrollToPosition(0)
        loadingNextPage = false
        searchInFlight = true
        model.searched = true
        binding.searchRefreshIndicator.isVisible = true
        renderState(UiState.RESULTS)
        binding.searchRecyclerView.fadeInContent()
        load(debounceMs = 0L, generation = generation)
    }

    private fun load(debounceMs: Long, generation: Int) {
        searchJob = viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            if (debounceMs > 0L) delay(debounceMs)
            if (generation != searchGeneration) return@launch
            try {
                loading = true
                model.loadSearch(searchType)
            } finally {
                loading = false
            }
        }
    }

    @SuppressLint("NotifyDataSetChanged")
    override fun recycler() {
        if (searchType == SearchType.ANIME || searchType == SearchType.MANGA) {
            applyKeyline()
            mediaAdaptor.type = style
            mediaAdaptor.notifyDataSetChanged()
            binding.searchRecyclerView.fadeInContent()
            binding.searchRecyclerView.requestLayout()
            syncSkeletonMode()
        }
    }

    private fun runInitialSearchActions(notSet: Boolean, initial: Boolean) {
        val act = activity ?: return
        if (act.isFinishing || act.isDestroyed) return

        if (!notSet) {
            when {
                model.resultsIsNotEmpty(searchType) -> {
                    progressAdapter.bar?.isVisible = model.hasNextPage(searchType)
                    renderState(UiState.RESULTS)
                }

                headerAdaptor.currentQuery().isNotBlank() || headerAdaptor.hasActiveFilters() -> {
                    if (!model.searched) {
                        model.searched = true
                        headerAdaptor.search?.invoke(0L)
                    } else {
                        renderState(UiState.EMPTY)
                    }
                }

                else -> renderState(UiState.IDLE)
            }
            return
        }

        if (searchType == SearchType.ALL && model.resultsIsNotEmpty(SearchType.ALL)) {
            model.searched = true
            renderState(UiState.RESULTS)
            binding.searchRecyclerView.fadeInContent()
            allScroll?.let { binding.searchRecyclerView.layoutManager?.onRestoreInstanceState(it) }
            return
        }

        if (currentArgs.getBoolean("search", false)) {
            act.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_UNCHANGED)
            if (!initial && !headerAdaptor.hasActiveFilters() &&
                model.seedFromMixed(searchType, headerAdaptor.currentQuery())
            ) {
                searchSeeded()
            } else {
                search(debounceMs = 0L)
            }
        } else {
            renderState(UiState.IDLE)
            if (initial && !embedded) {
                binding.searchBarText.post { headerAdaptor.requestFocus?.run() }
            }
        }
    }

    /** Switches to another search type (e.g. from the Type chip, mixed "See all", or a genre tile in All). */
    override fun switchToType(
        nextType: SearchType,
        query: String?,
        genre: String?,
        sortBy: String?,
        autoSearch: Boolean,
    ) {
        if (nextType == searchType) return
        headerAdaptor.addHistory()
        if (searchType == SearchType.ALL) {
            backToAll.isEnabled = !embedded
            allScroll = binding.searchRecyclerView.layoutManager?.onSaveInstanceState()
            searchJob?.cancel()
            loading = false
            searchInFlight = false
            loadingNextPage = false
        } else {
            emptyMediaAdapter()
        }
        if (nextType == SearchType.ALL) backToAll.isEnabled = false
        headerAdaptor.unbind()
        currentArgs = Bundle().apply {
            putBoolean(ARG_EMBEDDED, embedded)
            putString("type", nextType.toAnilistString())
            if (!query.isNullOrBlank()) putString("query", query)
            if (!genre.isNullOrBlank()) {
                putString("genre", genre)
                if (genre.equals("hentai", ignoreCase = true)) putBoolean("hentai", true)
            }
            if (!sortBy.isNullOrBlank()) putString("sortBy", sortBy)
            if (autoSearch) putBoolean("search", true)
        }
        model.notSet = true
        model.searched = false
        TransitionManager.beginDelayedTransition(
            binding.searchBarText.parent as ViewGroup, AutoTransition().setDuration(100L),
        )
        bindType(initial = false)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::searchType.isInitialized) {
            outState.putString(STATE_TYPE, searchType.toAnilistString())
        }
    }

    override fun onPause() {
        if (this::headerAdaptor.isInitialized) {
            headerAdaptor.addHistory()
            if (embedded && _binding?.searchBarText?.hasFocus() == true) {
                headerAdaptor.hideKeyboard(this)
            }
        }
        super.onPause()
        state = _binding?.searchRecyclerView?.layoutManager?.onSaveInstanceState()
    }

    override fun onResume() {
        super.onResume()
        _binding?.searchRecyclerView?.layoutManager?.onRestoreInstanceState(state)
        if (searchType == SearchType.ALL && this::mixedAdaptor.isInitialized) {
            val currentMask = searchCategoriesMask()
            if (lastSearchCategoriesMask != null && lastSearchCategoriesMask != currentMask) {
                lastSearchCategoriesMask = currentMask
                mixedAdaptor.submit(model.mixedSearchResults)
                if (uiState != UiState.IDLE && this::headerAdaptor.isInitialized && headerAdaptor.currentQuery().isNotBlank()) {
                    search(0L)
                } else if (uiState == UiState.RESULTS && mixedAdaptor.itemCount == 0) {
                    renderState(UiState.EMPTY)
                }
            }
        }
        if (genresPendingLoad) startGenreLoad()
        if (pendingFocus) focusSearchInput()
    }

    override fun onDestroyView() {
        searchJob?.cancel()
        if (this::headerAdaptor.isInitialized) headerAdaptor.unbind()
        onGenre = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val ARG_EMBEDDED = "embedded"
        private const val STATE_TYPE = "type"

        fun newInstance(extras: Bundle? = null, embedded: Boolean = false): SearchFragment =
            SearchFragment().apply {
                arguments = Bundle(extras ?: Bundle()).apply {
                    putBoolean(ARG_EMBEDDED, embedded)
                    if (!containsKey("type")) {
                        putString("type", if (embedded) "ALL" else "ANIME")
                    }
                }
            }
    }
}
