package ani.dantotsu.home

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.ItemAnimePageBinding
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.media.CalendarActivity
import ani.dantotsu.media.GenreActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.setSafeOnClickListener
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight

class AnimePageAdapter : RecyclerView.Adapter<AnimePageAdapter.AnimePageViewHolder>() {
    val ready = MutableLiveData(false)
    lateinit var binding: ItemAnimePageBinding
    private val chrome = TrendingPageChrome()
    private var selectedSeasonIndex = 1
    var trendingViewPager: ViewPager2? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AnimePageViewHolder {
        val binding =
            ItemAnimePageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AnimePageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AnimePageViewHolder, position: Int) {
        binding = holder.binding
        trendingViewPager = chrome.bindHeader(
            root = binding.root,
            searchType = "ANIME",
            pageType = SettingsDialogFragment.Companion.PageType.ANIME,
            ready = ready.value == true,
        )

        val seasonButtons = listOf(
            binding.animePreviousSeason,
            binding.animeThisSeason,
            binding.animeNextSeason,
        )
        binding.animeSeasonsCont.clearOnButtonCheckedListeners()
        binding.animeSeasonsCont.check(seasonButtons[selectedSeasonIndex.coerceIn(0, 2)].id)
        binding.animeSeasonsCont.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val index = seasonButtons.indexOfFirst { it.id == checkedId }
            if (index >= 0 && index != selectedSeasonIndex) {
                selectedSeasonIndex = index
                if (this::onSeasonClick.isInitialized) onSeasonClick.invoke(index)
            }
        }
        seasonButtons.forEachIndexed { i, it ->
            it.setOnLongClickListener {
                if (this::onSeasonLongClick.isInitialized) onSeasonLongClick.invoke(i) else false
            }
        }

        binding.animeGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/16498-8jpFCOcDmneX.jpg")
        binding.animeCalendarImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/125367-hGPJLSNfprO3.jpg")

        binding.animeGenre.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, GenreActivity::class.java).putExtra("type", "ANIME"),
                null,
            )
        }
        binding.animeCalendar.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, CalendarActivity::class.java),
                null,
            )
        }

        val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        binding.animeIncludeList.isVisible = if (rescueMode) MAL.token != null else Anilist.token != null
        binding.animeIncludeList.isChecked = PrefManager.getVal(PrefName.PopularAnimeList)
        binding.animeIncludeList.setOnCheckedChangeListener { _, isChecked ->
            onIncludeListClick.invoke(isChecked)
            PrefManager.setVal(PrefName.PopularAnimeList, isChecked)
        }
        if (ready.value == false) ready.postValue(true)
    }

    lateinit var onSeasonClick: ((Int) -> Unit)
    lateinit var onSeasonLongClick: ((Int) -> Boolean)
    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    override fun getItemCount(): Int = 1

    fun updateHeight() {
        trendingViewPager!!.updateLayoutParams { height += statusBarHeight }
    }

    private fun railSkeletons(): List<Pair<RecyclerView, View>> = listOf(
        binding.animeUpdatedRecyclerView to binding.animeUpdatedProgressBar,
        binding.animeMoviesRecyclerView to binding.animeMoviesProgressBar,
        binding.animeTopRatedRecyclerView to binding.animeTopRatedProgressBar,
        binding.animeMostFavRecyclerView to binding.animeMostFavProgressBar,
    )

    fun showSkeletons() {
        if (!this::binding.isInitialized) return
        TrendingPageChrome.showRailSkeletons(railSkeletons())
    }

    fun restoreLoadedSkeletons() {
        if (!this::binding.isInitialized) return
        TrendingPageChrome.restoreLoadedRailSkeletons(railSkeletons())
    }

    fun updateTrending(adaptor: MediaAdaptor) {
        chrome.updateTrending(adaptor, binding.animeListContainer, binding.animeSeasonsCont)
    }

    fun updateRecent(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                animeUpdatedRecyclerView,
                animeUpdatedProgressBar,
                animeRecently,
                animeRecentlyMore,
                getAppString(R.string.updated),
                media,
            )
            animePopular.visibility = View.VISIBLE
            animePopular.startAnimation(setSlideUp())
            if (adaptor.itemCount == 0) {
                animeRecentlyContainer.visibility = View.GONE
            }
        }
    }

    fun updateMovies(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                animeMoviesRecyclerView,
                animeMoviesProgressBar,
                animeMovies,
                animeMoviesMore,
                getAppString(R.string.trending_movies),
                media,
            )
        }
    }

    fun updateTopRated(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                animeTopRatedRecyclerView,
                animeTopRatedProgressBar,
                animeTopRated,
                animeTopRatedMore,
                getAppString(R.string.top_rated),
                media,
            )
        }
    }

    fun updateMostFav(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                animeMostFavRecyclerView,
                animeMostFavProgressBar,
                animeMostFav,
                animeMostFavMore,
                getAppString(R.string.most_favourite),
                media,
            )
        }
    }

    fun init(
        adaptor: MediaAdaptor,
        recyclerView: RecyclerView,
        progress: View,
        title: View,
        more: View,
        string: String,
        media: MutableList<Media>,
    ) = TrendingPageChrome.bindHorizontalRail(adaptor, recyclerView, progress, title, more, string, media)

    fun updateAvatar() = chrome.updateAvatar(ready.value == true)

    fun updateNotificationCount() {
        if (this::binding.isInitialized) chrome.updateNotificationCount()
    }

    inner class AnimePageViewHolder(val binding: ItemAnimePageBinding) :
        RecyclerView.ViewHolder(binding.root)
}
