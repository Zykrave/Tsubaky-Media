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
import ani.dantotsu.databinding.ItemMangaPageBinding
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.media.GenreActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight

class MangaPageAdapter : RecyclerView.Adapter<MangaPageAdapter.MangaPageViewHolder>() {
    val ready = MutableLiveData(false)
    lateinit var binding: ItemMangaPageBinding
    private val chrome = TrendingPageChrome()
    var trendingViewPager: ViewPager2? = null

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MangaPageViewHolder {
        val binding =
            ItemMangaPageBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return MangaPageViewHolder(binding)
    }

    override fun onBindViewHolder(holder: MangaPageViewHolder, position: Int) {
        binding = holder.binding
        trendingViewPager = chrome.bindHeader(
            root = binding.root,
            searchType = "MANGA",
            pageType = SettingsDialogFragment.Companion.PageType.MANGA,
            ready = ready.value == true,
        )

        binding.mangaGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/105778-wk5qQ7zAaTGl.jpg")
        binding.mangaTopScoreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/30002-3TuoSMl20fUX.jpg")

        binding.mangaGenre.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, GenreActivity::class.java).putExtra("type", "MANGA"),
                null,
            )
        }
        binding.mangaTopScore.setOnClickListener {
            ContextCompat.startActivity(
                it.context,
                Intent(it.context, SearchActivity::class.java)
                    .putExtra("type", "MANGA")
                    .putExtra("sortBy", Anilist.sortBy[0])
                    .putExtra("search", true),
                null,
            )
        }

        val rescueMode = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        binding.mangaIncludeList.isVisible = if (rescueMode) MAL.token != null else Anilist.token != null
        binding.mangaIncludeList.isChecked = PrefManager.getVal(PrefName.PopularMangaList)
        binding.mangaIncludeList.setOnCheckedChangeListener { _, isChecked ->
            onIncludeListClick.invoke(isChecked)
            PrefManager.setVal(PrefName.PopularMangaList, isChecked)
        }
        if (ready.value == false) ready.postValue(true)
    }

    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    override fun getItemCount(): Int = 1

    fun updateHeight() {
        trendingViewPager!!.updateLayoutParams { height += statusBarHeight }
    }

    private fun railSkeletons(): List<Pair<RecyclerView, View>> = listOf(
        binding.mangaTrendingMangaRecyclerView to binding.mangaTrendingMangaProgressBar,
        binding.mangaTrendingManhwaRecyclerView to binding.mangaTrendingManhwaProgressBar,
        binding.mangaNovelRecyclerView to binding.mangaNovelProgressBar,
        binding.mangaTopRatedRecyclerView to binding.mangaTopRatedProgressBar,
        binding.mangaMostFavRecyclerView to binding.mangaMostFavProgressBar,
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
        chrome.updateTrending(adaptor, binding.mangaListContainer)
    }

    fun updateTrendingManga(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTrendingMangaRecyclerView,
                mangaTrendingMangaProgressBar,
                mangaTrendingManga,
                mangaTrendingMangaMore,
                getAppString(R.string.trending_manga),
                media,
            )
        }
    }

    fun updateTrendingManhwa(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTrendingManhwaRecyclerView,
                mangaTrendingManhwaProgressBar,
                mangaTrendingManhwa,
                mangaTrendingManhwaMore,
                getAppString(R.string.trending_manhwa),
                media,
            )
        }
    }

    fun updateNovel(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaNovelRecyclerView,
                mangaNovelProgressBar,
                mangaNovel,
                mangaNovelMore,
                getAppString(R.string.trending_novel),
                media,
            )
        }
    }

    fun updateTopRated(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaTopRatedRecyclerView,
                mangaTopRatedProgressBar,
                mangaTopRated,
                mangaTopRatedMore,
                getAppString(R.string.top_rated),
                media,
            )
        }
    }

    fun updateMostFav(adaptor: MediaAdaptor, media: MutableList<Media>) {
        binding.apply {
            init(
                adaptor,
                mangaMostFavRecyclerView,
                mangaMostFavProgressBar,
                mangaMostFav,
                mangaMostFavMore,
                getAppString(R.string.most_favourite),
                media,
            )
            mangaPopular.visibility = View.VISIBLE
            mangaPopular.startAnimation(setSlideUp())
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

    inner class MangaPageViewHolder(val binding: ItemMangaPageBinding) :
        RecyclerView.ViewHolder(binding.root)
}
