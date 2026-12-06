package ani.dantotsu.home

import android.animation.ObjectAnimator
import android.content.Intent
import android.graphics.drawable.Animatable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.blurImage
import ani.dantotsu.bottomBarOrNull
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.connections.anilist.AnilistHomeViewModel
import ani.dantotsu.connections.anilist.getUserId
import ani.dantotsu.currContext
import ani.dantotsu.databinding.FragmentHomeBinding
import ani.dantotsu.home.status.UserStatusAdapter
import ani.dantotsu.home.status.storiesVisibility
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.user.ListActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.setSlideIn
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveBool
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.tryWithSuspend
import ani.dantotsu.util.Logger
import ani.dantotsu.util.customAlertDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min


class HomeFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    override fun scrollToTop() {
        val scroll = _binding?.homeScroll ?: return
        if (scroll.scrollY > 0) scroll.smoothScrollTo(0, 0)
    }
    private val oneTapPlay = OneTapPlayCoordinator { loadingId ->
        (_binding?.homeWatchingRecyclerView?.adapter as? MediaAdaptor)?.setLoadingPlayMediaId(loadingId)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onStop() {
        oneTapPlay.cancel()
        super.onStop()
    }

    override fun onDestroyView() {
        oneTapPlay.cancel()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            _binding?.homeScroll?.setOnScrollChangeListener(null as View.OnScrollChangeListener?)
        }
        super.onDestroyView()
        _binding = null
    }

    val model: AnilistHomeViewModel by activityViewModels()

    // the user's banner sits under the status bar until the page scrolls past it
    private var hasBanner = false

    private fun updateStatusBar() {
        val b = _binding ?: return
        val artwork = hasBanner && b.homeScroll.scrollY < b.homeUserBg.height / 2
        (activity as? MainActivity)?.setArtworkUnderStatusBar(1, artwork)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val scope = viewLifecycleOwner.lifecycleScope
        // a view rebuilt over already-loaded data (tab return, rotation, recreate) must not replay
        // the entrance animations
        val playIntro = !model.loaded
        Logger.log("HomeFragment")
        fun load() {
            Logger.log("Loading HomeFragment")
            if (activity != null && _binding != null) scope.launch(Dispatchers.Main) {
                if (!isAdded || _binding == null) return@launch
                val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                val displayName = if (rescueMode && MAL.token != null) {
                    MAL.username ?: Anilist.username
                } else {
                    Anilist.username
                }
                binding.homeUserName.text = displayName
                binding.homeUserProfileArrow.isVisible = !displayName.isNullOrBlank() && !rescueMode && Anilist.userid != null
                val canOpenNotifications = !rescueMode && Anilist.token != null
                binding.homeUserAvatar.setImageResource(
                    when {
                        !canOpenNotifications -> R.drawable.ic_round_settings_24
                        Anilist.unreadNotificationCount > 0 -> R.drawable.ic_round_notifications_active_24
                        else -> R.drawable.ic_round_notifications_none_24
                    }
                )
                binding.homeUserAvatarContainer.contentDescription = getString(
                    if (canOpenNotifications) R.string.notifications else R.string.settings
                )
                bottomBarOrNull?.refreshAccount()

                if (!rescueMode) {
                    binding.homeUserEpisodesWatched.text = Anilist.episodesWatched?.toString() ?: "—"
                    binding.homeUserChaptersRead.text = Anilist.chapterRead?.toString() ?: "—"
                    binding.homeNotificationCount.isVisible = Anilist.unreadNotificationCount > 0
                            && PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
                    binding.homeNotificationCount.text = Anilist.unreadNotificationCount.toString()
                } else {
                    binding.homeUserEpisodesWatched.text = MAL.episodesWatched?.toString() ?: "—"
                    binding.homeUserChaptersRead.text = MAL.chaptersRead?.toString() ?: "—"
                    binding.homeNotificationCount.isVisible = false
                }

                val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
                val bannerUrl = if (rescueMode) null else Anilist.bg
                blurImage(
                    if (bannerAnimations) binding.homeUserBg else binding.homeUserBgNoKen,
                    bannerUrl
                )
                hasBanner = bannerUrl != null
                updateStatusBar()
                binding.homeUserDataProgressBar.visibility = View.GONE

                val listUserId = Anilist.userid ?: 0
                val listUsername = if (rescueMode) MAL.username ?: Anilist.username else Anilist.username
                binding.homeAnimeList.setOnClickListener {
                    ContextCompat.startActivity(
                        requireActivity(), Intent(requireActivity(), ListActivity::class.java)
                            .putExtra("anime", true)
                            .putExtra("userId", listUserId)
                            .putExtra("username", listUsername), null
                    )
                }
                binding.homeMangaList.setOnClickListener {
                    ContextCompat.startActivity(
                        requireActivity(), Intent(requireActivity(), ListActivity::class.java)
                            .putExtra("anime", false)
                            .putExtra("userId", listUserId)
                            .putExtra("username", listUsername), null
                    )
                }

                if (playIntro) binding.homeUserAvatarContainer.startAnimation(setSlideUp())
                binding.homeUserDataContainer.visibility = View.VISIBLE
                if (playIntro) binding.homeUserDataContainer.layoutAnimation =
                    LayoutAnimationController(setSlideUp(), 0.25f)
                binding.homeAnimeList.visibility = View.VISIBLE
                binding.homeMangaList.visibility = View.VISIBLE
                binding.homeListContainer.growDp = 6f
                if (playIntro) binding.homeListContainer.layoutAnimation =
                    LayoutAnimationController(setSlideIn(), 0.25f)
            }
            else {
                snackString(currContext()?.getString(R.string.please_reload))
            }
        }
        val openAccount: (View) -> Unit = {
            val dialogFragment =
                SettingsDialogFragment.newInstance(SettingsDialogFragment.Companion.PageType.HOME)
            dialogFragment.show(
                (it.context as androidx.appcompat.app.AppCompatActivity).supportFragmentManager,
                "dialog"
            )
        }
        val openProfile: (View) -> Unit = {
            if (!PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                if (Anilist.token != null && Anilist.userid != null) {
                    ContextCompat.startActivity(
                        requireContext(), Intent(requireContext(), ProfileActivity::class.java)
                            .putExtra("userId", Anilist.userid), null
                    )
                } else {
                    openAccount(it)
                }
            } else {
                val malUsername = MAL.username
                if (!malUsername.isNullOrBlank()) {
                    try {
                        CustomTabsIntent.Builder().build().launchUrl(
                            requireContext(),
                            Uri.parse("https://myanimelist.net/profile/$malUsername")
                        )
                    } catch (e: Exception) {
                        openLinkInBrowser("https://myanimelist.net/profile/$malUsername")
                    }
                } else {
                    snackString(getString(R.string.rescue_mode_active))
                }
            }
        }
        binding.homeUserDataContainer.setSafeOnClickListener(onSafeClick = openProfile)
        binding.homeUserAvatarContainer.setSafeOnClickListener {
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            if (!rescueMode && Anilist.token != null) {
                ContextCompat.startActivity(
                    requireContext(),
                    Intent(requireContext(), ani.dantotsu.profile.notification.NotificationActivity::class.java),
                    null,
                )
            } else {
                ContextCompat.startActivity(
                    requireContext(),
                    Intent(requireContext(), ani.dantotsu.settings.SettingsActivity::class.java),
                    null,
                )
            }
        }
        binding.homeIncognito.setSafeOnClickListener(onSafeClick = openAccount)
        binding.homeRescueBadge.setSafeOnClickListener(onSafeClick = openAccount)
        PrefManager.getLiveVal(PrefName.Incognito, false).asLiveBool()
            .observe(viewLifecycleOwner) { binding.homeIncognito.isVisible = it }
        // home opens straight to mixed "All" search (anime, manga, characters, staff, studios, users)
        binding.searchImageContainer.setSafeOnClickListener { view ->
            val ctx = view.context
            ContextCompat.startActivity(
                ctx,
                Intent(ctx, ani.dantotsu.media.SearchActivity::class.java).putExtra("type", "ALL"),
                null,
            )
        }
        binding.homeUserAvatarContainer.setOnLongClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            ContextCompat.startActivity(
                requireContext(),
                Intent(requireContext(), ani.dantotsu.settings.SettingsActivity::class.java),
                null,
            )
            true
        }

        binding.homeContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = navBarHeight
        }
        binding.homeUserBg.updateLayoutParams { height += statusBarHeight }
        binding.homeUserBgNoKen.updateLayoutParams { height += statusBarHeight }
        binding.homeTopContainer.updatePadding(top = statusBarHeight)

        var reached = false
        val duration = ((PrefManager.getVal(PrefName.AnimationSpeed) as Float) * 200).toLong()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            binding.homeScroll.setOnScrollChangeListener { _, _, _, _, _ ->
                updateStatusBar()
                val bar = bottomBarOrNull ?: return@setOnScrollChangeListener
                if (!binding.homeScroll.canScrollVertically(1)) {
                    reached = true
                    bar.animate().translationZ(0f).setDuration(duration).start()
                    ObjectAnimator.ofFloat(bar, "elevation", 4f, 0f).setDuration(duration)
                        .start()
                } else {
                    if (reached) {
                        bar.animate().translationZ(12f).setDuration(duration).start()
                        ObjectAnimator.ofFloat(bar, "elevation", 0f, 4f).setDuration(duration)
                            .start()
                    }
                }
            }
        }
        var height = statusBarHeight
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val displayCutout = activity?.window?.decorView?.rootWindowInsets?.displayCutout
            if (displayCutout != null) {
                if (displayCutout.boundingRects.size > 0) {
                    height =
                        max(
                            statusBarHeight,
                            min(
                                displayCutout.boundingRects[0].width(),
                                displayCutout.boundingRects[0].height()
                            )
                        )
                }
            }
        }
        fun showRowSkeletons() {
            val b = _binding ?: return
            listOf(
                Triple(b.homeContinueWatchingContainer, b.homeWatchingRecyclerView, b.homeWatchingProgressBar),
                Triple(b.homeFavAnimeContainer, b.homeFavAnimeRecyclerView, b.homeFavAnimeProgressBar),
                Triple(b.homeWatchNextContainer, b.homeWatchNextRecyclerView, b.homeWatchNextProgressBar),
                Triple(b.homePlannedAnimeContainer, b.homePlannedAnimeRecyclerView, b.homePlannedAnimeProgressBar),
                Triple(b.homeContinueReadingContainer, b.homeReadingRecyclerView, b.homeReadingProgressBar),
                Triple(b.homeFavMangaContainer, b.homeFavMangaRecyclerView, b.homeFavMangaProgressBar),
                Triple(b.homePlannedMangaContainer, b.homePlannedMangaRecyclerView, b.homePlannedMangaProgressBar),
                Triple(b.homeRecommendedContainer, b.homeRecommendedRecyclerView, b.homeRecommendedProgressBar),
                Triple(b.homeUserStatusContainer, b.homeUserStatusRecyclerView, b.homeUserStatusProgressBar),
            ).forEach { (container, rv, progress) ->
                if (container.visibility == View.VISIBLE) {
                    rv.visibility = View.GONE
                    progress.visibility = View.VISIBLE
                }
            }
            listOf(
                b.homeWatchingEmpty,
                b.homeFavAnimeEmpty,
                b.homePlannedAnimeEmpty,
                b.homeReadingEmpty,
                b.homeFavMangaEmpty,
                b.homePlannedMangaEmpty,
                b.homeRecommendedEmpty,
            ).forEach { it.visibility = View.GONE }
        }

        binding.homeRefresh.topInsetPx = height
        binding.homeRefresh.setOnRefreshListener {
            showRowSkeletons()
            Refresh.activity[1]!!.postValue(true)
        }

        //UserData
        load()
        //List Images
        model.getListImages().observe(viewLifecycleOwner) {
            if (it.isNotEmpty()) {
                binding.homeAnimeListImage.loadImage(it[0] ?: "https://bit.ly/31bsIHq")
                binding.homeMangaListImage.loadImage(it[1] ?: "https://bit.ly/2ZGfcuG")
            }
        }


        //Function For Recycler Views
        // Row order in HomeLayout / HomeLayoutOrder. A row turned off in settings is never
        // queried, so showing its container would leave a skeleton that never loads.
        val layoutRows = listOf(
            binding.homeContinueWatchingContainer,
            binding.homeFavAnimeContainer,
            binding.homeWatchNextContainer,
            binding.homeContinueReadingContainer,
            binding.homeFavMangaContainer,
            binding.homePlannedMangaContainer,
            binding.homeRecommendedContainer,
            binding.homeUserStatusContainer,
            binding.homePlannedAnimeContainer,
        )
        fun rowEnabled(container: View): Boolean {
            val i = layoutRows.indexOf(container)
            if (i < 0) return true
            val visibility = HomeLayoutDefaults.normalizeVisibility(
                PrefManager.getVal(PrefName.HomeLayout)
            )
            return visibility.getOrElse(i) { true }
        }
        fun updateWatchNextVisibility(items: Collection<*>?) {
            val vis = watchNextRowVisibility(
                items = items,
                enabled = rowEnabled(binding.homeWatchNextContainer),
                rescueMode = PrefManager.getVal(PrefName.RescueMode),
            )
            binding.homeWatchNextContainer.visibility =
                if (vis.containerVisible) View.VISIBLE else View.GONE
            binding.homeWatchNextProgressBar.visibility =
                if (vis.progressVisible) View.VISIBLE else View.GONE
            binding.homeWatchNextRecyclerView.visibility =
                if (vis.recyclerVisible) View.VISIBLE else View.GONE
        }

        fun initRecyclerView(
            mode: LiveData<ArrayList<Media>>,
            container: View,
            recyclerView: RecyclerView,
            progress: View,
            empty: View,
            title: View,
            more: View,
            string: String,
            onPlayClick: ((Media) -> Unit)? = null,
        ) {
            container.visibility = if (rowEnabled(container)) View.VISIBLE else View.GONE
            // Until the row loads: the drawn skeleton with its sweep, like every other loading
            // row, instead of placeholder cards that don't move.
            progress.visibility = View.VISIBLE
            empty.visibility = View.GONE
            title.visibility = View.VISIBLE
            more.visibility = View.VISIBLE
            recyclerView.visibility = View.GONE

            recyclerView.layoutManager = LinearLayoutManager(
                requireContext(),
                LinearLayoutManager.HORIZONTAL,
                false
            )
            // LANE-B P1 (#41c): Recommended rail auto-pagination. The
            // backend (loadMoreRecommendations, self-guarded) existed
            // unwired; reaching the rail end now pages it. Attached once.
            if (string == getString(R.string.recommended) &&
                recyclerView.getTag(R.id.recommended_rail_pagination) == null
            ) {
                recyclerView.setTag(R.id.recommended_rail_pagination, true)
                recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                    override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                        if (!rv.canScrollHorizontally(1)) {
                            lifecycleScope.launch(Dispatchers.IO) {
                                model.loadMoreRecommendations()
                            }
                        }
                    }
                })
            }

            mode.observe(viewLifecycleOwner) {
                if (it != null) {
                    progress.visibility = View.GONE
                    if (it.isNotEmpty()) {
                        empty.visibility = View.GONE
                        recyclerView.visibility = View.VISIBLE
                        val currentAdapter = recyclerView.adapter as? MediaAdaptor
                        if (currentAdapter != null && currentAdapter.type == 0 && currentAdapter.mediaList === it && recyclerView.tag == "loaded") {
                            if (onPlayClick != null) {
                                currentAdapter.setShowPlayButton(PrefManager.getVal(PrefName.ContinueWatchingPlayButton))
                                currentAdapter.setLoadingPlayMediaId(oneTapPlay.loadingMediaId)
                            }
                            currentAdapter.notifyDataSetChanged()
                        } else {
                            recyclerView.tag = "loaded"
                            val showPlay = onPlayClick != null &&
                                PrefManager.getVal<Boolean>(PrefName.ContinueWatchingPlayButton)
                            val adapter = MediaAdaptor(
                                0,
                                it,
                                requireActivity(),
                                onPlayClick = onPlayClick,
                                showPlayButton = showPlay,
                            )
                            if (onPlayClick != null) {
                                adapter.setLoadingPlayMediaId(oneTapPlay.loadingMediaId)
                            }
                            recyclerView.adapter = adapter
                            recyclerView.layoutManager = LinearLayoutManager(
                                requireContext(),
                                LinearLayoutManager.HORIZONTAL,
                                false
                            )
                            recyclerView.visibility = View.VISIBLE
                            if (playIntro) recyclerView.layoutAnimation =
                                LayoutAnimationController(setSlideIn(), 0.25f)
                        }
                        more.setOnClickListener { i ->
                            MediaListViewActivity.passedMedia = it
                            val intent = Intent(i.context, MediaListViewActivity::class.java)
                                .putExtra("title", string)
                            if (string == getString(R.string.recommended)) {
                                intent.putExtra("type", "RECOMMENDED")
                                intent.putExtra("page", model.recommendationPage)
                            }
                            ContextCompat.startActivity(
                                i.context, intent,
                                null
                            )
                        }
                    } else {
                        recyclerView.visibility = View.GONE
                        empty.visibility = View.VISIBLE
                    }
                }
            }

        }

        // Recycler Views
        initRecyclerView(
            model.getAnimeContinue(),
            binding.homeContinueWatchingContainer,
            binding.homeWatchingRecyclerView,
            binding.homeWatchingProgressBar,
            binding.homeWatchingEmpty,
            binding.homeContinueWatch,
            binding.homeContinueWatchMore,
            getString(R.string.continue_watching),
            onPlayClick = { media ->
                oneTapPlay.play(
                    activity = requireActivity(),
                    scope = viewLifecycleOwner.lifecycleScope,
                    media = media,
                    isHostActive = { isAdded && _binding != null },
                )
            },
        )
        binding.homeWatchingBrowseButton.setOnClickListener {
            bottomBarOrNull?.selectTabAt(0)
        }

        initRecyclerView(
            model.getAnimeFav(),
            binding.homeFavAnimeContainer,
            binding.homeFavAnimeRecyclerView,
            binding.homeFavAnimeProgressBar,
            binding.homeFavAnimeEmpty,
            binding.homeFavAnime,
            binding.homeFavAnimeMore,
            getString(R.string.fav_anime)
        )

        binding.homeWatchNextRecyclerView.layoutManager = LinearLayoutManager(
            requireContext(),
            LinearLayoutManager.HORIZONTAL,
            false
        )
        updateWatchNextVisibility(model.getWatchNext().value)
        model.getWatchNext().observe(viewLifecycleOwner) { items ->
            updateWatchNextVisibility(items)
            if (!items.isNullOrEmpty()) {
                val rv = binding.homeWatchNextRecyclerView
                val currentAdapter = rv.adapter as? MediaAdaptor
                if (currentAdapter != null && currentAdapter.type == 0 && currentAdapter.mediaList === items && rv.tag == "loaded") {
                    currentAdapter.notifyDataSetChanged()
                } else {
                    rv.tag = "loaded"
                    rv.adapter = MediaAdaptor(0, items, requireActivity())
                    rv.layoutManager = LinearLayoutManager(
                        requireContext(),
                        LinearLayoutManager.HORIZONTAL,
                        false
                    )
                    if (playIntro) rv.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
                }
                binding.homeWatchNextMore.setOnClickListener { i ->
                    MediaListViewActivity.passedMedia = items
                    val intent = Intent(i.context, MediaListViewActivity::class.java)
                        .putExtra("title", getString(R.string.watch_next))
                    ContextCompat.startActivity(i.context, intent, null)
                }
            }
        }

        initRecyclerView(
            model.getAnimePlanned(),
            binding.homePlannedAnimeContainer,
            binding.homePlannedAnimeRecyclerView,
            binding.homePlannedAnimeProgressBar,
            binding.homePlannedAnimeEmpty,
            binding.homePlannedAnime,
            binding.homePlannedAnimeMore,
            getString(R.string.planned_anime)
        )
        binding.homePlannedAnimeBrowseButton.setOnClickListener {
            bottomBarOrNull?.selectTabAt(0)
        }

        initRecyclerView(
            model.getMangaContinue(),
            binding.homeContinueReadingContainer,
            binding.homeReadingRecyclerView,
            binding.homeReadingProgressBar,
            binding.homeReadingEmpty,
            binding.homeContinueRead,
            binding.homeContinueReadMore,
            getString(R.string.continue_reading)
        )
        binding.homeReadingBrowseButton.setOnClickListener {
            bottomBarOrNull?.selectTabAt(2)
        }

        initRecyclerView(
            model.getMangaFav(),
            binding.homeFavMangaContainer,
            binding.homeFavMangaRecyclerView,
            binding.homeFavMangaProgressBar,
            binding.homeFavMangaEmpty,
            binding.homeFavManga,
            binding.homeFavMangaMore,
            getString(R.string.fav_manga)
        )

        initRecyclerView(
            model.getMangaPlanned(),
            binding.homePlannedMangaContainer,
            binding.homePlannedMangaRecyclerView,
            binding.homePlannedMangaProgressBar,
            binding.homePlannedMangaEmpty,
            binding.homePlannedManga,
            binding.homePlannedMangaMore,
            getString(R.string.planned_manga)
        )
        binding.homePlannedMangaBrowseButton.setOnClickListener {
            bottomBarOrNull?.selectTabAt(2)
        }

        initRecyclerView(
            model.getRecommendation(),
            binding.homeRecommendedContainer,
            binding.homeRecommendedRecyclerView,
            binding.homeRecommendedProgressBar,
            binding.homeRecommendedEmpty,
            binding.homeRecommended,
            binding.homeRecommendedMore,
            getString(R.string.recommended)
        )
        binding.homeUserStatusContainer.visibility = View.VISIBLE
        binding.homeUserStatusProgressBar.visibility = View.VISIBLE
        binding.homeUserStatusRecyclerView.visibility = View.GONE
        model.getUserStatus().observe(viewLifecycleOwner) { users ->
            // M6 HOLD Blocker 3: resolved-empty hides the rail entirely.
            val storiesEnabled = HomeLayoutDefaults.normalizeVisibility(
                PrefManager.getVal(PrefName.HomeLayout)
            ).getOrElse(HomeLayoutDefaults.SOCIAL_FEEDS) { true } && !PrefManager.getVal<Boolean>(PrefName.RescueMode)
            val vis = storiesVisibility(users, storiesEnabled)
            binding.homeUserStatusContainer.visibility =
                if (vis.containerVisible) View.VISIBLE else View.GONE
            binding.homeUserStatusProgressBar.visibility =
                if (vis.progressVisible) View.VISIBLE else View.GONE
            binding.homeUserStatusRecyclerView.visibility =
                if (vis.recyclerVisible) View.VISIBLE else View.GONE
            if (users?.isNotEmpty() == true) {
                binding.homeUserStatusRecyclerView.layoutManager = LinearLayoutManager(
                    requireContext(),
                    LinearLayoutManager.HORIZONTAL,
                    false
                )
                binding.homeUserStatusRecyclerView.adapter = UserStatusAdapter(users)
                if (playIntro) binding.homeUserStatusRecyclerView.layoutAnimation =
                    LayoutAnimationController(setSlideIn(), 0.25f)
            }
        }
        // one observer for the view (it used to be added on every emission); the first callback
        // only reports the current value, the adapter is already set above
        var refreshStatusSeen = false
        PrefManager.getLiveVal(PrefName.RefreshStatus, false).apply {
            asLiveBool()
            observe(viewLifecycleOwner) { _ ->
                if (!refreshStatusSeen) {
                    refreshStatusSeen = true
                    return@observe
                }
                val users = model.getUserStatus().value
                if (users?.isNotEmpty() == true) {
                    _binding?.homeUserStatusRecyclerView?.adapter = UserStatusAdapter(users)
                }
            }
        }
        binding.homeHiddenItemsContainer.visibility = View.GONE
        model.getHidden().observe(viewLifecycleOwner) {
            if (it != null) {
                if (it.isNotEmpty()) {
                    binding.homeHiddenItemsRecyclerView.adapter =
                        MediaAdaptor(0, it, requireActivity())
                    binding.homeHiddenItemsRecyclerView.layoutManager = LinearLayoutManager(
                        requireContext(),
                        LinearLayoutManager.HORIZONTAL,
                        false
                    )
                    binding.homeContinueWatch.setOnLongClickListener {
                        binding.homeHiddenItemsContainer.visibility = View.VISIBLE
                        binding.homeHiddenItemsRecyclerView.layoutAnimation =
                            LayoutAnimationController(setSlideIn(), 0.25f)
                        true
                    }
                    binding.homeHiddenItemsMore.setSafeOnClickListener { _ ->
                        MediaListViewActivity.passedMedia = it
                        ContextCompat.startActivity(
                            requireActivity(),
                            Intent(requireActivity(), MediaListViewActivity::class.java)
                                .putExtra("title", getString(R.string.hidden)),
                            null
                        )
                    }
                    binding.homeHiddenItemsTitle.setOnLongClickListener {
                        binding.homeHiddenItemsContainer.visibility = View.GONE
                        true
                    }
                } else {
                    binding.homeContinueWatch.setOnLongClickListener {
                        snackString(getString(R.string.no_hidden_items))
                        true
                    }
                }
            } else {
                binding.homeContinueWatch.setOnLongClickListener {
                    snackString(getString(R.string.no_hidden_items))
                    true
                }
            }
        }

        if (playIntro) binding.homeUserAvatarContainer.startAnimation(setSlideUp())

        model.empty.observe(viewLifecycleOwner)
        {
            binding.homeDantotsuContainer.visibility = if (it == true) View.VISIBLE else View.GONE
            if (playIntro) {
                (binding.homeDantotsuIcon.drawable as Animatable).start()
                binding.homeDantotsuContainer.startAnimation(setSlideUp())
            }
            binding.homeDantotsuIcon.setSafeOnClickListener {
                (binding.homeDantotsuIcon.drawable as Animatable).start()
            }
        }


        val containers = arrayOf(
            binding.homeContinueWatchingContainer,
            binding.homeFavAnimeContainer,
            binding.homeWatchNextContainer,
            binding.homeContinueReadingContainer,
            binding.homeFavMangaContainer,
            binding.homePlannedMangaContainer,
            binding.homeRecommendedContainer,
            binding.homeUserStatusContainer,
            binding.homePlannedAnimeContainer,
        )

        // Also when the page is made again over lists it already holds, and nothing is refreshed.
        fun applyOrder() {
            var insertIndex = binding.homeContainer.indexOfChild(binding.homeHiddenItemsContainer) + 1
            HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder)).forEach { i ->
                val container = containers.getOrNull(i) ?: return@forEach
                binding.homeContainer.removeView(container)
                binding.homeContainer.addView(container, insertIndex++)
            }
        }
        applyOrder()

        var running = false
        val live = Refresh.activity.getOrPut(1) { MutableLiveData(true) }

        PrefManager.getLiveVal(PrefName.RescueMode, false).asLiveBool()
            .observe(viewLifecycleOwner) { inRescueMode ->

                val alOnlySections = listOf(
                    binding.homeFavAnimeContainer,
                    binding.homeFavMangaContainer,
                    binding.homeUserStatusContainer,
                    binding.homeWatchNextContainer,
                )
                binding.homeRescueModeBanner.visibility = View.GONE
                binding.homeRescueBadge.isVisible = inRescueMode
                if (inRescueMode) {
                    binding.homeRateLimitBanner.visibility = View.GONE
                    alOnlySections.forEach { it.visibility = View.GONE }

                    listOf(
                        binding.homeContinueWatchingContainer,
                        binding.homePlannedAnimeContainer,
                        binding.homeContinueReadingContainer,
                        binding.homePlannedMangaContainer,
                    ).forEach { it.visibility = if (rowEnabled(it)) View.VISIBLE else View.GONE }
                } else {
                    val homeLayoutShow = HomeLayoutDefaults.normalizeVisibility(
                        PrefManager.getVal(PrefName.HomeLayout)
                    )
                    binding.homeFavAnimeContainer.visibility =
                        if (homeLayoutShow.getOrElse(HomeLayoutDefaults.FAV_ANIME) { false }) View.VISIBLE else View.GONE
                    binding.homeFavMangaContainer.visibility =
                        if (homeLayoutShow.getOrElse(HomeLayoutDefaults.FAV_MANGA) { false }) View.VISIBLE else View.GONE
                    val storiesVis = storiesVisibility(
                        model.getUserStatus().value,
                        homeLayoutShow.getOrElse(HomeLayoutDefaults.SOCIAL_FEEDS) { true },
                    )
                    binding.homeUserStatusContainer.visibility =
                        if (storiesVis.containerVisible) View.VISIBLE else View.GONE
                    updateWatchNextVisibility(model.getWatchNext().value)
                }
            }

        // Quiet inline status while AniList rate-limits or retries in the background.
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                Anilist.rateLimitState.collectLatest { state ->
                    val b = _binding ?: return@collectLatest
                    val inRescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                    val showBanner = !inRescueMode && (state.waiting || state.exhausted)
                    b.homeRateLimitBanner.isVisible = showBanner
                    if (!showBanner) return@collectLatest
                    b.homeRateLimitProgress.isVisible = state.waiting
                    if (!state.waiting) {
                        b.homeRateLimitText.text = getString(R.string.anilist_rate_limit_exhausted)
                        return@collectLatest
                    }
                    while (isActive) {
                        val now = System.currentTimeMillis()
                        val remainingSec = ani.dantotsu.connections.anilist.rateLimitCountdownSeconds(
                            state.retryAtEpochMs,
                            now,
                        )
                        b.homeRateLimitText.text = if (remainingSec > 0L) {
                            getString(R.string.anilist_rate_limit_waiting, remainingSec)
                        } else {
                            getString(R.string.anilist_rate_limit_waiting_short)
                        }
                        if (remainingSec <= 0L) break
                        val tickMs = ani.dantotsu.connections.anilist.rateLimitNextTickDelayMs(
                            state.retryAtEpochMs,
                            now,
                        ).coerceAtLeast(50L)
                        delay(tickMs)
                    }
                }
            }
        }

        live.observe(viewLifecycleOwner) { shouldRefresh ->
            if (!running && shouldRefresh) {
                running = true
                scope.launch {
                    val ctx = context ?: run {
                        running = false
                        return@launch
                    }
                    withContext(Dispatchers.IO) {
                        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                        if (rescueMode) {
                            if (MAL.token != null && MAL.episodesWatched == null) {
                                tryWithSuspend { MAL.query.getUserData() }
                            }
                            withContext(Dispatchers.Main) { load() }
                        } else {
                            Anilist.userid =
                                PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)
                                    ?.toIntOrNull()
                            getUserId(ctx) {
                                load()
                            }
                        }
                    }

                    if (Anilist.anilistDisabledSignal && !PrefManager.getVal<Boolean>(PrefName.RescueMode)) {
                        withContext(Dispatchers.Main) {
                            if (isAdded && _binding != null) {
                                requireContext().customAlertDialog().apply {
                                    setTitle(R.string.rescue_mode_prompt_title)
                                    setMessage(R.string.rescue_mode_prompt_message)
                                    setPosButton(R.string.rescue_mode_enable) {
                                        PrefManager.setVal(PrefName.RescueMode, true)
                                        Anilist.anilistDisabledSignal = false
                                        (activity as? MainActivity)?.serviceChanged()
                                            ?: MainActivity.accountChanged()
                                    }
                                    setNegButton(R.string.no)
                                    show()
                                }
                            }
                        }
                    }

                    var empty = true
                    val homeLayoutShow = HomeLayoutDefaults.normalizeVisibility(
                        PrefManager.getVal(PrefName.HomeLayout)
                    )

                    withContext(Dispatchers.Main) {
                        containers.indices.forEach { i ->
                            if (homeLayoutShow.getOrElse(i) { true }) {
                                empty = false
                            } else {
                                containers[i].visibility = View.GONE
                            }
                        }
                        updateWatchNextVisibility(model.getWatchNext().value)

                        applyOrder()
                    }

                    val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
                    val isPullToRefresh = _binding?.homeRefresh?.isRefreshing == true
                    if (isPullToRefresh) {
                        withContext(Dispatchers.Main) {
                            _binding?.let { b ->
                                listOf(
                                    Triple(b.homeContinueWatchingContainer, b.homeWatchingRecyclerView, b.homeWatchingProgressBar),
                                    Triple(b.homeFavAnimeContainer, b.homeFavAnimeRecyclerView, b.homeFavAnimeProgressBar),
                                    Triple(b.homeWatchNextContainer, b.homeWatchNextRecyclerView, b.homeWatchNextProgressBar),
                                    Triple(b.homePlannedAnimeContainer, b.homePlannedAnimeRecyclerView, b.homePlannedAnimeProgressBar),
                                    Triple(b.homeContinueReadingContainer, b.homeReadingRecyclerView, b.homeReadingProgressBar),
                                    Triple(b.homeFavMangaContainer, b.homeFavMangaRecyclerView, b.homeFavMangaProgressBar),
                                    Triple(b.homePlannedMangaContainer, b.homePlannedMangaRecyclerView, b.homePlannedMangaProgressBar),
                                    Triple(b.homeRecommendedContainer, b.homeRecommendedRecyclerView, b.homeRecommendedProgressBar),
                                    Triple(b.homeUserStatusContainer, b.homeUserStatusRecyclerView, b.homeUserStatusProgressBar),
                                ).forEach { (container, rv, progress) ->
                                    if (container.visibility == View.VISIBLE) {
                                        rv.visibility = View.GONE
                                        progress.visibility = View.VISIBLE
                                    }
                                }
                                listOf(
                                    b.homeWatchingEmpty,
                                    b.homeFavAnimeEmpty,
                                    b.homePlannedAnimeEmpty,
                                    b.homeReadingEmpty,
                                    b.homeFavMangaEmpty,
                                    b.homePlannedMangaEmpty,
                                    b.homeRecommendedEmpty,
                                ).forEach { it.visibility = View.GONE }
                            }
                        }
                    }
                    val homeLoaded = withContext(Dispatchers.IO) {
                        model.initHomePage(forceRefresh = isPullToRefresh)
                    }
                    model.loaded = homeLoaded
                    // Run after initHomePage so seeded banners reuse already-fetched home data.
                    val bannerJob = async(Dispatchers.IO) { model.setListImages() }
                    val statusJob = if (!rescueMode) {
                        // Upstream 5ffa682b: PTR bypasses the stories cache.
                        async(Dispatchers.IO) { model.initUserStatus(forceRefresh = isPullToRefresh) }
                    } else null
                    bannerJob.await()
                    statusJob?.await()

                    withContext(Dispatchers.Main) {
                        model.empty.postValue(empty)
                        binding.homeHiddenItemsContainer.visibility = View.GONE
                        if (isPullToRefresh) {
                            // Restore any row whose LiveData kept its previous value (e.g. network failure).
                            listOf(
                                Triple(model.getAnimeContinue().value, binding.homeWatchingRecyclerView, binding.homeWatchingProgressBar to binding.homeWatchingEmpty),
                                Triple(model.getAnimeFav().value, binding.homeFavAnimeRecyclerView, binding.homeFavAnimeProgressBar to binding.homeFavAnimeEmpty),
                                Triple(model.getAnimePlanned().value, binding.homePlannedAnimeRecyclerView, binding.homePlannedAnimeProgressBar to binding.homePlannedAnimeEmpty),
                                Triple(model.getMangaContinue().value, binding.homeReadingRecyclerView, binding.homeReadingProgressBar to binding.homeReadingEmpty),
                                Triple(model.getMangaFav().value, binding.homeFavMangaRecyclerView, binding.homeFavMangaProgressBar to binding.homeFavMangaEmpty),
                                Triple(model.getMangaPlanned().value, binding.homePlannedMangaRecyclerView, binding.homePlannedMangaProgressBar to binding.homePlannedMangaEmpty),
                                Triple(model.getRecommendation().value, binding.homeRecommendedRecyclerView, binding.homeRecommendedProgressBar to binding.homeRecommendedEmpty),
                            ).forEach { (items, rv, pair) ->
                                val (progress, emptyView) = pair
                                if (progress.visibility == View.VISIBLE && items != null) {
                                    progress.visibility = View.GONE
                                    if (items.isNotEmpty()) rv.visibility = View.VISIBLE
                                    else emptyView.visibility = View.VISIBLE
                                }
                            }
                            updateWatchNextVisibility(model.getWatchNext().value)
                            if (binding.homeUserStatusProgressBar.visibility == View.VISIBLE) {
                                val users = model.getUserStatus().value
                                val storiesEnabled = HomeLayoutDefaults.normalizeVisibility(
                                    PrefManager.getVal(PrefName.HomeLayout)
                                ).getOrElse(HomeLayoutDefaults.SOCIAL_FEEDS) { true } && !rescueMode
                                val vis = storiesVisibility(users, storiesEnabled)
                                binding.homeUserStatusContainer.visibility = if (vis.containerVisible) View.VISIBLE else View.GONE
                                binding.homeUserStatusProgressBar.visibility = if (vis.progressVisible) View.VISIBLE else View.GONE
                                binding.homeUserStatusRecyclerView.visibility = if (vis.recyclerVisible) View.VISIBLE else View.GONE
                            }
                        }
                    }

                    live.postValue(false)
                    _binding?.homeRefresh?.isRefreshing = false
                    running = false
                }
            }
        }
    }

    override fun onResume() {
        if (!model.loaded) Refresh.activity[1]!!.postValue(true)
        if (_binding != null) {
            val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
            val canOpenNotifications = !rescueMode && Anilist.token != null
            binding.homeUserAvatar.setImageResource(
                when {
                    !canOpenNotifications -> R.drawable.ic_round_settings_24
                    Anilist.unreadNotificationCount > 0 -> R.drawable.ic_round_notifications_active_24
                    else -> R.drawable.ic_round_notifications_none_24
                }
            )
            binding.homeNotificationCount.isVisible = canOpenNotifications
                    && Anilist.unreadNotificationCount > 0
                    && PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
            binding.homeNotificationCount.text = Anilist.unreadNotificationCount.toString()
            (binding.homeWatchingRecyclerView.adapter as? MediaAdaptor)
                ?.setShowPlayButton(PrefManager.getVal(PrefName.ContinueWatchingPlayButton))
        }
        super.onResume()
    }
}
