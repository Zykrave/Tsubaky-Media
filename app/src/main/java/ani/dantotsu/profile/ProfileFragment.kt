package ani.dantotsu.profile

import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.LiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.ProfileViewModel
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.databinding.FragmentProfileBinding
import ani.dantotsu.media.Author
import ani.dantotsu.media.AuthorAdapter
import ani.dantotsu.media.Character
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.media.CharacterAdapter
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.openOrCopyAnilistLink
import ani.dantotsu.setBaseline
import ani.dantotsu.setSlideIn
import ani.dantotsu.setSlideUp
import ani.dantotsu.util.AniMarkdown.Companion.getFullAniHTML
import com.google.android.material.color.MaterialColors
import eu.kanade.tachiyomi.util.system.getSerializableCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ProfileFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        if (this::binding.isInitialized && binding.root.scrollY > 0) {
            binding.root.smoothScrollTo(0, 0)
        }
    }
    lateinit var binding: FragmentProfileBinding
    private lateinit var activity: ProfileActivity
    private lateinit var user: Query.UserProfile
    private val favStaff = arrayListOf<Author>()
    private val favCharacter = arrayListOf<Character>()
    private var firstShow = true

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    val model: ProfileViewModel by activityViewModels()

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        activity = requireActivity() as ProfileActivity

        binding.root.setBaseline(activity.binding.profileNavBarContainer)
        // nothing to scroll when everything fits under the expanded banner (no favourites, no bio)
        val updateFits = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            val sv = binding.root
            val content = sv.getChildAt(0) ?: return@OnLayoutChangeListener
            val fits = content.height + sv.paddingTop + sv.paddingBottom <= sv.height - activity.bannerScrollRange()
            sv.isNestedScrollingEnabled = !fits
            sv.overScrollMode = if (fits) View.OVER_SCROLL_NEVER else View.OVER_SCROLL_IF_CONTENT_SCROLLS
            if (activity.profilePageFits != fits) activity.profilePageFits = fits
        }
        binding.root.addOnLayoutChangeListener(updateFits)
        binding.root.getChildAt(0)?.addOnLayoutChangeListener(updateFits)

        user = arguments?.getSerializableCompat<Query.UserProfile>("user") as Query.UserProfile
        // favourites already in the view model (page rebuilt, activity recreated): no refetch and
        // no entrance animation over rows that were already on screen
        val mangaDisabled = PrefManager.getVal<Boolean>(PrefName.DisableAllManga)
        firstShow = model.getAnimeFav().value == null || (!mangaDisabled && model.getMangaFav().value == null)
        if (firstShow) viewLifecycleOwner.lifecycleScope.launch(Dispatchers.IO) {
            model.setData(user.id)
        }

        val hasAbout = !user.about.isNullOrBlank()
        binding.userInfoContainer.isVisible = hasAbout
        if (hasAbout) {
            val textColor = MaterialColors.getColor(
                binding.profileUserBio,
                com.google.android.material.R.attr.colorOnSurface
            )
            binding.profileUserBio.settings.loadWithOverviewMode = true
            binding.profileUserBio.settings.useWideViewPort = true
            binding.profileUserBio.setInitialScale(1)
            val styledHtml = getFullAniHTML(user.about ?: "", textColor)
            binding.profileUserBio.loadDataWithBaseURL(
                null,
                styledHtml,
                "text/html; charset=utf-8",
                "UTF-8",
                null
            )
            binding.profileUserBio.setBackgroundColor(Color.TRANSPARENT)
            binding.profileUserBio.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            binding.profileUserBio.webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView?, url: String?) {
                    super.onPageFinished(view, url)
                    binding.profileUserBio.setBackgroundColor(Color.TRANSPARENT)
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    openOrCopyAnilistLink(request?.url.toString())
                    return true
                }
            }
        }

        binding.statsEpisodesWatched.text = ChartBuilder.formatInt(user.statistics.anime.episodesWatched)
        binding.statsDaysWatched.text = ChartBuilder.formatDays(user.statistics.anime.minutesWatched)
        binding.statsAnimeMeanScore.text = ChartBuilder.formatScore(user.statistics.anime.meanScore)
        binding.statsChaptersRead.isVisible = !mangaDisabled
        binding.statsVolumeRead.isVisible = !mangaDisabled
        binding.statsMangaMeanScore.isVisible = !mangaDisabled
        if (!mangaDisabled) {
            binding.statsChaptersRead.text = ChartBuilder.formatInt(user.statistics.manga.chaptersRead)
            binding.statsVolumeRead.text = ChartBuilder.formatInt(user.statistics.manga.volumesRead)
            binding.statsMangaMeanScore.text = ChartBuilder.formatScore(user.statistics.manga.meanScore)
        }

        val openStats = View.OnClickListener { activity.openStatsTab() }
        binding.profileStatsCard.setOnClickListener(openStats)

        initRecyclerView(
            model.getAnimeFav(),
            binding.profileFavAnimeContainer,
            binding.profileFavAnimeRecyclerView,
            binding.profileFavAnimeProgressBar,
            binding.profileFavAnime
        )

        binding.profileFavMangaContainer.isVisible = !mangaDisabled
        if (!mangaDisabled) {
            initRecyclerView(
                model.getMangaFav(),
                binding.profileFavMangaContainer,
                binding.profileFavMangaRecyclerView,
                binding.profileFavMangaProgressBar,
                binding.profileFavManga
            )
        }

        favCharacter.clear()
        user.favourites?.characters?.nodes?.forEach { i ->
            favCharacter.add(Character(i.id, i.name.full, i.image.large, i.image.large, "", i.isFavourite))
        }

        favStaff.clear()
        user.favourites?.staff?.nodes?.forEach { i ->
            favStaff.add(Author(i.id, i.name.full, i.image.large, "", isFav = i.isFavourite))
        }

        setFavPeople()
    }

    override fun onResume() {
        super.onResume()
        if (this::binding.isInitialized) {
            binding.root.requestLayout()
            binding.root.setBaseline(activity.binding.profileNavBarContainer)
        }
    }

    private fun setFavPeople() {
        if (favStaff.isEmpty()) {
            binding.profileFavStaffContainer.visibility = View.GONE
        } else {
            binding.profileFavStaffContainer.visibility = View.VISIBLE
            binding.profileFavStaffRecycler.adapter = AuthorAdapter(favStaff)
            binding.profileFavStaffRecycler.layoutManager = LinearLayoutManager(
                activity, LinearLayoutManager.HORIZONTAL, false
            )
            if (firstShow) binding.profileFavStaffRecycler.layoutAnimation =
                LayoutAnimationController(setSlideIn(), 0.25f)
        }

        if (favCharacter.isEmpty()) {
            binding.profileFavCharactersContainer.visibility = View.GONE
        } else {
            binding.profileFavCharactersContainer.visibility = View.VISIBLE
            binding.profileFavCharactersRecycler.adapter = CharacterAdapter(favCharacter)
            binding.profileFavCharactersRecycler.layoutManager = LinearLayoutManager(
                activity, LinearLayoutManager.HORIZONTAL, false
            )
            if (firstShow) binding.profileFavCharactersRecycler.layoutAnimation =
                LayoutAnimationController(setSlideIn(), 0.25f)
        }
    }

    private fun initRecyclerView(
        mode: LiveData<ArrayList<Media>>,
        container: View,
        recyclerView: RecyclerView,
        progress: View,
        title: View
    ) {
        container.visibility = View.VISIBLE
        progress.visibility = View.VISIBLE
        recyclerView.visibility = View.GONE
        title.visibility = View.INVISIBLE

        mode.observe(viewLifecycleOwner) {
            recyclerView.visibility = View.GONE
            if (it != null) {
                if (it.isNotEmpty()) {
                    val isOther = user.id != Anilist.userid
                    recyclerView.adapter = MediaAdaptor(0, it, activity, fav = true, isOtherUser = isOther)
                    recyclerView.layoutManager = LinearLayoutManager(
                        activity,
                        LinearLayoutManager.HORIZONTAL,
                        false
                    )
                    recyclerView.visibility = View.VISIBLE
                    if (firstShow) recyclerView.layoutAnimation =
                        LayoutAnimationController(setSlideIn(), 0.25f)
                } else {
                    container.visibility = View.GONE
                }
                title.visibility = View.VISIBLE
                if (firstShow) title.startAnimation(setSlideUp())
                progress.visibility = View.GONE
            }
        }
    }

    companion object {
        fun newInstance(query: Query.UserProfile): ProfileFragment {
            val args = Bundle().apply {
                putSerializable("user", query)
            }
            return ProfileFragment().apply {
                arguments = args
            }
        }
    }
}
